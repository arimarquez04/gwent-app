# gwent-mcp

Servidor MCP (Model Context Protocol) para que una sesión de Claude, en Claude Code o Claude Desktop, use Gwent MS como un jugador: arme mazos, desafíe y juegue partidas completas siguiendo las instrucciones que se le den.

Es un **cliente del BFF**, igual que el frontend: no accede a la base ni a los servicios internos, y el jugador lo identifica el JWT de su cuenta. Plan y fases: [docs/plan-mcp-server.md](../docs/plan-mcp-server.md).

## Puesta en marcha

Requisitos: Java 21, Maven y la aplicación levantada (`scripts\start.ps1`).

```powershell
cd mcp-server
mvn clean package                     # tests + target\gwent-mcp.jar

# Claude usa una copia del jar: si apuntara a target\, Windows lo bloquearía y no se podría recompilar
New-Item -ItemType Directory -Force "$env:LOCALAPPDATA\GwentMS\mcp" | Out-Null
Copy-Item target\gwent-mcp.jar "$env:LOCALAPPDATA\GwentMS\mcp\gwent-mcp.jar" -Force
```

### Claude Code

Con el script, desde la raíz del repo (pide la clave sin mostrarla):

```powershell
scripts\registrar-mcp.ps1 -Identificador tuGameId#1234 -Permisos
```

1. Compila el MCP si hace falta y copia el jar.
2. **Verifica la cuenta** contra la aplicación: con una clave incorrecta no registra nada.
3. Registra el servidor en Claude Code (`--scope local`), reemplazando uno anterior con el mismo nombre.
4. Con `-Permisos`, agrega los permisos de la sección siguiente, sumándolos a los que ya haya.

Opciones:
- `-Nombre gwent-b` registra otro servidor, por ejemplo una segunda cuenta para que Claude juegue contra sí mismo.
- `-SinVerificar` registra sin comprobar la cuenta (con la aplicación caída igual registra, avisando).

`scripts\start.ps1` también recompila el MCP cuando cambia su código. Si una sesión de Claude Code lo está usando, Windows bloquea el jar: el script avisa, y hay que cerrar la sesión (o desconectar el servidor con `/mcp`) y volver a correrlo.

A mano, lo mismo es:

```powershell
claude mcp add --scope local gwent -e GWENT_IDENTIFIER=tuGameId#1234 -e GWENT_PASSWORD=tuClave -- java -jar "$env:LOCALAPPDATA\GwentMS\mcp\gwent-mcp.jar"
claude mcp get gwent        # debería decir "Connected"
```

- Con `--scope local`, las credenciales quedan en `~/.claude.json` (tu usuario, este proyecto): no van al repo.
- Después de un jar nuevo, reiniciá la sesión (o reconectá con `/mcp`).

### Claude Desktop

En `%APPDATA%\Claude\claude_desktop_config.json`:

```json
{
  "mcpServers": {
    "gwent": {
      "command": "java",
      "args": ["-jar", "C:\\Users\\<usuario>\\AppData\\Local\\GwentMS\\mcp\\gwent-mcp.jar"],
      "env": { "GWENT_IDENTIFIER": "tuGameId#1234", "GWENT_PASSWORD": "tuClave" }
    }
  }
}
```

### Variables de entorno

| Variable | Para qué | Por defecto |
|---|---|---|
| `GWENT_IDENTIFIER` | Usuario, email o gameId#tag de la cuenta | (obligatoria para jugar) |
| `GWENT_PASSWORD` | Clave de esa cuenta | (obligatoria para jugar) |
| `GWENT_BFF_URL` | Dónde está el BFF | `http://localhost:8080` |
| `GWENT_MCP_LOG` | Archivo de log | `%LOCALAPPDATA%\GwentMS\logs\mcp-server.log` |

### Permisos (que Claude no pida confirmación en cada jugada)

Claude Code pide permiso antes de cada tool de un MCP. Para jugar sin interrupciones y que **solo** pida confirmación para `borrar_mazo` y `abandonar_partida`, que no se deshacen, se agrega esto en `.claude/settings.local.json` del proyecto (no se commitea). `registrar-mcp.ps1 -Permisos` lo hace solo.

```json
{
  "permissions": {
    "allow": [
      "mcp__gwent__ping", "mcp__gwent__ver_sesion", "mcp__gwent__ver_perfil", "mcp__gwent__ver_ranking",
      "mcp__gwent__ver_coleccion", "mcp__gwent__ver_catalogo", "mcp__gwent__listar_mazos", "mcp__gwent__ver_mazo",
      "mcp__gwent__ver_desafios", "mcp__gwent__ver_partida", "mcp__gwent__esperar_turno",
      "mcp__gwent__desbloquear_cartas", "mcp__gwent__crear_mazo", "mcp__gwent__editar_mazo", "mcp__gwent__activar_mazo",
      "mcp__gwent__desafiar", "mcp__gwent__aceptar_desafio", "mcp__gwent__rechazar_desafio", "mcp__gwent__cancelar_desafio",
      "mcp__gwent__mulligan", "mcp__gwent__jugar_carta", "mcp__gwent__usar_lider", "mcp__gwent__pasar_ronda"
    ]
  }
}
```

## Qué puede hacer Claude

### Tools

| Tool | Parámetros | Qué hace |
|---|---|---|
| `ping` | — | Comprueba que el servidor responde. No necesita la aplicación ni una cuenta. |
| `ver_sesion` | — | Con qué cuenta juega. Inicia sesión si hace falta: prueba la conexión y las credenciales. |
| `ver_perfil` | — | Apodo, gameId#tag, nivel, victorias/derrotas/empates y puesto en el ranking. |
| `ver_ranking` | `cantidad?` (1-100, 20) | Ranking global, con el `jugadorId` de cada uno (para desafiar). |
| `ver_coleccion` | `faccion?`, `tipo?` | Cartas propias con sus copias. |
| `ver_catalogo` | `faccion?`, `tipo?` | Todas las cartas, con la habilidad explicada y las copias propias (0 = sin desbloquear). |
| `desbloquear_cartas` | `cartaIds`, `copias?` (1-3) | Agrega copias a la colección (un pedido por copia: el backend rechaza ids repetidos). |
| `listar_mazos` | — | Mazos con id, facción, estado, líder y unidades. |
| `ver_mazo` | `mazoId` | Detalle de un mazo y cuántas unidades le faltan para activarlo. |
| `crear_mazo` | `nombre`, `faccion`, `cartas` [{`cartaId`, `cantidad`}], `liderId?` | Crea un mazo inactivo. |
| `editar_mazo` | `mazoId`, `nombre?`, `liderId?`, `quitarLider?`, `cartas?` | Lo que no se indica queda igual; `cartas` reemplaza todas. |
| `activar_mazo` | `mazoId` | Lo deja listo para jugar (22 unidades mínimas; uno activo por facción). |
| `borrar_mazo` ⚠️ | `mazoId` | No se deshace (`destructiveHint`). |
| `ver_desafios` | — | Desafíos recibidos y enviados pendientes, con apodos. |
| `desafiar` | `jugadorId`, `mazoId` | Envía un desafío. |
| `aceptar_desafio` | `desafioId`, `mazoId` | Empieza la partida (en mulligan). |
| `rechazar_desafio`, `cancelar_desafio` | `desafioId` | Rechazar uno recibido o cancelar uno enviado. |
| `ver_partida` | `partidaId?` | La mesa completa y "Qué podés hacer". Sin id, la partida en curso (o la última, si terminó). |
| `esperar_turno` | `segundos?` (5-120, 50) | Consulta cada 2 s hasta que te toca o termina la partida, y devuelve la mesa. |
| `mulligan` | `cartaIds` (0 a 2) | Cambia cartas de la mano al empezar (una vez). |
| `jugar_carta` | `cartaId`, `fila?`, `objetivoId?`, `reviveId?`, `reviveFila?` | Juega una carta con los parámetros que indica "Qué podés hacer". |
| `usar_lider` | `objetivoId?`, `descartarIds?` | La habilidad del líder (una vez por partida). |
| `pasar_ronda` | — | No jugás más en esta ronda. |
| `abandonar_partida` ⚠️ | — | Perdés la partida. No se deshace (`destructiveHint`). |

### Resources

Documentos que el cliente carga cuando los necesita (en Claude Code se mencionan con `@gwent:gwent://reglas`).

| URI | Contenido |
|---|---|
| `gwent://reglas` | Reglas del juego: rondas, vidas, filas, clima, habilidades, líder e ideas de estrategia (`src/main/resources/mcp/reglas.md`). |
| `gwent://catalogo` | Todas las cartas por facción, con la habilidad explicada y las copias de la cuenta. |

### Prompts

Instrucciones listas para empezar una tarea (en Claude Code: `/mcp__gwent__jugar_partida agresivo`).

| Prompt | Argumentos | Qué le pide a Claude |
|---|---|---|
| `jugar_partida` | `estilo?`: agresivo, equilibrado o conservador | Jugar una partida completa: aceptar un desafío si hace falta, mulligan, cada turno con "Qué podés hacer", `esperar_turno` entre jugadas y un resumen al final. |
| `armar_mazo` | `faccion` | Armar y activar un mazo de 22 unidades o más con la colección. |

## Cómo está armado

```
mcp-server/src/main/java/com/arimar/gwent/mcp/
  GwentMcpApplication     arranque: Spring Boot sin servidor web (transporte stdio)
  config/                 GwentProperties (variables de entorno), reloj
  bff/                    cómo habla con Gwent MS
    BffHttp                 pedido HTTP: desenvuelve data, ErrorDTO → BffException, X-Correlation-Id
    SesionJugador           login con las credenciales, token en memoria, renovación antes de vencer
    BffClient               lo que usan las tools: token + un reintento ante 401
    Apodos                  UUID → apodo, con caché
    dto/Dto                 records espejo del JSON del BFF
  texto/                  lo que lee Claude
    Formato                 mesa, mazos, colección… en texto con [id N] para cada acción
    Textos                  facciones, filas y habilidades en castellano; normaliza lo que escribe Claude
  juego/JugadasValidas    qué puede hacer el jugador y con qué parámetros; valida antes de llamar al BFF
  tools/                  las tools (@McpTool), una clase por área
  recursos/               resources (@McpResource) y prompts (@McpPrompt)
```

- **Transporte stdio:** Claude arranca `java -jar gwent-mcp.jar` como proceso hijo y le habla por stdin/stdout con JSON-RPC. **stdout es del protocolo**: no hay banner y los logs van solo a archivo (`logback-spring.xml`).
- **Tools, resources y prompts** son métodos anotados en beans de Spring. Spring AI (línea 1.1.x, la compatible con Spring Boot 3.5) los encuentra al arrancar y arma el JSON Schema de los parámetros desde la firma del método (y desde `@JsonPropertyDescription` en records como `CartaEnMazo`).
- **Errores:** una excepción en una tool llega a Claude como `isError: true` con el mensaje. Los mensajes están pensados para que se corrija solo: la cuenta no configurada, la app caída, "no es tu turno", la lista de opciones válidas. Lo que se detecta antes de llamar al BFF se explica sin llamarlo.
- **La partida:** las acciones van sobre la partida en curso (solo puede haber una) y devuelven la mesa nueva, una llamada por jugada. Si termina mientras juega el rival, la sesión recuerda la última partida y muestra el resultado.

### Seguir una acción de Claude en los logs

Cada llamada de tool tiene su id (`mcp-xxxxxxxx`) y lo manda en `X-Correlation-Id` a todos los pedidos que hace. Para verla de punta a punta:

```powershell
Select-String mcp-1a2b3c4d "$env:LOCALAPPDATA\GwentMS\logs\mcp-server.log"   # la tool y su resultado
scripts\logs.ps1 -Buscar mcp-1a2b3c4d                                           # lo que hizo en cada servicio
```

## Pruebas

```powershell
mvn test                                                    # 61 tests, sin levantar nada
node scripts/probar-stdio.mjs target/gwent-mcp.jar ping     # el protocolo a mano: initialize, tools/list, tools/call
npx @modelcontextprotocol/inspector                         # interfaz gráfica (comando: java, args: -jar target/gwent-mcp.jar)
```

- Los tests del cliente y de las tools usan un BFF simulado (`MockRestServiceServer`): verifican el JSON exacto que sale y cómo se lee lo que vuelve.
- `JugadasValidasTest` cubre cada tipo de carta y de líder; las partidas de prueba se arman con `juego/Mesa`, sin escribir JSON.
- `scripts/cliente-mcp.mjs` es un cliente MCP mínimo para escenarios con varias llamadas y varias cuentas a la vez (como `gwent-a` contra `gwent-b`); con él se probó una partida completa entre dos sesiones.
- `probar-stdio.mjs` falla si algo que no es JSON-RPC sale por stdout.

## Limitaciones conocidas

- **Sin búsqueda de jugadores por gameId#tag:** el rival se elige del ranking (`ver_ranking`), como en el frontend.
- **Sin WebSockets:** `esperar_turno` consulta cada 2 s. Con dos partidas en paralelo, eso suma pedidos en los logs.
- **Versión del protocolo:** el SDK de esta versión de Spring AI negocia la `2024-11-05`; Claude Code la acepta. Por eso los campos `title` de resources y prompts no viajan.
- **Mensajes del backend:** algunos llegan en inglés ("Deck not found"); Claude los entiende igual.
