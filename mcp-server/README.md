# gwent-mcp

Servidor MCP para que una sesión de Claude (Claude Code o Claude Desktop) use Gwent MS como un jugador. Es un cliente del BFF, igual que el frontend. Plan completo y fases: [docs/plan-mcp-server.md](../docs/plan-mcp-server.md).

**Estado:** Fase 0. Solo existe la tool `ping`.

## Cómo funciona

- **Transporte stdio:** Claude Code arranca `java -jar gwent-mcp.jar` como proceso hijo y le habla por stdin/stdout con JSON-RPC. No hay puertos ni servidor web.
- **stdout es del protocolo:** cualquier otra cosa que se escriba ahí corta la conexión. Por eso no hay banner y los logs van solo a `%LOCALAPPDATA%\GwentMS\logs\mcp-server.log` (`logback-spring.xml`). Se puede cambiar con la variable `GWENT_MCP_LOG`.
- **Tools:** métodos con `@McpTool` en beans de Spring (paquete `tools`). Spring AI (1.1.x, la línea compatible con Spring Boot 3.5) los encuentra al arrancar, arma el JSON Schema de los parámetros y los publica.

## Compilar y probar

```bash
mvn clean package                                   # tests + target/gwent-mcp.jar
node scripts/probar-stdio.mjs target/gwent-mcp.jar ping   # initialize, tools/list y tools/call a mano
npx @modelcontextprotocol/inspector                 # interfaz gráfica para llamar tools (comando: java, args: -jar target/gwent-mcp.jar)
```

`probar-stdio.mjs` muestra cada mensaje del protocolo y falla si algo que no es JSON-RPC sale por stdout.

## Registrar en Claude Code

Claude Code tiene que usar una copia del jar: si apuntara a `target/`, Windows bloquearía el archivo y no se podría recompilar.

```powershell
New-Item -ItemType Directory -Force "$env:LOCALAPPDATA\GwentMS\mcp" | Out-Null
Copy-Item target\gwent-mcp.jar "$env:LOCALAPPDATA\GwentMS\mcp\gwent-mcp.jar" -Force
claude mcp add --scope local gwent -- java -jar "$env:LOCALAPPDATA\GwentMS\mcp\gwent-mcp.jar"
claude mcp get gwent        # debería decir "Connected"
```

Después de copiar un jar nuevo, hay que reiniciar la sesión de Claude Code (o reconectar con `/mcp`) para que tome los cambios.
