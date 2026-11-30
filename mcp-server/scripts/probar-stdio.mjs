// Prueba del servidor MCP por stdio, sin Claude: hace a mano lo mismo que Claude Code al conectarse.
//
//   node scripts/probar-stdio.mjs [ruta del jar] [tool] [argumentos JSON]
//   node scripts/probar-stdio.mjs target/gwent-mcp.jar ping
//
// Cada mensaje es una línea de JSON-RPC 2.0. Secuencia:
//   1. initialize                 -> el servidor responde su nombre, versión, capacidades e instrucciones
//   2. notifications/initialized  -> aviso del cliente: ya puede empezar (no tiene respuesta)
//   3. tools/list                 -> las tools con su descripción y el JSON Schema de sus parámetros
//   4. tools/call                 -> ejecuta una tool
// Además verifica que todo lo que sale por stdout sea JSON: un log o el banner de Spring romperían el protocolo.
import { spawn } from "node:child_process";
import { createInterface } from "node:readline";

const [jar = "target/gwent-mcp.jar", tool = "ping", args = "{}"] = process.argv.slice(2);
const proc = spawn("java", ["-jar", jar], { stdio: ["pipe", "pipe", "inherit"] });
const pendientes = new Map();
let errores = 0;

createInterface({ input: proc.stdout }).on("line", line => {
  let msg;
  try { msg = JSON.parse(line); } catch {
    errores++;
    console.error(`!! stdout tiene algo que no es JSON-RPC: ${line.slice(0, 200)}`);
    return;
  }
  pendientes.get(msg.id)?.(msg);
});

let siguienteId = 1;
function pedir(method, params) {
  const id = siguienteId++;
  console.log(`\n>> ${method}`);
  proc.stdin.write(JSON.stringify({ jsonrpc: "2.0", id, method, params }) + "\n");
  return new Promise((resolve, reject) => {
    const t = setTimeout(() => reject(new Error(`sin respuesta a ${method} en 60 s`)), 60000);
    pendientes.set(id, msg => { clearTimeout(t); resolve(msg); });
  });
}
const avisar = (method, params) => proc.stdin.write(JSON.stringify({ jsonrpc: "2.0", method, params }) + "\n");
const mostrar = obj => console.log(JSON.stringify(obj, null, 2));

try {
  const init = await pedir("initialize", {
    protocolVersion: "2025-06-18",
    capabilities: {},
    clientInfo: { name: "probar-stdio", version: "1.0" },
  });
  mostrar(init.result ?? init.error);
  avisar("notifications/initialized");

  const lista = await pedir("tools/list", {});
  mostrar(lista.result ?? lista.error);

  const llamada = await pedir("tools/call", { name: tool, arguments: JSON.parse(args) });
  mostrar(llamada.result ?? llamada.error);
} catch (e) {
  errores++;
  console.error(`!! ${e.message}`);
} finally {
  proc.kill();
}
console.log(errores ? `\n${errores} problema(s)` : "\nOK: protocolo limpio, todo stdout es JSON-RPC");
process.exit(errores ? 1 : 0);
