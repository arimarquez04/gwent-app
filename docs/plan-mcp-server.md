# Plan: servidor MCP para que Claude use Gwent MS

- **Estado:** fases 0 a 5 hechas (2026-11-30): el módulo `mcp-server/` tiene todas las tools, los resources y los prompts, y está documentado en su [README](../mcp-server/README.md). Fase 6 hecha (2026-12-01): Claude contra un bot y Claude contra Claude, resultados abajo. Fase 7 hecha (2026-12-01): `scripts/start.ps1` recompila el MCP cuando cambia y `scripts/registrar-mcp.ps1` verifica la cuenta, lo registra en Claude Code y, con `-Permisos`, aplica D4. **Todas las fases del plan están completas.** Decisiones tomadas: D1 Spring AI, D2 solo stdio, D3 una cuenta por instancia, D4 confirmar solo `borrar_mazo` y `abandonar_partida`.
- **Fecha:** 2026-11-30
- **Objetivo:** un servidor MCP en Java que le dé a una sesión de Claude (Claude Code o Claude Desktop) las herramientas para usar la aplicación como un jugador: consultar su colección, armar mazos, desafiar y jugar partidas, siguiendo las instrucciones que se le den.

---

## 1. Qué es un MCP, en términos de Spring

| Concepto MCP | Equivalente conocido | Detalle |
|---|---|---|
| Servidor MCP | Un `@RestController` cuyo cliente es el modelo y no un navegador | Expone *tools* que Claude puede llamar. |
| Tool | Un método Java con nombre, descripción y parámetros | La librería genera el JSON Schema desde la firma; Claude lee la descripción para decidir cuándo llamarla. |
| Transporte stdio | — | Claude Code arranca el jar como proceso hijo y se comunican por JSON-RPC sobre stdin/stdout. Sin puertos ni HTTP. **Nada puede escribir en stdout salvo el protocolo**: los logs van a un archivo. |
| Resource | Un documento de solo lectura | Por ejemplo, las reglas del juego, que Claude lee cuando las necesita. |
| Prompt | Una plantilla de instrucciones | Por ejemplo, «jugá una partida agresiva», que el usuario elige al empezar. |

## 2. Arquitectura

```text
Claude Code ──stdio──► gwent-mcp (Spring Boot, sin servidor web)
                           │ RestClient + JWT del jugador
                           ▼
                        BFF :8080  ──►  auth / jugador / ingame / solicitud / ranking
```

- **Módulo nuevo `mcp-server/` dentro de gwent-app.** No es un microservicio: es un **cliente del BFF**, igual que el frontend. No accede a la base ni a los servicios internos, así que se mantienen las reglas de seguridad: el JWT identifica al jugador y nunca se envía un userId.
- **Stack:** Java 21 y Spring Boot 3.5, como el resto, más el starter de MCP de Spring AI (ver la decisión D1).
- **Una cuenta por instancia:** las credenciales llegan por variables de entorno en la configuración del MCP (`GWENT_IDENTIFIER`, `GWENT_PASSWORD`). El servidor hace login al arrancar y vuelve a loguearse ante un 401. **La clave nunca pasa por el chat.**
- **Claude contra Claude:** dos instancias registradas como `gwent-a` y `gwent-b`, con cuentas distintas.
- **Trazabilidad:** el MCP manda su propio `X-Correlation-Id` en cada tool. Así cada acción de Claude se sigue en los logs de todos los servicios (ver «Logging» en `CLAUDE.md`).

## 3. Herramientas (tools)

Las tools usan el lenguaje del juego, no el de los endpoints. Cada respuesta es un texto pensado para el modelo, con los ids que necesita para la próxima acción.

> **Cambio en la fase 2:** el plan original preveía además los datos estructurados en JSON. Al ver las salidas reales, el texto ya trae todo lo necesario y duplicarlo en JSON solo gastaría contexto del modelo; se devuelve solo texto.

| Grupo | Tool | Qué hace | Endpoint del BFF |
|---|---|---|---|
| Cuenta | `ver_perfil` | Apodo, estadísticas, puesto en el ranking | `GET /api/players/me`, `GET /api/v1/ranking/me` |
| Colección | `ver_coleccion(faccion?, tipo?)` | Cartas propias y copias | `GET /api/v1/players/me/cards` |
| | `ver_catalogo(faccion?, tipo?)` | Todas las cartas, con las habilidades explicadas | `GET /api/v1/cards` |
| | `desbloquear_cartas(ids)` | +1 copia de cada carta | `POST /api/v1/players/me/cards` |
| Mazos | `listar_mazos`, `ver_mazo(id)` | Mazos con unidades y problemas | `GET /api/v1/players/me/mazos[/{id}]` |
| | `crear_mazo`, `editar_mazo`, `activar_mazo` | Crear, editar y activar; los errores de copias o del mínimo de 22 unidades vuelven explicados | `POST`, `PUT`, `PATCH …/activate` |
| | `borrar_mazo` ⚠️ | Destructiva: pide confirmación | `DELETE /api/v1/players/me/mazos/{id}` |
| Desafíos | `ver_desafios`, `ver_ranking` | Recibidos, enviados y posibles rivales | `GET /api/v1/solicitudes/*`, `GET /api/v1/ranking/leaderboard` |
| | `desafiar(rival, mazoId)`, `aceptar_desafio`, `rechazar_desafio`, `cancelar_desafio` | | `POST /api/v1/solicitudes[/{id}/…]` |
| Partida | `ver_partida` | **La principal:** tablero, puntajes, vidas, mano con ids y **jugadas válidas** | `GET /api/v1/partidas/activa`, `GET /api/v1/partidas/{id}` |
| | `esperar_turno(timeoutSeg)` | Consulta la partida hasta que le toque o termine, para que Claude no haga polling a ciegas | `GET /api/v1/partidas/{id}` (polling cada ~2 s) |
| | `mulligan(ids)`, `jugar_carta(…)`, `usar_lider(…)`, `pasar_ronda` | | `POST /api/v1/partidas/{id}/…` |
| | `abandonar_partida` ⚠️ | Destructiva: pide confirmación | `POST /api/v1/partidas/{id}/abandonar` |

### Dos decisiones de diseño para que el modelo juegue bien

1. **`ver_partida` calcula las jugadas válidas** con la misma lógica que `frontend/src/pages/PartidaPage.tsx`. Por ejemplo:
   - «Batidor del bosque (id 812): ágil, elegí fila CUERPO_A_CUERPO o DISTANCIA».
   - «Señuelo (id 820): objetivo = una de tus unidades no héroe [ids…]».

   Así Claude no adivina parámetros y se evitan los 422.
2. **Los errores vuelven como resultado de la tool** (`isError: true`) con el mensaje del `ErrorDTO`, en vez de una excepción. Si recibe «No es tu turno» o «El mazo necesita 22 unidades», Claude puede corregirse solo.

### Resources y prompts

- `gwent://reglas`: resumen de `AbilityRules.md`.
- `gwent://catalogo`: el catálogo completo.
- Prompt `jugar_partida(estilo)`: cómo encarar una partida (cuándo pasar, cómo guardar cartas para la ronda 3).

## 4. Fases

| Fase | Duración | Acciones | Entregable |
|---|---|---|---|
| 0. Decisiones y esqueleto | ½ día | Confirmar las versiones actuales del starter MCP de Spring AI y del SDK de Java. Crear `mcp-server/` con `spring.main.web-application-type=none`, banner apagado y logs a archivo. Tool `ping`, probada con MCP Inspector (`npx @modelcontextprotocol/inspector`). Registrar en Claude Code: `claude mcp add gwent -- java -jar mcp-server.jar`. | Claude Code ve y llama `ping`. |
| 1. Cliente del BFF y sesión | 1 día | `BffClient` con `RestClient` y DTOs propios (no se reutiliza `GenericRestInvoker`: su interceptor depende de un request de servlet entrante, que acá no existe). `SesionJugador`: login con las variables de entorno, token en memoria y relogin ante un 401. Tests con `MockRestServiceServer`. | Login, relogin y errores probados. |
| 2. Tools de consulta | 1 día | `ver_perfil`, `ver_coleccion`, `ver_catalogo`, `listar_mazos`, `ver_mazo`, `ver_desafios`, `ver_ranking`, `ver_partida` (sin jugadas válidas). Un formateador de texto por tipo de dato, con su test. | Claude puede consultar todo. |
| 3. Acciones fuera de la partida | 1 día | Colección, mazos y desafíos. `borrar_mazo` con `destructiveHint`. | Claude arma un mazo y desafía. |
| 4. Partida | 2 días | Mulligan, jugar carta, líder, pasar, abandonar y `esperar_turno` (timeout configurable, polling cada 2 s). `JugadasValidas` como clase pura, con tests por tipo de carta (ágil, cuerno, Mardroeme, señuelo, médico con revivir, cada líder con objetivo). | Claude juega una partida completa. |
| 5. Resources, prompt y documentación | ½ día | Reglas, catálogo, prompt de partida. README del módulo: compilar, registrar en Claude Code y Desktop, variables de entorno. | Módulo documentado. |
| 6. Prueba de punta a punta | 1 día | Claude (`gwent-a`) contra el bot de la prueba E2E, y después Claude contra Claude (`gwent-a` y `gwent-b`). Seguir cada acción por correlationId. Medir llamadas por turno y ajustar descripciones y salidas si Claude se confunde. | Partidas completas sin intervención. |
| 7. (Opcional) Integración al arranque | ½ día | `scripts/start.ps1` compila también el MCP; `scripts/registrar-mcp.ps1` lo agrega a Claude Code. | Un comando para dejarlo listo. |

**Total estimado:** 6 a 7 días de trabajo.

### Resultado de la fase 6 (2026-12-01): Claude contra el bot

Una sesión de Claude Code en modo no interactivo (`claude -p`), con el MCP registrado y los permisos de D4, recibió solo el prompt `jugar_partida(equilibrado)`. El rival fue un bot con `scripts/cliente-mcp.mjs`.

| Medida | Resultado |
|---|---|
| Resultado | Claude ganó 2-0 (26-22 y 9-8), sin perder vidas y con 7 cartas de sobra |
| Llamadas a tools | 32 (10 `jugar_carta`, 11 `esperar_turno`, 1 `usar_lider`, 2 `pasar_ronda`, 1 mulligan; el resto, encontrar y aceptar el desafío) |
| Errores de parámetros | 0: usó siempre los parámetros de "Qué podés hacer" |
| Llamadas por jugada | 2 (`esperar_turno` y la acción); 1 cuando el rival ya pasó |
| Duración y costo | 88 s, USD 1,19 |

Juego razonado en cada jugada: el espía para robar cartas, el clima contra la fila fuerte del rival, el señuelo para recuperar el espía que le dejó el rival y jugarlo como propio, el héroe guardado para que no lo afecte la quema y el pase con ventaja de cartas.

Encontró un bug de presentación: un señuelo jugado aparecía como "Señuelo null" en el tablero, porque es una especial sin fuerza. Corregido en `Formato.enCampo`, con su test.

### Resultado de la fase 6 (2026-12-01): Claude contra Claude

Dos sesiones de `claude -p`, cada una con su configuración MCP (`--mcp-config`): A (`jugar_partida(conservador)`) aceptó el desafío; B (`jugar_partida(agresivo)`) lo envió.

| Medida | A (conservador) | B (agresivo) |
|---|---|---|
| Resultado | **Ganó 2-1** (10-32, 46-41, 38-24) | Perdió |
| Llamadas / errores | 43 / 0 | 55 / 0 |
| Duración y costo | 3 min, USD 1,50 | 3 min 15 s, USD 1,68 |

Los estilos se notaron: A cedió la ronda 1 barato para llegar a la 2 con más cartas, y en la 3 dejó el cuerno para el final; B ganó la ronda 1 con su líder y la reunión de lobos, y en su análisis final reconoció que en la ronda 2 gastó de más.

Hallazgos, corregidos:
- `esperar_turno` respondía "no tenés partida" al instante mientras el rival no aceptaba: B la llamó 10 veces seguidas. Ahora, con un desafío enviado pendiente, espera a que lo acepten (y avisa si lo rechazan o cancelan).
- A dudó si el clima anulaba el doble de su líder: es así por diseño (bajo clima, ningún efecto mejora a una unidad no héroe), pero `gwent://reglas` no lo decía. Agregado.

## 5. Riesgos y huecos conocidos

| Riesgo | Impacto | Mitigación |
|---|---|---|
| No hay búsqueda de jugadores por gameId#tag | `desafiar` tiene que elegir el rival del ranking | Igual que el frontend; si hace falta, agregar un endpoint de búsqueda en el BFF. |
| No hay WebSockets | Esperar al rival requiere polling | `esperar_turno` concentra el polling en una sola llamada larga. |
| DT-13: crear partidas acepta cualquier JWT | El MCP no lo empeora (pasa por el BFF), pero no lo arregla | Sigue pendiente en `docs/deuda-tecnica.md`. |
| Respuestas grandes (el catálogo tiene 91 cartas) | Gasta contexto del modelo | Filtros y resúmenes por defecto; el detalle, bajo pedido. |
| Salida en stdout que no sea del protocolo | Rompe la conexión stdio | Banner apagado, logs solo a archivo, test que lo verifique. |

## 6. Decisiones pendientes

| # | Decisión | Opciones | Recomendación |
|---|---|---|---|
| D1 | Librería | Spring AI (tools como métodos anotados, `@Tool` / `@McpTool`) o el SDK oficial de MCP para Java sin Spring AI (más código, pero muestra más del protocolo) | Spring AI: es Spring Boot, el stack que ya se usa. |
| D2 | Transporte | Solo stdio, o también streamable HTTP | Solo stdio al principio; HTTP si se quiere usar desde otra máquina. |
| D3 | Cuentas | Una cuenta por instancia, o una tool `usar_cuenta` que cambie de jugador | Una por instancia: más simple y sin mezclar identidades. |
| D4 | Confirmaciones | Qué acciones pide confirmar Claude Code | Solo `borrar_mazo` y `abandonar_partida`; las jugadas normales, sin confirmar. |
