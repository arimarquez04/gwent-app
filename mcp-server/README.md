# gwent-mcp

Servidor MCP para que una sesión de Claude (Claude Code o Claude Desktop) use Gwent MS como un jugador. Es un cliente del BFF, igual que el frontend. Plan completo y fases: [docs/plan-mcp-server.md](../docs/plan-mcp-server.md).

**Estado:** Fase 4. Claude puede jugar partidas completas: todas las tools del plan están implementadas.

## Tools

| Tool | Parámetros | Qué hace |
|---|---|---|
| `ping` | — | Comprueba que el servidor responde. No necesita la aplicación ni una cuenta. |
| `ver_sesion` | — | Con qué cuenta juega esta instancia. Inicia sesión si hace falta, así que también prueba la conexión y las credenciales. |
| `ver_perfil` | — | Apodo, gameId#tag, nivel, victorias/derrotas/empates y puesto en el ranking. |
| `ver_ranking` | `cantidad?` (1-100, 20) | Ranking global, con el `jugadorId` de cada uno (para desafiar). |
| `ver_coleccion` | `faccion?`, `tipo?` | Cartas propias con sus copias. |
| `ver_catalogo` | `faccion?`, `tipo?` | Todas las cartas, con habilidad explicada y cuántas copias se tienen (0 = sin desbloquear). |
| `listar_mazos` | — | Mazos con id, facción, estado, líder y unidades. |
| `ver_mazo` | `mazoId` | Detalle de un mazo y cuántas unidades le faltan para activarlo. |
| `ver_desafios` | — | Desafíos recibidos y enviados pendientes, con apodos. |
| `ver_partida` | `partidaId?` | La mesa completa: turno, vidas, filas, clima, mano (con los ids para jugar), cementerios y rondas. Sin id, la partida en curso. |
| `desbloquear_cartas` | `cartaIds`, `copias?` (1-3) | Agrega copias a la colección (un pedido por copia: el backend rechaza ids repetidos). |
| `crear_mazo` | `nombre`, `faccion`, `cartas` [{`cartaId`, `cantidad`}], `liderId?` | Crea un mazo inactivo. |
| `editar_mazo` | `mazoId`, `nombre?`, `liderId?`, `quitarLider?`, `cartas?` | Lo que no se indica queda igual; `cartas` reemplaza todas. |
| `activar_mazo` | `mazoId` | Lo deja listo para jugar (22 unidades mínimas; uno activo por facción). |
| `borrar_mazo` ⚠️ | `mazoId` | `destructiveHint`: la descripción le pide a Claude confirmar con el usuario. |
| `desafiar` | `jugadorId`, `mazoId` | Envía un desafío (el `jugadorId` sale de `ver_ranking`). |
| `aceptar_desafio` | `desafioId`, `mazoId` | Empieza la partida (en mulligan). |
| `rechazar_desafio`, `cancelar_desafio` | `desafioId` | Rechazar uno recibido o cancelar uno enviado. |

| `esperar_turno` | `segundos?` (5-120, 50) | Consulta cada 2 s hasta que te toca o termina la partida, y devuelve la mesa. |
| `mulligan` | `cartaIds` (0 a 2) | Cambia cartas de la mano al empezar (una vez). |
| `jugar_carta` | `cartaId`, `fila?`, `objetivoId?`, `reviveId?`, `reviveFila?` | Juega una carta; los parámetros que pide cada una están en "Qué podés hacer". |
| `usar_lider` | `objetivoId?`, `descartarIds?` | La habilidad del líder (una vez por partida). |
| `pasar_ronda` | — | No jugás más en esta ronda. |
| `abandonar_partida` ⚠️ | — | Perdés la partida. `destructiveHint`. |

### La partida

- `ver_partida` termina con **"Qué podés hacer"**: cada jugada posible con la tool y los parámetros exactos (`jugar_carta cartaId=812 fila=CUERPO_A_CUERPO|DISTANCIA`, `jugar_carta cartaId=820 objetivoId=501`…) y las cartas que no se pueden jugar ahora, con el motivo. Lo calcula `juego/JugadasValidas.java`, la misma lógica que usa el frontend.
- `jugar_carta` y `usar_lider` validan con esa misma clase antes de llamar al BFF. Completan lo que se deduce (la fila de una unidad no ágil, la única fila libre para un cuerno) y, si algo no cuadra, el error lista las opciones válidas.
- Las acciones van sobre la partida en curso (solo puede haber una) y devuelven la mesa actualizada: una llamada por jugada.
- Si la partida termina mientras juega el rival, `/activa` ya no la devuelve: el servidor recuerda la última partida de la sesión, así `esperar_turno` y `ver_partida` muestran el resultado.

Las reglas (copias, facción, límites, 22 unidades) las valida el backend: si rechaza algo, Claude recibe su mensaje con `isError`. Lo que se puede detectar antes de llamar (una carta repetida, 0 copias, una facción inexistente, una edición sin cambios) se explica sin llamar al BFF.

`scripts/cliente-mcp.mjs` es un cliente MCP mínimo para probar escenarios con varias llamadas en la misma sesión y con varias cuentas a la vez (como `gwent-a` y `gwent-b`).

Las salidas son texto pensado para el modelo (`texto/Formato.java`): siempre traen los ids que hacen falta para la próxima acción, con la forma `[id 812]`, y explican las habilidades en castellano (`texto/Textos.java`). Los filtros aceptan cómo lo escribe Claude: `"reino del norte"`, `"Scoia'tael"`, `"unidad"`.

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
