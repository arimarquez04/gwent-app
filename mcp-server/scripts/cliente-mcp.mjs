// Cliente MCP mínimo por stdio, para probar escenarios con varias llamadas en la misma sesión (como Claude).
//
//   import { ClienteMcp } from "./cliente-mcp.mjs";
//   const a = await ClienteMcp.abrir("target/gwent-mcp.jar", { GWENT_IDENTIFIER: "...", GWENT_PASSWORD: "..." });
//   const r = await a.llamar("ver_perfil");     // { texto, error }
//   a.cerrar();
//
// Cada instancia es un proceso del servidor con su propia cuenta (las variables de entorno), igual que registrar
// "gwent-a" y "gwent-b" en Claude Code.
import { spawn } from "node:child_process";
import { createInterface } from "node:readline";

export class ClienteMcp {
  #proc; #pendientes = new Map(); #id = 1;

  static async abrir(jar, entorno = {}) {
    const c = new ClienteMcp();
    c.#proc = spawn("java", ["-jar", jar], { stdio: ["pipe", "pipe", "inherit"], env: { ...process.env, ...entorno } });
    createInterface({ input: c.#proc.stdout }).on("line", linea => {
      let msg;
      try { msg = JSON.parse(linea); } catch { throw new Error(`stdout con algo que no es JSON-RPC: ${linea.slice(0, 200)}`); }
      c.#pendientes.get(msg.id)?.(msg);
    });
    await c.#pedir("initialize", { protocolVersion: "2025-06-18", capabilities: {}, clientInfo: { name: "cliente-mcp", version: "1.0" } });
    c.#proc.stdin.write(JSON.stringify({ jsonrpc: "2.0", method: "notifications/initialized" }) + "\n");
    return c;
  }

  #pedir(method, params) {
    const id = this.#id++;
    this.#proc.stdin.write(JSON.stringify({ jsonrpc: "2.0", id, method, params }) + "\n");
    return new Promise((resolve, reject) => {
      const t = setTimeout(() => reject(new Error(`sin respuesta a ${method} en 120 s`)), 120000);
      this.#pendientes.set(id, msg => { clearTimeout(t); msg.error ? reject(new Error(msg.error.message)) : resolve(msg.result); });
    });
  }

  /** Llama una tool. Devuelve { texto, error }: error = true si la tool respondió isError. */
  async llamar(tool, args = {}) {
    const r = await this.#pedir("tools/call", { name: tool, arguments: args });
    return { texto: r.content?.map(c => c.text).join("\n") ?? "", error: !!r.isError };
  }

  /** Cualquier otro método del protocolo: resources/list, resources/read, prompts/list, prompts/get… */
  rpc(method, params = {}) {
    return this.#pedir(method, params);
  }

  cerrar() {
    this.#proc.kill();
  }
}
