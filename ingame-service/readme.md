# ingame-service

Microservicio responsable del catálogo de cartas, la colección de cada jugador, los mazos y toda la lógica de las partidas (turnos, rondas, habilidades y líderes).

**Puerto:** 8083 · **Path base:** `/ingame/v1` · Todos los endpoints exigen JWT; el jugador sale del token (`ActorResolver`), nunca del body.

Documentación relacionada: [AbilityRules.md](../AbilityRules.md) (reglas de habilidades), [MachineStates.md](../MachineStates.md) (estados de una carta), [docs/procesos/ingame-ciclo-partida.md](../docs/procesos/ingame-ciclo-partida.md) y [docs/procesos/ingame-mazos-y-cartas.md](../docs/procesos/ingame-mazos-y-cartas.md).

---

## Endpoints

Las respuestas correctas van envueltas en `GenericResponseDTO` (`data`); los errores, en `ErrorDTO`.

### Catálogo de cartas

| Método | Path | Descripción |
|---|---|---|
| `GET` | `/ingame/v1/cards` | Listar cartas. Filtros opcionales y combinables: `faccion`, `fila`, `tipo`, `esHeroe`, `habilidad`, `esEspecial` |
| `GET` | `/ingame/v1/cards/{id}` | Obtener una carta |

### Colección del jugador

| Método | Path | Descripción |
|---|---|---|
| `GET` | `/ingame/v1/players/me/cards` | Cartas del jugador, con `cantidad` (copias) |
| `POST` | `/ingame/v1/players/me/cards` | Desbloquear: `{ "cardIds": [...] }` suma **una copia** de cada carta, sin pasar de `maxCopias` (lo que excede se ignora). Un id repetido en el mismo pedido da 404. Es gratis y libre (DT-17). |

### Mazos

| Método | Path | Descripción |
|---|---|---|
| `POST` | `/ingame/v1/players/me/mazos` | Crear mazo (201, queda `INACTIVO`) |
| `GET` | `/ingame/v1/players/me/mazos` | Listar mis mazos (sin los archivados) |
| `GET` | `/ingame/v1/players/me/mazos/{id}` | Obtener un mazo |
| `PUT` | `/ingame/v1/players/me/mazos/{id}` | Editar: lo que llega en `null` queda igual; `liderId: -1` quita el líder; `cardEntries` reemplaza todas las cartas |
| `PATCH` | `/ingame/v1/players/me/mazos/{id}/activate` | Activar (el activo anterior de esa facción pasa a `INACTIVO`) |
| `DELETE` | `/ingame/v1/players/me/mazos/{id}` | Borrar (204). Si se usó en alguna partida, se archiva |

### Partidas

| Método | Path | Descripción |
|---|---|---|
| `POST` | `/ingame/v1/partidas` | Crear partida (201). **Solo la llama solicitud-service** al aceptar un desafío; el BFF no la expone. Recibe el mazo de los dos jugadores (DT-03). |
| `GET` | `/ingame/v1/partidas/activa` | La partida en curso del jugador (404 si no tiene) |
| `GET` | `/ingame/v1/partidas/{id}` | Estado de la partida desde el punto de vista del jugador (la mano del rival no se ve). Reintenta la notificación del resultado si quedó pendiente. |
| `POST` | `/ingame/v1/partidas/{id}/mulligan` | Cambiar 0 a 2 cartas de la mano `{ "cartaPartidaIds": [...] }` |
| `POST` | `/ingame/v1/partidas/{id}/jugar-carta` | Jugar una carta `{ cartaPartidaId, fila?, targetCartaId?, reviveCartaId?, reviveFila? }` |
| `POST` | `/ingame/v1/partidas/{id}/usar-lider` | Habilidad del líder, una vez por partida `{ targetCartaPartidaId?, descartarIds? }` |
| `POST` | `/ingame/v1/partidas/{id}/pasar` | Pasar la ronda |
| `POST` | `/ingame/v1/partidas/{id}/abandonar` | Abandonar: la partida termina y gana el rival (DT-12) |
| `GET` | `/ingame/v1/partidas/{id}/resultado` | **Interno:** resultado verificable de una partida (ganador, empate, abandono). Lo usa jugador-service para comprobar cada resultado antes de sumarlo (DT-13). No reintenta la notificación, para no armar un bucle entre servicios. |

---

## Entidades

### `gw_carta_catalogo`
Catálogo global, cargado por `seed-data.sql` (catálogo propio: **73 cartas + 18 líderes**; cada facción tiene 23-24 unidades).

| Campo | Tipo |
|---|---|
| `id` | Long (PK) |
| `nombre` | String |
| `faccion` | Enum: REINO_DEL_NORTE, NILFGAARD, MONSTRUOS, SCOIA_TAEL, SKELLIGE, NEUTRAL |
| `tipo` | Enum: UNIDAD, CLIMA, ESPECIAL, LIDER |
| `fila` | Enum nullable: CUERPO_A_CUERPO, DISTANCIA, ASEDIO, AGIL |
| `fuerza` | Integer nullable |
| `fuerzaTransformada` | Integer nullable: fuerza del berserker transformado |
| `habilidad` | Enum `HabilidadCarta`: NINGUNA, ESPIA, MEDICO, MUSTER, DECOY, CLIMA_LIMPIO, SCORCH, SCORCH_FILA, BERSERKER, MARDROEME, ENLACE_APRETADO, VINCULO_ESTRECHO, REFUERZO_MORAL, CUERNO_DEL_COMANDANTE, TORMENTA_SKELLIGE, ESCUDO_IMPENETRABLE y 18 valores `LIDER_*` |
| `esHeroe` | boolean: inmune a clima, cuerno, moral y quema |
| `maxCopias` | int |
| `imagenUrl` | String nullable |
| `createdAt`, `modifiedAt`, `deletedAt` | LocalDateTime |

### `gw_carta_jugador`
Colección de cada jugador: `jugadorId`, `cartaCatalogo`, `cantidad` (copias, hasta `maxCopias`), `unlockedAt`. UniqueConstraint(jugador_id, carta_catalogo_id).

### `gw_mazo`
Mazo de un jugador: `jugadorId`, `faccion`, `nombre`, `estado` (ACTIVO / INACTIVO), `lider` (ManyToOne CartaCatalogo, nullable), `createdAt`, `modifiedAt`, `deletedAt` (archivado, DT-16).

### `gw_mazo_carta`
Relación mazo ↔ carta con `cantidad`. UniqueConstraint(mazo_id, carta_catalogo_id).

### `gw_partida`

| Campo | Descripción |
|---|---|
| `id` | Long (PK) |
| `jugadorUnoId` / `jugadorDosId` | UUID de cada jugador (el que aceptó el desafío es el jugador uno) |
| `mazoJugadorUno` / `mazoJugadorDos` | ManyToOne Mazo |
| `liderJugadorUno` / `liderJugadorDos` | Líder de cada mazo **al crear la partida** (DT-15): editar el mazo después no cambia el líder de una partida en curso |
| `estado` | MULLIGAN, EN_CURSO, TERMINADA |
| `rondaActual` | int: 0 durante el mulligan, después 1 a 3 |
| `turnoJugadorId` | UUID del jugador con turno |
| `vidasJugadorUno` / `vidasJugadorDos` | int (0-2) |
| `jugadorUnoPaso` / `jugadorDosPaso` | boolean: si ya pasó en la ronda |
| `jugadorUnoMulligan` / `jugadorDosMulligan` | boolean: si ya hizo el mulligan |
| `liderUsadoJugadorUno` / `liderUsadoJugadorDos` | boolean: si ya usó el líder (o lo anuló LIDER_CANCEL_LEADER) |
| `cartasReveladasJ1` / `cartasReveladasJ2` | VARCHAR(200): ids de cartas reveladas por LIDER_REVEAL_HAND |
| `ganadorId` | UUID nullable |
| `empate` | boolean |
| `abandonadaPor` | UUID nullable: quién abandonó, si terminó por abandono |
| `resultadoNotificado` | Boolean: `false` = resultado pendiente de registrar en jugador-service, `true` = registrado, `null` = partida anterior al mecanismo (DT-11) |
| `createdAt` / `finishedAt` | LocalDateTime |

### `gw_carta_partida`
Cada carta dentro de una partida.

| Campo | Descripción |
|---|---|
| `id` | Long (PK): es el `cartaPartidaId` que se usa para jugarla |
| `partida` | ManyToOne Partida |
| `jugadorId` | UUID del propietario actual (cambia con ESPIA y LIDER_STEAL_GRAVEYARD) |
| `cartaCatalogo` | ManyToOne CartaCatalogo |
| `zona` | MAZO, MANO, CAMPO, CEMENTERIO (transiciones en `CartaPartidaStateMachine`) |
| `filaEnCampo` | FilaCarta nullable: fila donde está en el campo |
| `transformado` | boolean: berserker transformado por MARDROEME |
| `esSlotLateral` | boolean: cuerno o MARDROEME ocupando el espacio lateral de una fila |

### `gw_ronda`
Resultado de cada ronda: `numeroRonda`, `puntajeJugadorUno` / `puntajeJugadorDos`, `ganadorId`, `empate`.

---

## Reglas de negocio

### Colección

- **Colección inicial (DT-17):** antes de consultar la colección, desbloquear o crear/editar un mazo, el jugador recibe lo que le falte de: todas las neutrales no líder y todas las **unidades no héroe** de cada facción (con `maxCopias`), y un líder por facción (el de id más bajo). Alcanza para armar un mazo de cualquier facción. Completa sin quitar nada, así que también pone al día a jugadores con una colección anterior.
- Quedan para desbloquear: los héroes, los demás líderes y las especiales y climas de facción.

### Mazos

- Máximo 3 mazos por facción (los archivados no cuentan) → 409.
- Solo cartas de la facción del mazo y neutrales → 422.
- Cada entrada necesita `cartaCatalogoId`, sin repetir, con `cantidad >= 1` y **sin pasar las copias que el jugador tiene** (DT-14) → 422.
- Las cartas `LIDER` no van en `cardEntries`: se asignan con `liderId`, de la misma facción → 422.
- Para activar: al menos `gwent.mazos.min-unidades` cartas de tipo UNIDAD (**22**, configurable en `MazoReglasConfig`) → 422. Al activar y al crear una partida se revalida contra la colección actual.
- Editar un mazo activo que queda por debajo del mínimo lo pasa a INACTIVO (no se rechaza: no hay endpoint para desactivar).
- Borrar un mazo usado en alguna partida lo **archiva** (`deletedAt`): deja de listarse y de contar para el límite, pero la partida conserva su referencia (DT-16).

### Partidas

- Una sola partida en curso por jugador: crear otra con cualquiera de los dos jugadores ocupado → 409. No se puede jugar contra uno mismo → 422. Los dos mazos tienen que estar activos y ser jugables → 422.
- Mano inicial de 10 cartas; en el mulligan se cambian hasta 2. El primer turno se sortea.
- Solo juega el jugador con turno (409). Un jugador que pasó no juega más en esa ronda (409). Si la mano queda vacía, pasa solo. Si el rival ya pasó, el jugador conserva el turno al jugar.
- Cuando pasan los dos se resuelve la ronda: el que pierde pierde una vida, en un empate pierden los dos. Después de la ronda 1 cada uno roba 2 cartas; después de la 2, roba 1. Empieza la ronda siguiente quien ganó la anterior.
- La partida termina cuando alguien queda sin vidas (los dos a la vez: empate) o después de 3 rondas (gana quien tiene más vidas).
- El líder se usa una vez por partida y consume el turno → 409 si ya se usó. Se aplican solos: LIDER_CANCEL_LEADER al crear la partida y LIDER_DRAW_EXTRA al terminar el mulligan.
- Abandonar se puede en MULLIGAN o EN_CURSO, sin importar el turno: gana el rival y se guarda `abandonadaPor` → 409 si ya terminó.
- Las cartas `ESPECIAL` con `ESCUDO_IMPENETRABLE` se rechazan con 422 (no implementada, DT-04); el catálogo actual no tiene ninguna.

---

## Habilidades implementadas

| Tipo | Habilidades |
|---|---|
| **Al jugarse** | ESPIA, MEDICO, MUSTER, DECOY, CLIMA_LIMPIO, SCORCH, SCORCH_FILA, BERSERKER, MARDROEME |
| **Al calcular la fuerza** | ENLACE_APRETADO, VINCULO_ESTRECHO, REFUERZO_MORAL, CUERNO_DEL_COMANDANTE |
| **Clima** | Una fila por carta; TORMENTA_SKELLIGE afecta distancia y asedio. Bajo clima, cada unidad no héroe vale 1 y ningún otro efecto la mejora |
| **Espacio lateral** | Cuerno (ESPECIAL) y MARDROEME ocupan el espacio lateral de una fila: uno por fila y por jugador |
| **Líderes** | 18 habilidades `LIDER_*` (`LiderService`); ver [AbilityRules.md](../AbilityRules.md#habilidades-de-líder) |

---

## Comunicación con otros servicios

| Dirección | Cliente | Llamada | Para qué |
|---|---|---|---|
| ingame → jugador-service | `JugadorServiceClient` | `POST /api/v1/players/match-result` | Registrar el resultado de una partida terminada (con su `partidaId`) en las estadísticas |
| jugador-service → ingame | — | `GET /ingame/v1/partidas/{id}/resultado` | Verificar ese resultado antes de sumarlo (DT-13) |
| solicitud-service → ingame | — | `POST /ingame/v1/partidas` | Crear la partida al aceptar un desafío |

**Cómo se notifica el resultado (`ResultadoPartidaNotifier`, DT-11):**
- Se envía **después del commit** de la transacción que deja la partida TERMINADA, así nunca se registra un resultado que no se guardó.
- Es **idempotente**: jugador-service registra cada `partidaId` una sola vez y un reenvío se ignora.
- Si falla, la partida queda con `resultadoNotificado = false` y se **reintenta** cuando un participante consulta esa partida o crea una nueva. La marca de notificado se guarda en una transacción propia (`REQUIRES_NEW`), porque se escribe en `afterCommit`.
- El JWT del jugador viaja solo (`AuthForwardingInterceptor` de gwent-commons), igual que el `X-Correlation-Id`.

Configuración (`application.yml`):

```yaml
gwent:
  mazos:
    min-unidades: 22
  services:
    jugador:
      name: jugador-service
      base-url: http://localhost:8082
      match-result-url: /api/v1/players/match-result
```

---

## Logs

SLF4J + Logback. Cada línea lleva `[correlationId] [gameId#tag]` (filtros de gwent-commons), así se sigue un pedido por todos los servicios con `scripts\logs.ps1 -Buscar <correlationId>`. Spring Security queda en INFO.

| Clase | Nivel | Contenido |
|---|---|---|
| `PartidaService` | INFO | Partida creada, mulligan, carta jugada, pase, resultado de cada ronda (puntos y vidas), partida terminada, abandono |
| `ResultadoPartidaNotifier` | INFO / WARN | Resultado registrado en jugador-service / falló y queda pendiente para reintentar |
| `HabilidadService` | INFO | Cada habilidad que se dispara y su efecto |
| `HabilidadService` | TRACE | Desglose del cálculo de fuerza por fila y por carta, con cada modificador |
| `LiderService` | INFO | Líder usado y su efecto (cartas afectadas) |
| `CartaPartidaStateMachine` | DEBUG | Cada transición: `[carta-{id}] '{nombre}': {ORIGEN} → {DESTINO}` |

Para depurar una regla de fuerza, activar el desglose en `application.yml`:

```yaml
logging:
  level:
    com.arimar.gwent.ingameservice.service.HabilidadService: TRACE
```

```
TRACE   [CUERPO_A_CUERPO] 3 unidad(es) | clima=false horn=true liderDoble=true medioClima=false dobleEspias=false
TRACE     'Infante de la muralla': 4 → 12 ENLACE×3
TRACE     'Infante de la muralla': 4 → 12 ENLACE×3
TRACE     'Infante de la muralla': 4 → 12 ENLACE×3
TRACE   [CUERPO_A_CUERPO] héroes=0 no-héroes=36 factor=4 (Horn×2) (Líder×2) → total=144
```

---

## Datos iniciales

`src/main/resources/seed-data.sql` crea la base `gwent`, **borra y recrea todas las tablas** y carga el catálogo. No hay que correrlo a mano:

- `scripts\start.ps1` lo carga solo si la base está vacía.
- `scripts\start.ps1 -ReiniciarBase` lo vuelve a cargar borrando todo (usuarios, mazos y partidas), con confirmación.

Los líderes de clima (`LIDER_PICK_FOG/RAIN/FROST`) buscan en el mazo las cartas **por nombre** ("Niebla espesa", "Lluvia acida", "Tormenta de escarcha"): no renombrarlas sin cambiar `LiderService`.

## Tests

```bash
mvn test        # ~417 tests: JUnit 5 + Mockito, @WebMvcTest y @DataJpaTest con H2 en modo MySQL
```

Plan y cobertura: [docs/testing/plan-tests-partidas.md](../docs/testing/plan-tests-partidas.md).
