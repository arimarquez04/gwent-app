# gwent-mcp

Servidor MCP para que una sesión de Claude (Claude Code o Claude Desktop) use Gwent MS como un jugador. Es un cliente del BFF, igual que el frontend. Plan completo y fases: [docs/plan-mcp-server.md](../docs/plan-mcp-server.md).

**Estado:** Fase 1. Tools: `ping` y `ver_sesion`.

## Tools

| Tool | Qué hace |
|---|---|
| `ping` | Comprueba que el servidor responde. No necesita la aplicación ni una cuenta. |
| `ver_sesion` | Con qué cuenta juega esta instancia. Inicia sesión si hace falta, así que también prueba la conexión y las credenciales. |

Si una tool falla, Claude recibe `isError: true` con el motivo en castellano: no hay cuenta configurada, la clave es incorrecta, la aplicación no está levantada o el mensaje de error del backend.

## Cómo habla con Gwent MS

Paquete `bff`, en tres capas:

- `BffHttp`: el pedido HTTP. Desenvuelve el `data` del `GenericResponseDTO`, traduce el `ErrorDTO` a `BffException` (con el `message` del backend) y manda `X-Correlation-Id` (`mcp-xxxxxxxx`).
- `SesionJugador`: login con `GWENT_IDENTIFIER` y `GWENT_PASSWORD` la primera vez que se necesita, no al arrancar; así `ping` funciona aunque la aplicación esté caída. Guarda el token, lee del JWT quién es el jugador y vuelve a hacer login cuando el token está por vencer.
- `BffClient`: lo que usan las tools. Pedidos con token; ante un 401, nuevo login y un solo reintento.

Para seguir una acción de Claude por todos los servicios: buscar su `mcp-xxxxxxxx` en `mcp-server.log` y después en el visor (`scripts\logs.ps1 -Buscar mcp-xxxxxxxx`).

| Variable | Para qué | Por defecto |
|---|---|---|
| `GWENT_IDENTIFIER` | Usuario, email o gameId#tag de la cuenta | (obligatoria para jugar) |
| `GWENT_PASSWORD` | Clave de esa cuenta | (obligatoria para jugar) |
| `GWENT_BFF_URL` | Dónde está el BFF | `http://localhost:8080` |
| `GWENT_MCP_LOG` | Archivo de log | `%LOCALAPPDATA%\GwentMS\logs\mcp-server.log` |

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
claude mcp add --scope local gwent -e GWENT_IDENTIFIER=tuGameId#1234 -e GWENT_PASSWORD=tuClave -- java -jar "$env:LOCALAPPDATA\GwentMS\mcp\gwent-mcp.jar"
claude mcp get gwent        # debería decir "Connected"
```

Con `--scope local`, las credenciales quedan en `~/.claude.json` (tu usuario, este proyecto); no van al repo. Para cambiar de cuenta: `claude mcp remove gwent -s local` y volver a agregarlo. Para que Claude juegue contra sí mismo, registrá dos servidores (`gwent-a` y `gwent-b`) con cuentas distintas.

Después de copiar un jar nuevo, hay que reiniciar la sesión de Claude Code (o reconectar con `/mcp`) para que tome los cambios.
