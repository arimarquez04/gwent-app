# Ciclo de Vida de una Partida (ingame-service)

| | |
|---|---|
| **Versión** | 1.0 |
| **Fecha** | 2026-11-30 |
| **Responsable** | Arielito |
| **Audiencia** | Referente técnico / arquitecto |
| **Servicios involucrados** | `bff-service`, `ingame-service`, `jugador-service`, `ranking-service` (indirecto), `solicitud-service` (origen) |
| **Tablas afectadas** | `gw_partida`, `gw_carta_partida`, `gw_ronda`, `gw_jugador` (al terminar) |

---

## 1. Propósito y alcance

Describe el ciclo de vida completo de una **partida**: desde que se crea (al aceptar un desafío) hasta que termina y el resultado se refleja en las estadísticas del jugador y en el ranking. El foco está en las **decisiones de diseño, los límites de consistencia entre servicios y los riesgos**, no en las reglas de cada carta.

**Qué cubre:**
- Estados de la partida y sus transiciones.
- Reglas de turno, paso, resolución de ronda y fin de partida.
- La integración `ingame-service → jugador-service` al terminar y cómo llega al ranking.
- Modos de falla y sus consecuencias.

**Qué no cubre (ver documentos específicos):**
- Creación del desafío y aceptación → [solicitud-ciclo-desafio.md](solicitud-ciclo-desafio.md).
- Armado y activación de mazos, y qué pasa si se editan durante la partida → [ingame-mazos-y-cartas.md](ingame-mazos-y-cartas.md).
- Transiciones de zona de cada carta (`MAZO`, `MANO`, `CAMPO`, `CEMENTERIO`) → [MachineStates.md](../../MachineStates.md).
- Efecto y precedencia de habilidades, clima y líderes → [AbilityRules.md](../../AbilityRules.md).

**Fuente principal:** `ingame-service/src/main/java/com/arimar/gwent/ingameservice/service/PartidaService.java` (todas las reglas numeradas salen de ahí salvo que se indique otra fuente).

---

## 2. Glosario local

| Término | Definición |
|---|---|
| **J1 / J2** | Jugador uno y dos de la partida. J1 es siempre el actor del JWT que llamó a `createPartida`; cuando la partida nace de un desafío, J1 es **quien acepta** (ver inversión de roles en el documento de solicitud). |
| **Vidas** | Contador por jugador, empieza en 2. Perder una ronda (o empatarla) resta 1. Llegar a 0 termina la partida. |
| **Pasar** (*pass*) | El jugador renuncia a jugar más cartas en la ronda actual. Una vez que pasó, no puede actuar hasta la ronda siguiente. |
| **Paso automático** | Si tras jugar una carta o usar el líder la mano queda vacía, el sistema marca al jugador como "pasó" sin que lo pida. |
| **Mulligan** | Fase inicial en la que cada jugador puede cambiar hasta 2 cartas de su mano por cartas al azar de su mazo. |
| **Resolución de ronda** | Cálculo de la fuerza total de cada campo cuando ambos jugadores pasaron. Decide quién pierde vida. |
| **Vista por observador** (*viewer*) | El `PartidaDTO` se arma desde la perspectiva de quien consulta: ve su mano completa, pero de la del oponente solo la cantidad. |

---

## 3. Contexto: sistemas y responsabilidades

```mermaid
flowchart LR
    subgraph Cliente
        C[Jugador]
    end
    C -->|"/api/v1/partidas/**"| BFF[bff-service :8080]
    C -->|"/api/v1/solicitudes/{id}/aceptar"| BFF
    BFF -->|propaga JWT| IS[ingame-service :8083]
    BFF --> SS[solicitud-service :8086]
    SS -->|"POST /ingame/v1/partidas<br/>(única vía de creación)"| IS
    IS -->|"POST /api/v1/players/match-result<br/>(al terminar, best-effort)"| JS[jugador-service :8082]
    JS --> DBJ[(gw_jugador)]
    RS[ranking-service :8084] -.->|lectura directa<br/>DT-01| DBJ
    IS --> DBP[(gw_partida<br/>gw_carta_partida<br/>gw_ronda)]
```

*Qué responde este diagrama:* quién crea la partida, quién la juega y por qué camino llega el resultado al ranking. Lo que el texto no transmite tan bien: **el ranking no recibe ningún evento**; se entera porque lee la misma tabla que escribe `jugador-service`.

| Componente | Responsabilidad en este proceso |
|---|---|
| `bff-service` | Expone `GET /{id}`, `mulligan`, `jugar-carta`, `pasar`, `usar-lider`. **No expone la creación** (`POST /api/v1/partidas` fue retirado del `PartidaGatewayController`): la partida solo nace al aceptar un desafío. |
| `solicitud-service` | Única vía pública de creación: llama a `POST /ingame/v1/partidas` con el JWT de quien acepta. |
| `ingame-service` | Dueño del estado de la partida. Valida turno, aplica habilidades, resuelve rondas, decide ganador. |
| `jugador-service` | Acumula victorias / derrotas / empates en `gw_jugador`. |
| `ranking-service` | Calcula posición y tasa de victorias leyendo `gw_jugador` directamente (entidad `@Immutable`). |

---

## 4. Máquina de estados de la Partida

```mermaid
stateDiagram-v2
    [*] --> MULLIGAN : createPartida<br/>(reparte 10 cartas a cada uno)

    MULLIGAN --> MULLIGAN : mulligan de un jugador<br/>(el otro aún no)
    MULLIGAN --> EN_CURSO : mulligan del segundo jugador<br/>rondaActual = 1

    EN_CURSO --> EN_CURSO : jugar-carta / usar-lider / pasar<br/>(cambia turno)
    EN_CURSO --> EN_CURSO : ambos pasaron y nadie llegó a 0 vidas<br/>(resolverRonda → ronda+1)
    EN_CURSO --> TERMINADA : ambos pasaron y alguien llegó a 0 vidas
    MULLIGAN --> TERMINADA : abandonar (gana el rival)
    EN_CURSO --> TERMINADA : abandonar (gana el rival)

    TERMINADA --> [*] : notificarResultado → jugador-service
```

*Qué responde:* en qué estado acepta cada operación. Los estados son `EstadoPartida { MULLIGAN, EN_CURSO, TERMINADA }`.

| Operación | `MULLIGAN` | `EN_CURSO` | `TERMINADA` |
|---|:---:|:---:|:---:|
| `GET /{id}` | ✅ | ✅ | ✅ |
| `mulligan` | ✅ (una vez por jugador) | 409 | 409 |
| `jugar-carta` / `pasar` / `usar-lider` | 409 | ✅ (solo en tu turno) | 409 |
| `abandonar` | ✅ | ✅ (sin importar el turno) | 409 |

Desde el 2026-11-30 cualquier participante puede abandonar (`POST /partidas/{id}/abandonar`): gana el rival y queda registrado en `abandonadaPor`. Sigue sin haber expiración por inactividad (§12, R3).

---

## 5. Reglas de negocio

### 5.1 Creación (`createPartida`)

| # | Regla | Error si se viola |
|---|---|---|
| CP-1 | El actor no puede jugar contra sí mismo. | 422 |
| CP-2 | `mazoId` debe existir y pertenecer al actor. Si existe pero es de otro, se responde igual que si no existiera (no se revela su existencia). | 404 |
| CP-3 | `mazoId` debe estar `ACTIVO`. | 422 |
| CP-4 | `mazoOponenteId` debe existir, pertenecer a `oponenteId` y estar `ACTIVO`. | 404 / 422 |
| CP-5 | Ni el actor ni el oponente pueden tener otra partida en estado distinto de `TERMINADA`. | 409 |
| CP-6 | Estado inicial: `MULLIGAN`, `rondaActual = 0`, 2 vidas cada uno. | — |
| CP-7 | El turno inicial se sortea al 50 % (`Random.nextBoolean()`) **en la creación**, no al terminar el mulligan. | — |
| CP-8 | Se instancian todas las cartas del mazo como `CartaPartida` en zona `MAZO` (excepto las de tipo `LIDER`), se barajan y se roban 10 (o menos si el mazo es más chico). | — |
| CP-9 | Si **cualquiera** de los dos líderes es `LIDER_CANCEL_LEADER`, ambos líderes quedan marcados como usados para toda la partida. | — |

### 5.2 Mulligan

| # | Regla | Error |
|---|---|---|
| MU-1 | Solo en estado `MULLIGAN` y una sola vez por jugador. No depende del turno: ambos pueden hacerlo en cualquier orden. | 409 |
| MU-2 | Máximo 2 cartas (`MAX_MULLIGAN`). Una lista vacía es válida (= "me quedo con la mano"). | 422 |
| MU-3 | Cada carta devuelta debe estar en la mano del actor. Por cada carta devuelta se roba una al azar del mazo; **la carta recién devuelta puede volver a salir**. | 422 |
| MU-4 | Cuando el segundo jugador completa su mulligan: estado → `EN_CURSO`, `rondaActual = 1`, y se auto-activa `LIDER_DRAW_EXTRA` (roba 1) para quien lo tenga. | — |

### 5.3 Acciones de turno (jugar carta, usar líder, pasar)

| # | Regla | Error |
|---|---|---|
| TU-1 | Partida en `EN_CURSO` y `turnoJugadorId == actor`. | 409 |
| TU-2 | El actor no debe haber pasado en esta ronda. | 409 |
| TU-3 | `jugar-carta`: la carta debe ser del actor, de esta partida y estar en `MANO`. | 404 / 422 |
| TU-4 | `jugar-carta`: tipos jugables = `UNIDAD`, `CLIMA` y los `ESPECIAL` con habilidad `DECOY`, `CLIMA_LIMPIO`, `SCORCH`, `MARDROEME`, `CUERNO_DEL_COMANDANTE`. Cualquier otro → error. | 422 |
| TU-5 | Cartas de slot lateral (`MARDROEME`, `CUERNO_DEL_COMANDANTE`) requieren fila concreta (no `AGIL`) y la fila no puede tener ya un slot lateral del mismo jugador. | 422 |
| TU-6 | Cartas `AGIL` requieren `fila` = `CUERPO_A_CUERPO` o `DISTANCIA`. | 422 |
| TU-7 | `usar-lider`: el líder no debe estar usado. Consume el turno igual que jugar una carta. | 409 |
| TU-8 | **Paso automático**: si después de jugar carta o usar líder la mano queda vacía, el jugador queda como "pasó". | — |
| TU-9 | **Cambio de turno**: tras actuar, el turno pasa al oponente **solo si el oponente no pasó**. Si el oponente ya pasó, el actor conserva el turno y sigue jugando hasta pasar o quedarse sin cartas. | — |
| TU-10 | Si tras la acción ambos jugadores pasaron → se ejecuta la resolución de ronda (§5.4) dentro de la misma request. | — |

### 5.4 Resolución de ronda (`resolverRonda`)

| # | Regla |
|---|---|
| RR-1 | Se calcula la fuerza total de cada campo con clima activo, cuernos, vínculos y efectos de líder (detalle en `AbilityRules.md` §Orden de precedencia). |
| RR-2 | Mayor fuerza gana: el perdedor pierde 1 vida. **Empate de ronda: ambos pierden 1 vida.** |
| RR-3 | Se persiste una `Ronda` con los puntajes de ambos y el ganador (o `empate = true`). |
| RR-4 | **Todas** las cartas en `CAMPO` de ambos jugadores van a `CEMENTERIO`, incluidos climas y slots laterales. El clima no persiste entre rondas. |
| RR-5 | Se reinician los flags de "pasó" de ambos jugadores. |
| RR-6 | Si la partida continúa: J1 y J2 roban **2 cartas tras la ronda 1** y **1 carta tras la ronda 2** (o menos si el mazo se agotó; no es error). |
| RR-7 | Empieza la ronda siguiente **el ganador de la ronda**; si fue empate, se sortea al 50 %. |

### 5.5 Fin de partida

| # | Regla |
|---|---|
| FP-1 | Ambos en 0 vidas → `TERMINADA`, `empate = true`, `ganadorId = null`. |
| FP-2 | Solo uno en 0 → `TERMINADA`, `ganadorId` = el otro. |
| FP-3 | Se fija `finishedAt`. Desde ese momento la partida es de solo lectura. |
| FP-4 | Existe una rama "tras 3 rondas, gana quien tenga más vidas". **Es inalcanzable con 2 vidas iniciales**: cada ronda resta al menos 1 vida, así que para llegar viva a la ronda 3 ambos tienen exactamente 1 vida, y la ronda 3 siempre deja a alguien en 0. Funciona como red de seguridad si se cambia `VIDAS_INICIALES`. *(Análisis propio sobre el código; no hay test que lo cubra.)* |
| FP-5 | Al quedar `TERMINADA`, `ingame-service` llama a `jugador-service` para registrar el resultado (§6.3). La llamada se hace desde las tres acciones que pueden cerrar una ronda: `jugar-carta`, `pasar` y `usar-lider` (esta última corregida el 2026-11-30, ver R1). |

---

## 6. Flujos

### 6.1 Camino feliz completo (vista de alto nivel)

```mermaid
sequenceDiagram
    autonumber
    participant B as Jugador B (J1)
    participant A as Jugador A (J2)
    participant BFF as bff-service
    participant SS as solicitud-service
    participant IS as ingame-service
    participant JS as jugador-service

    B->>BFF: POST /solicitudes/{id}/aceptar
    BFF->>SS: (JWT-B)
    SS->>IS: POST /ingame/v1/partidas
    IS-->>SS: PartidaDTO (MULLIGAN)
    SS-->>B: Solicitud ACEPTADA, partidaId

    par Mulligan en cualquier orden
        B->>BFF: POST /partidas/{id}/mulligan
        BFF->>IS: mulligan(J1)
    and
        A->>BFF: POST /partidas/{id}/mulligan
        BFF->>IS: mulligan(J2) → EN_CURSO, ronda 1
    end

    loop Cada ronda (máx. 3)
        loop Turnos alternados hasta que ambos pasen
            B->>BFF: jugar-carta / usar-lider / pasar
            BFF->>IS: valida turno, aplica efecto
            A->>BFF: GET /partidas/{id} (polling)
        end
        Note over IS: resolverRonda: puntajes,<br/>vidas, cementerio, robo
    end

    Note over IS: TERMINADA (ganador o empate)
    IS-)JS: POST /api/v1/players/match-result
    JS-->>IS: 204
```

*Qué responde:* el orden de interacción entre jugadores y servicios a lo largo de toda la partida. Nótese que **no hay notificación push**: el jugador que espera descubre que es su turno consultando `GET /partidas/{id}` (`esMiTurno`).

### 6.2 Una acción de turno con resolución de ronda

```mermaid
flowchart TD
    A[Request: jugar-carta / usar-lider / pasar] --> B{EN_CURSO y es mi turno?}
    B -- no --> E1[409]
    B -- sí --> C{Ya pasé esta ronda?}
    C -- sí --> E2[409]
    C -- no --> D[Aplicar acción<br/>carta → CAMPO + habilidad<br/>o efecto de líder<br/>o marcar 'pasó']
    D --> F{Mano vacía?}
    F -- sí --> G[Marcar 'pasó' automático]
    F -- no --> H
    G --> H{Ambos pasaron?}
    H -- no --> I{Oponente pasó?}
    I -- no --> J[Turno → oponente]
    I -- sí --> K[Conservo el turno]
    H -- sí --> L[resolverRonda]
    L --> M{Alguien en 0 vidas?}
    M -- no --> N[Robo 2 ó 1, ronda+1,<br/>turno al ganador o sorteo]
    M -- sí --> O[TERMINADA]
    O --> P[notificarResultado<br/>try/catch]
    J & K & N & P --> Q[save + PartidaDTO del actor]
```

*Qué responde:* la lógica de decisión dentro de **una** request. Todo ocurre en una única transacción (`@Transactional`) de `ingame-service`.

### 6.3 Registro del resultado y propagación al ranking

```mermaid
sequenceDiagram
    participant IS as ingame-service
    participant N as ResultadoPartidaNotifier
    participant JS as jugador-service
    participant DBJ as gw_jugador / gw_resultado_partida
    participant RS as ranking-service

    IS->>N: alTerminar(partida)<br/>resultadoNotificado = false
    IS->>IS: save + commit
    Note over IS,N: si la transacción se revierte, no se envía nada
    N->>JS: POST /api/v1/players/match-result<br/>{partidaId, jugadorUnoId, jugadorDosId, ganadorId, empate}<br/>(JWT del jugador que hizo la última acción)
    alt partidaId ya registrado
        JS-->>N: 204 (se ignora el reenvío)
    else primera vez
        JS->>DBJ: +1 victorias/derrotas o empates<br/>+ fila en gw_resultado_partida
        JS-->>N: 204
    end
    N->>IS: marcarResultadoNotificado(id) → true
    opt jugador-service falla
        N->>N: log.warn, queda resultadoNotificado = false
        Note over N: se reintenta en el próximo GET de esa partida<br/>o en el próximo createPartida de cualquiera de los dos
    end
    RS->>DBJ: SELECT … ORDER BY (al consultar el ranking)
```

*Qué responde:* dónde está el límite de consistencia entre la partida y las estadísticas. Puntos clave para arquitectura:

> **Actualización 2026-11-30 (DT-11):** los puntos 1 a 3 están resueltos. El resultado se envía **después del commit**, con `partidaId`, y jugador-service lo registra una sola vez (`gw_resultado_partida`). Si falla, la partida queda con `resultadoNotificado = false` y se reintenta cuando un participante la consulta o cuando cualquiera de los dos crea otra partida.

1. ~~**Best-effort, sin reintento ni registro de pendientes.**~~ Resuelto.
2. ~~**La llamada ocurre antes del commit.**~~ Resuelto.
3. ~~**No es idempotente.**~~ Resuelto.
4. **Ranking acoplado por base de datos** ([DT-01](../deuda-tecnica.md#dt-01)): consistencia inmediata con `gw_jugador`, pero cualquier cambio de esquema en `jugador-service` rompe `ranking-service`.

---

## 7. Entradas y salidas

Todas las rutas públicas son `bff-service` → `/api/v1/partidas/{id}/...`, mapeadas 1:1 a `ingame-service` → `/ingame/v1/partidas/{id}/...`. El actor siempre sale del JWT.

| Operación | Body | Ejemplo |
|---|---|---|
| `POST /mulligan` | `{ "cartaPartidaIds": [Long] }` (0 a 2) | `{ "cartaPartidaIds": [812, 815] }` |
| `POST /jugar-carta` | `cartaPartidaId` (obligatorio), `fila?`, `reviveCartaId?`, `reviveFila?`, `targetCartaId?` | `{ "cartaPartidaId": 820, "fila": "DISTANCIA" }` |
| `POST /pasar` | — | — |
| `POST /usar-lider` | opcional: `targetCartaPartidaId?`, `descartarIds?` | `{ "descartarIds": [830, 831] }` |
| `GET /{id}` | — | — |

**Salida (todas las operaciones):** `GenericResponseDTO<PartidaDTO>` construido **desde la perspectiva del actor**. Campos relevantes para el cliente:

| Campo | Significado |
|---|---|
| `estado`, `rondaActual`, `esMiTurno` | Lo que el cliente necesita para saber si puede actuar. |
| `yo.mano` | Mi mano completa. |
| `oponente.mano` | Siempre `null`. Solo `oponente.manoCount`. Excepción: `oponente.cartasReveladas` si usé un líder de revelar. |
| `yo/oponente.tablero` | Filas, fuerza calculada por fila y slots laterales. |
| `yo/oponente.vidas`, `paso`, `liderUsado` | Estado de cada jugador. |
| `rondas[]` | Historial: `miPuntaje`, `puntajeOponente`, `ganadorId`, `empate`. |
| `ganadorId`, `empate`, `finishedAt` | Solo con valor en `TERMINADA`. |

La ocultación de la mano rival se hace en el servidor (no se confía en el cliente): `buildJugadorDTO(..., esMio=false)` devuelve `mano = null`.

---

## 8. Escenarios de error

| # | Causa | HTTP | ¿Reint.? | Quién actúa | Recuperación |
|---|---|:---:|:---:|---|---|
| E1 | Partida inexistente **o** el actor no participa en ella (se responde igual para no revelar partidas ajenas). | 404 | No | Cliente | Verificar `partidaId`. |
| E2 | Acción de turno fuera de `EN_CURSO` (en mulligan o terminada). | 409 | No | Cliente | Consultar `GET /{id}`. |
| E3 | No es el turno del actor. | 409 | Sí, cuando `esMiTurno = true` | Cliente | Polling de `GET /{id}`. |
| E4 | El actor ya pasó esta ronda. | 409 | No (hasta la ronda siguiente) | Cliente | Esperar resolución. |
| E5 | Mulligan repetido, fuera de fase o > 2 cartas. | 409 / 422 | No | Cliente | — |
| E6 | Carta no está en la mano / no es del actor / tipo no jugable / fila inválida / slot lateral ocupado. | 422 | Sí, corrigiendo el request | Cliente | Ajustar `cartaPartidaId` o `fila`. |
| E7 | Líder ya usado (incluye bloqueo por `LIDER_CANCEL_LEADER`). | 409 | No | Cliente | — |
| E8 | Transición de zona inválida detectada por `CartaPartidaStateMachine` (`IllegalStateException`). Indica un bug de lógica, no un error de cliente. | **500** ("Internal server error") | No | Desarrollo | Rollback automático de la transacción; revisar log `Transición de carta inválida`. |
| E9 | `jugador-service` caído o responde error al terminar la partida. | — (el cliente recibe 200) | No hay reintento | Soporte | Manual: ver §10. Partida `TERMINADA` sin estadísticas. |
| E10 | Al crear: jugador con partida activa, mazos inválidos (CP-1 a CP-5). | 404 / 409 / 422 | Depende | Cliente | Llega al usuario como error de "aceptar solicitud"; la solicitud no cambia de estado. |
| E11 | `cartaPartidaIds: null` explícito en el mulligan (el DTO no tiene `@NotNull`). | 500 probable (NPE) | Sí, enviando `[]` | Cliente | *No verificado en ejecución.* |

Nota sobre E8: `GlobalExceptionHandler` de `ingame-service` no mapea `IllegalStateException`, por eso cae en el handler genérico.

---

## 9. Valores por defecto y límites

| Parámetro | Valor | Fuente |
|---|---|---|
| Cartas iniciales | 10 | `PartidaService.CARTAS_INICIALES` |
| Cambios en mulligan | ≤ 2 | `MAX_MULLIGAN` |
| Vidas iniciales | 2 | `VIDAS_INICIALES` |
| Robo tras ronda 1 / 2 | 2 / 1 | `ROBAR_TRAS_RONDA_1`, `ROBAR_TRAS_RONDA_2` |
| Rondas máximas | 3 | `resolverRonda()` |
| Partidas activas por jugador | 1 | CP-5, `PartidaRepository.findActiveByJugadorId` |
| Turno inicial | Aleatorio 50 % | CP-7 |
| Mínimo de unidades en mazo activo | 22 | `MazoService.setActiveMazo` (precondición de CP-3) |
| Límite de tiempo por turno / partida | **No existe** | — |
| Timeout y reintentos de la llamada a `jugador-service` | Los por defecto de `RestClient` en `gwent-communication`; **sin reintento** | `ingame-service/application.yml` (no define timeouts) |
| URL de resultado | `http://localhost:8082/api/v1/players/match-result` | `gwent.services.jugador.*` |

---

## 10. Operación y monitoreo

Todos los logs de partida llevan el prefijo `[P-{id}]`, lo que permite reconstruir una partida completa con un solo filtro.

| Log (nivel) | Cuándo | Para qué sirve |
|---|---|---|
| `[P-x] Partida creada: J1=… vs J2=…` (INFO) | Creación | Correlacionar con la solicitud aceptada. |
| `[P-x] Mulligan completado → EN_CURSO` (INFO) | Inicio real | — |
| `[P-x] === Ronda n === J1=… pts vs J2=… pts …` (INFO) | Cada resolución | Incluye líderes y flags: base para disputar un resultado. |
| `[P-x] Partida TERMINADA — …` (INFO) | Fin | — |
| `Failed to update player stats for match x: …` (WARN) | Falla E9 | **Es la señal de estadísticas pendientes**: conviene alertar sobre este texto. Desde DT-11 el resultado no se pierde: queda pendiente (`resultado_notificado = false`) y se reintenta. Un WARN que se repite para la misma partida indica que jugador-service sigue rechazándolo. (Hasta el 2026-11-30 se escribía en cada partida por un 204 mal interpretado, DT-18.) |
| `Transición de carta inválida: …` (ERROR vía handler genérico) | E8 | Bug de lógica. |

**Recuperación de E9** (estadísticas no registradas): desde DT-11 es automática; para ver qué queda pendiente:
```sql
SELECT id, jugador_uno_id, jugador_dos_id, finished_at FROM gw_partida
 WHERE estado = 'TERMINADA' AND resultado_notificado = 0;
```
Para forzar el reenvío alcanza con que un participante consulte la partida (`GET /api/v1/partidas/{id}`); jugador-service ignora los duplicados.

**Partida trabada** (un jugador abandona): no hay mecanismo en la API. Ambos jugadores quedan bloqueados para crear partidas nuevas (CP-5) hasta que se intervenga la base de datos, por ejemplo marcando la partida `TERMINADA`.

---

## 11. Decisiones de diseño observadas

| # | Decisión | Por qué (inferido del código) | Alternativa no adoptada / coste |
|---|---|---|---|
| D1 | El estado de la partida es **autoritativo en el servidor**; el cliente solo envía intenciones. | Evita trampas y mantiene la regla de no confiar en el cliente (mismo criterio que el `playerId` desde JWT). | — |
| D2 | **Request síncrona por acción + polling** del rival. | Simplicidad: reutiliza el stack REST de todos los servicios. | WebSocket/SSE: mejor experiencia, pero requiere estado de conexión en el BFF. |
| D3 | La resolución de ronda ocurre **dentro de la request** que provoca el segundo "pasar". | No hace falta un proceso aparte ni coordinación. | — |
| D4 | Transiciones de zona centralizadas en `CartaPartidaStateMachine`. | Un solo punto valida movimientos de cartas; ver `MachineStates.md`. | — |
| D5 | Resultado a `jugador-service` vía **llamada HTTP best-effort** en lugar de evento. | Coherente con el resto de la comunicación interna (sin broker en la arquitectura). | Outbox + reintento, o evento en cola: garantiza entrega; requiere infraestructura. |
| D6 | Ranking lee `gw_jugador` directamente. | Evita una API y un caché. | Ver DT-01. |
| D7 | Creación de partida retirada del BFF; solo vía `solicitud-service`. | Que toda partida tenga un desafío aceptado detrás. | El endpoint interno `POST /ingame/v1/partidas` sigue aceptando a cualquier JWT (ver R5). |

---

## 12. Riesgos, supuestos y puntos pendientes

| # | Riesgo / hallazgo | Impacto | Fuente | Propuesta |
|---|---|---|---|---|
| R1 | ~~Si la partida termina por `usar-lider`, no se notifica a `jugador-service`.~~ **Corregido 2026-11-30**: `usarLider()` ahora llama a `notificarResultado()` igual que `jugarCarta()` y `pasar()`. Mejora pendiente: centralizar la notificación en un único punto para que una acción nueva no repita el olvido. | Era alto; resuelto. | `PartidaService.usarLider()` | [DT-10](../deuda-tecnica.md#dt-10) |
| R2 | ~~Resultado no garantizado: best-effort, antes del commit, sin idempotencia.~~ **Resuelto 2026-11-30** ([DT-11](../deuda-tecnica.md#dt-11)). Pendiente: reintento programado, que requiere autenticación entre servicios (DT-13). | — | — | — |
| R3 | ~~Sin abandono ni rendición.~~ **Abandono resuelto 2026-11-30** ([DT-12](../deuda-tecnica.md#dt-12)). Sigue sin haber expiración por inactividad: un jugador que no vuelve deja la partida abierta hasta que el rival abandone. | Bajo | — | Timeout con job, una vez resuelto DT-13. |
| R4 | ~~`POST /api/v1/players/match-result` acepta cualquier resultado de cualquier JWT válido.~~ **Mitigado 2026-11-30:** sigue aceptando cualquier JWT, pero jugador-service verifica el resultado contra `GET /ingame/v1/partidas/{id}/resultado` y solo registra resultados verdaderos de partidas que jugó quien llama ([DT-13](../deuda-tecnica.md#dt-13)). | Bajo | jugador-service `JugadorService.reportMatchResult()` | Identidad de servicio (client credentials) como arreglo de fondo. |
| R5 | `POST /ingame/v1/partidas` también acepta cualquier JWT: permite crear partidas sin desafío llamando directo a `ingame-service`. | Medio (mismo supuesto de red que R4) | `ingame-service` `SecurityConfig` | Mismo tratamiento que R4. Relacionado con [DT-03](../deuda-tecnica.md#dt-03). |
| R6 | Sin control de concurrencia optimista (`Partida` no tiene `@Version`). Dos requests simultáneas del mismo jugador (doble clic) podrían pasar ambas la validación de turno antes del commit. | Bajo-medio. *Supuesto: no reproducido.* | `entity/Partida.java` | Agregar `@Version` y traducir `OptimisticLockException` a 409. |
| R7 | `IllegalStateException` de la máquina de estados se devuelve como 500 genérico, sin mensaje útil. | Bajo | `GlobalExceptionHandler` | Mapear a 409/500 con mensaje propio. |
| R8 | **Sin impacto desde el catálogo propio (2026-11-30): ninguna carta usa `ESCUDO_IMPENETRABLE`.** Antes: "Toque de Axii" (`ESPECIAL`, `ESCUDO_IMPENETRABLE`) estaba en el catálogo pero no se podía jugar: si está en el mazo, ocupa lugar en la mano sin uso. (DT-04 y `CLAUDE.md` actualizados el 2026-11-30; antes decían que ninguna `CLIMA`/`ESPECIAL` era jugable.) | Bajo | `jugarCarta()`, `seed-data.sql` | [DT-04](../deuda-tecnica.md#dt-04) |

**Supuestos de este documento:**
- Solo el BFF (puerto 8080) está expuesto a clientes; los riesgos R4 y R5 dependen de ello.
- El análisis de FP-4 y R1 se hizo leyendo el código, sin ejecutar pruebas.

**Pendientes:** el ciclo no tiene tests (en `ingame-service/src/test` solo está el `contextLoads` generado por Spring Initializr); definir la política de partidas abandonadas.
