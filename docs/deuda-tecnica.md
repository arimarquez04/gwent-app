# Deuda Técnica y Limitaciones Conocidas

| | |
|---|---|
| **Versión** | 1.1 |
| **Fecha** | 2026-12-01 (1.0: 2026-11-02) |
| **Responsable** | Arielito |

Este archivo centraliza toda la deuda técnica y las limitaciones conocidas del sistema. Cada ítem tiene una referencia al proceso o módulo donde fue detectado.

---

## Índice de ítems

| ID | Descripción breve | Severidad | Servicio(s) | Detectado en |
|---|---|:---:|---|---|
| [DT-01](#dt-01) | `ranking-service` lee `gw_jugador` directo sin pasar por la API | Media | `ranking-service`, `jugador-service` | `00-vision-general` |
| [DT-02](#dt-02) | Sin migraciones automáticas (Flyway / Liquibase) | Media | Todos | `00-vision-general` |
| [DT-03](#dt-03) | `CreatePartidaRequest` requiere ambos mazoIds explícitos (temporal) | Baja | `ingame-service`, `solicitud-service` | `00-vision-general` |
| [DT-04](#dt-04) | Habilidad `ESCUDO_IMPENETRABLE` sin implementar (ninguna carta del catálogo actual la usa) | Baja | `ingame-service` | `00-vision-general` |
| [DT-05](#dt-05) | ~~Estado de implementación de las 18 habilidades de líder sin confirmar~~ (confirmado: las 18 están implementadas) | — | `ingame-service` | `00-vision-general` |
| [DT-06](#dt-06) | ~~Login devuelve HTTP 202 pero el body tiene `status: 201`~~ (resuelto) | Baja | `bff-service` | `auth-registro-login` |
| [DT-07](#dt-07) | ~~Métodos `register()` y `login()` sin invoker en `AuthServiceClient` (código muerto)~~ (resuelto) | Baja | `bff-service` | `auth-registro-login` |
| [DT-08](#dt-08) | ~~`AuthService` en `bff-service` es una clase vacía sin rol~~ (resuelto) | Baja | `bff-service` | `auth-registro-login` |
| [DT-09](#dt-09) | Registro sin rollback: si `jugador-service` falla, el usuario queda sin perfil | **Media** | `bff-service`, `jugador-service` | `auth-registro-login` |
| [DT-10](#dt-10) | ~~Partida que termina por `usar-lider` no notifica el resultado~~ (resuelto) | Alta | `ingame-service` | `ingame-ciclo-partida` |
| [DT-11](#dt-11) | ~~Notificación de resultado best-effort, previa al commit y no idempotente~~ (resuelto; el reintento programado espera a DT-13) | Media | `ingame-service`, `jugador-service` | `ingame-ciclo-partida` |
| [DT-12](#dt-12) | ~~Sin abandono, rendición ni timeout de partida~~ (abandono resuelto; timeout pendiente) | Media | `ingame-service` | `ingame-ciclo-partida` |
| [DT-13](#dt-13) | `match-result` y creación de partida aceptan cualquier JWT de jugador (match-result mitigado: solo acepta resultados verdaderos; servicios solo en `127.0.0.1`) | **Media** (según exposición de red) | `jugador-service`, `ingame-service` | `ingame-ciclo-partida` |
| [DT-14](#dt-14) | ~~Copias por carta en el mazo sin validar; el catálogo no alcanza para 22 unidades~~ (resuelto; mínimo en 22 con el catálogo propio) | Alta | `ingame-service` | `ingame-mazos-y-cartas` |
| [DT-15](#dt-15) | ~~Editar el líder de un mazo cambia el líder de la partida en curso~~ (resuelto) | Alta | `ingame-service` | `ingame-mazos-y-cartas` |
| [DT-16](#dt-16) | ~~Un mazo usado en una partida no se puede borrar (409 genérico)~~ (resuelto) | Media | `ingame-service` | `ingame-mazos-y-cartas` |
| [DT-17](#dt-17) | Desbloqueo de cartas gratuito y autoservicio (colección inicial resuelta; el endpoint libre se mantiene por decisión) | Media | `ingame-service`, `bff-service` | `ingame-mazos-y-cartas` |
| [DT-18](#dt-18) | ~~`match-result` exitoso (204) se trata como error: WARN falso en cada partida~~ (resuelto) | Media | `ingame-service`, `gwent-commons` | `plan-tests-partidas` |
| [DT-19](#dt-19) | ~~Bugs menores de habilidades confirmados por tests (Señuelo, Scorch, Médico, máquina de estados)~~ (resuelto) | Baja | `ingame-service` | `plan-tests-partidas` |
| [DT-20](#dt-20) | ~~MUSTER con copias en el mazo falla con 500~~ (resuelto) | Alta | `ingame-service` | `plan-tests-partidas` |
| [DT-21](#dt-21) | ~~Cuerno y Mardroeme como slot lateral quedan sin fila~~ (resuelto) | Alta | `ingame-service` | `plan-tests-partidas` |
| [DT-22](#dt-22) | ~~La clave privada que firma los JWT estaba versionada en git~~ (rotada; queda en el historial) | **Crítica** | `auth-service` | revisión de seguridad |
| [DT-23](#dt-23) | Credenciales de desarrollo de MySQL públicas (`root` / `admin`) | Baja | Todos | revisión de seguridad |

---

## Detalle

### DT-01
**`ranking-service` lee `gw_jugador` directamente sin pasar por la API de `jugador-service`**

- **Severidad:** Media
- **Servicios:** `ranking-service`, `jugador-service`
- **Descripción:** `ranking-service` declara `JugadorRankingEntity` mapeada a la tabla `gw_jugador` con `@Immutable`. Esto crea acoplamiento a nivel de base de datos: cualquier cambio de esquema en `jugador-service` (renombrar columna, eliminar campo, cambiar tipo) puede romper `ranking-service` en silencio sin ningún error de compilación.
- **Fuente:** `ranking-service/.../entity/JugadorRankingEntity.java`
- **Alternativa:** exponer un endpoint en `jugador-service` (ej: `GET /api/v1/players/ranking`) y hacer que `ranking-service` lo consuma vía HTTP como los demás servicios.
- **Estado:** Conocido. Simplificación intencional por ahora.

---

### DT-02
**Sin migraciones automáticas de base de datos (Flyway / Liquibase)**

- **Severidad:** Media
- **Servicios:** Todos
- **Descripción:** El esquema se gestiona con `ddl-auto: update` (Hibernate aplica cambios incrementales al arrancar) y con `seed-data.sql` ejecutado manualmente. En un equipo, esto puede generar esquemas inconsistentes entre desarrolladores y hace imposible auditar la historia del esquema.
- **Fuente:** todos los `application.yml`, `ingame-service/src/main/resources/seed-data.sql`
- **Nota:** `ranking-service` usa `ddl-auto: validate` (no modifica el esquema), lo que es más seguro pero depende de que otro servicio lo haya creado primero.
- **Estado:** Fuera del alcance actual. Decisión intencional para entornos locales.

---

### DT-03
**`CreatePartidaRequest` requiere ambos mazoIds explícitos**

- **Severidad:** Baja
- **Servicios:** `ingame-service`, `solicitud-service`
- **Descripción:** El endpoint `POST /ingame/v1/partidas` recibe tanto el mazoId del jugador 1 como el del jugador 2 en el body. Esto es temporal: en el diseño final, `solicitud-service` debería conocer ambos mazos al aceptar el desafío y pasarlos cuando crea la partida, sin que `ingame-service` los reciba en el request del jugador.
- **Fuente:** CLAUDE.md → sección "Known Issues / Gotchas"
- **Estado:** En progreso. `solicitud-service` ya maneja `mazoCreadorId` y `mazoOponenteId`.

---

### DT-04
**Carta ESPECIAL "Toque de Axii" (`ESCUDO_IMPENETRABLE`) no se puede jugar**

- **Severidad:** Baja
- **Servicios:** `ingame-service`
- **Descripción:** La versión original de este ítem decía que ninguna carta `CLIMA` ni `ESPECIAL` se podía jugar. Eso ya no es así: `PartidaService.jugarCarta()` acepta todas las `CLIMA` y las `ESPECIAL` con habilidad `DECOY`, `CLIMA_LIMPIO`, `SCORCH`, `MARDROEME` y `CUERNO_DEL_COMANDANTE`. La única carta del catálogo inicial que sigue sin poder jugarse es **"Toque de Axii"** (`ESPECIAL`, habilidad `ESCUDO_IMPENETRABLE`): el valor existe en el enum, pero ningún servicio implementa su efecto y `jugarCarta()` la rechaza con 422 ("Only unit, climate, and applicable special cards can be played"). Si un mazo la incluye, se roba y ocupa lugar en la mano sin poder usarse.
- **Fuente:** `ingame-service/.../service/PartidaService.java`, método `jugarCarta()`; `ingame-service/src/main/resources/seed-data.sql` (fila "Toque de Axii"); `domain/enums/HabilidadCarta.java`.
- **Corrección sugerida:** Implementar `ESCUDO_IMPENETRABLE` en `HabilidadService` y habilitarla en `jugarCarta()`, o impedir que se agregue a mazos mientras no esté implementada.
- **Estado:** Actualizado 2026-11-30. Sin impacto hoy: el catálogo propio de `seed-data.sql` ya no incluye ninguna carta con `ESCUDO_IMPENETRABLE`. Sigue pendiente si se agrega una.

---

### DT-05
**Estado de implementación de las 18 habilidades de líder sin confirmar**

- **Severidad:** — (sin deuda)
- **Servicios:** `ingame-service`
- **Descripción:** `LiderService` declara despacho por enum para las 18 habilidades `LIDER_*`. No se ha verificado si todas están implementadas o si algunas son stubs. Ver `AbilityRules.md` en la raíz del proyecto para la lista completa.
- **Fuente:** `ingame-service/.../service/LiderService.java` — PENDIENTE revisar implementación real de cada método.
- **Estado:** **Confirmado y cerrado (2026-11-30).** Las 18 habilidades `LIDER_*` están implementadas: 11 activas en `LiderService.procesarLider()`, 5 pasivas (`LIDER_DOUBLE_CAC/RANGED/SIEGE/SPIES`, `LIDER_HALF_WEATHER`) aplicadas en `HabilidadService.calcularFuerzaTotal()` y 2 automáticas (`LIDER_CANCEL_LEADER` al crear la partida, `LIDER_DRAW_EXTRA` al terminar el mulligan) en `PartidaService`. Ninguna es un stub. Lo prueban `LiderServiceTest` (incluye un control de que el enum tiene exactamente 18) y los casos PS-C15/C16 y PS-M12 a M14 de `PartidaServiceTest`. Los bugs que aparecieron al probarlas (LS-53, LS-63) se arreglaron en DT-19.

---

### DT-06
**Login devuelve HTTP 202 pero el body tiene `status: 201`**

- **Severidad:** Baja
- **Servicios:** `bff-service`
- **Descripción:** El método `login()` en `bff-service/AuthControllerImpl` tiene `@ResponseStatus(HttpStatus.ACCEPTED)` (HTTP 202), pero construye el `GenericResponseDTO` con `status(HttpStatus.CREATED.value())` (201). El cliente recibe HTTP 202 en los headers pero lee 201 en el campo `status` del body JSON.
- **Fuente:** `bff-service/src/main/java/com/arimar/gwent/bff/controller/AuthControllerImpl.java`, método `login()`
- **Corrección sugerida:** Cambiar a `@ResponseStatus(HttpStatus.OK)` y `status(HttpStatus.OK.value())`, consistente con el comportamiento esperado de un login.
- **Estado:** **Resuelto (2026-11-30).** El login responde 200 en el header y en el body, como ya decía su `@ApiResponse` de Swagger. Test: `AuthControllerTest`.

---

### DT-07
**Métodos `register()` y `login()` sin invoker en `AuthServiceClient` (código muerto)**

- **Severidad:** Baja
- **Servicios:** `bff-service`
- **Descripción:** `AuthServiceClient` tiene dos versiones de cada operación: `register()` / `registerWithInvoker()` y `login()` / `loginWithInvoker()`. Las versiones sin invoker usan `RestClient` directamente, sin manejo de errores ni logging centralizado, y nunca son llamadas. Son código muerto.
- **Fuente:** `bff-service/src/main/java/com/arimar/gwent/bff/client/AuthServiceClient.java`
- **Corrección sugerida:** Eliminar `register()` y `login()` (los que no usan invoker).
- **Estado:** **Resuelto (2026-11-30).** Se quitaron `register()` y `login()` con `RestClient` propio (y el `RestClient.Builder` y `ObjectMapper` que solo usaban ellos); `registerWithInvoker()` y `loginWithInvoker()` pasaron a llamarse `register()` y `login()`. También se quitaron `IngameServiceClient.createPartida()` y el DTO `CreatePartidaRequest` del BFF, sin uso desde que la creación de partidas quedó en solicitud-service.

---

### DT-08
**`AuthService` en `bff-service` es una clase vacía sin rol**

- **Severidad:** Baja
- **Servicios:** `bff-service`
- **Descripción:** Existe `bff-service/.../service/AuthService.java` anotada con `@Service` pero sin ningún método ni lógica. Es una clase stub que no cumple ninguna función. El `AuthControllerImpl` la recibe por inyección pero no la usa.
- **Fuente:** `bff-service/src/main/java/com/arimar/gwent/bff/service/AuthService.java`
- **Corrección sugerida:** Eliminar la clase y remover la inyección en `AuthControllerImpl`.
- **Estado:** **Resuelto (2026-11-30).** Se borró `bff-service/.../service/AuthService.java` y su inyección en `AuthControllerImpl`.

---

### DT-09
**Registro sin rollback: si `jugador-service` falla, el usuario queda sin perfil**

- **Severidad:** Media
- **Servicios:** `bff-service`, `jugador-service`
- **Descripción:** El flujo de registro en `bff-service/AuthControllerImpl.register()` hace dos llamadas en secuencia: primero crea el usuario en `auth-service`, luego crea el perfil en `jugador-service`. Si la segunda llamada falla (timeout, servicio caído), el usuario queda con cuenta creada en `gw_user` pero sin fila en `gw_jugador`. Cualquier endpoint que dependa del perfil (`/api/players/me`, mazos, partidas) devolverá 404 para ese usuario.
- **Fuente:** `bff-service/src/main/java/com/arimar/gwent/bff/controller/AuthControllerImpl.java`, método `register()`
- **Recuperación manual:** Llamar a `POST /api/v1/players` con el JWT del usuario afectado, o eliminar la fila de `gw_user` y pedirle al usuario que se registre de nuevo.
- **Corrección sugerida a futuro:** Implementar patrón Saga (compensación): si `jugador-service` falla, intentar eliminar el usuario recién creado en `auth-service`. O bien, hacer que la creación del perfil sea idempotente y que el propio usuario la dispare al primer login.
- **Estado:** Conocido. Sin solución implementada.

---

### DT-10
**Partida que termina por `usar-lider` no notifica el resultado**

- **Severidad:** Alta
- **Servicios:** `ingame-service`
- **Descripción:** `PartidaService.usarLider()` puede disparar `resolverRonda()` (si el actor se queda sin mano y el rival ya pasó) y dejar la partida `TERMINADA`, pero no llama a `notificarResultado()` como sí hacen `jugarCarta()` y `pasar()`. Las estadísticas en `gw_jugador` y el ranking quedan sin esa partida, sin ningún log de advertencia.
- **Fuente:** `ingame-service/src/main/java/com/arimar/gwent/ingameservice/service/PartidaService.java`, método `usarLider()`
- **Corrección sugerida:** Agregar `if (partida.getEstado() == EstadoPartida.TERMINADA) notificarResultado(partida);` antes del `return`, o centralizar la notificación en un único punto.
- **Estado:** **Resuelto (2026-11-30).** Se agregó la llamada a `notificarResultado()` en `usarLider()`. Queda como mejora opcional centralizar la notificación.

---

### DT-11
**Notificación de resultado best-effort, previa al commit y no idempotente**

- **Severidad:** Media
- **Servicios:** `ingame-service`, `jugador-service`
- **Descripción:** `notificarResultado()` se ejecuta dentro de la transacción de `ingame-service` (antes del commit), captura cualquier excepción con un `log.warn` y no reintenta. El body de `match-result` no incluye `partidaId`, así que `jugador-service` no puede deduplicar reenvíos.
- **Fuente:** `PartidaService.notificarResultado()`, `JugadorService.reportMatchResult()`
- **Corrección sugerida:** Incluir `partidaId` y registrar partidas ya contabilizadas; notificar tras el commit (`@TransactionalEventListener(phase = AFTER_COMMIT)`) con reintento o patrón outbox.
- **Estado:** **Resuelto (2026-11-30).** `ResultadoPartidaNotifier` (ingame-service):
  - **Después del commit:** `alTerminar()` registra una `TransactionSynchronization`; si la transacción se revierte, no se envía nada.
  - **Idempotente:** el body lleva `partidaId` y jugador-service guarda las partidas contabilizadas en `gw_resultado_partida` (PK `partida_id`); un reenvío se ignora. Sin `partidaId` (clientes anteriores) suma sin deduplicar.
  - **Reintento:** `Partida.resultadoNotificado` (`null` = anterior al mecanismo, `false` = pendiente, `true` = registrado). Se reintenta cuando un participante consulta esa partida (`getPartida`) o cuando cualquiera de los dos crea una nueva (`createPartida`). No hay job programado: jugador-service exige el JWT del usuario y un job no lo tiene; queda para cuando haya autenticación entre servicios (DT-13).
  - Tests: `ResultadoPartidaNotifierTest`, `JugadorServiceMatchResultTest` (jugador-service), dos casos en `PartidaServiceTest`, `pendientesDeNotificar` en `RepositoriosJpaTest` y `MarcarResultadoDespuesDelCommitTest`.
  - **Corrección (2026-11-30):** `marcarResultadoNotificado` se llama desde `afterCommit`, con la transacción de la partida ya cerrada; con la propagación por defecto fallaba (`TransactionRequiredException`), el resultado quedaba pendiente y se reenviaba en el pedido siguiente (jugador-service lo ignoraba por idempotencia). Ahora usa `REQUIRES_NEW`. Se detectó al seguir un pedido por correlationId en los logs.
  - **Al desplegar:** sin backfill. Las partidas terminadas antes quedan con `resultado_notificado = NULL` y no se reenvían. El orden de despliegue de ingame y jugador-service no importa: cada uno tolera la versión anterior del otro.

---

### DT-12
**Sin abandono, rendición ni timeout de partida**

- **Severidad:** Media
- **Servicios:** `ingame-service`
- **Descripción:** Una partida solo termina jugándose. Si un jugador deja de responder, ambos quedan bloqueados para crear partidas nuevas porque se permite una sola partida activa por jugador.
- **Fuente:** `EstadoPartida`, `PartidaController`, `PartidaService.createPartida()` (validación de partida activa)
- **Corrección sugerida:** Endpoint de rendición y/o expiración por inactividad que deje la partida `TERMINADA` con ganador.
- **Estado:** **Parcial (2026-11-30).** Resuelto el abandono: `POST /api/v1/partidas/{id}/abandonar` (BFF) → `POST /ingame/v1/partidas/{id}/abandonar`. Cualquier participante, en `MULLIGAN` o `EN_CURSO`, sin importar el turno: la partida queda `TERMINADA`, gana el rival, se guarda `abandonadaPor` (columna `abandonada_por`, también en el DTO) y el resultado se notifica como cualquier otro (DT-11). 409 si ya terminó. **Pendiente:** expiración por inactividad; necesita un job, y el job no puede notificar el resultado sin autenticación entre servicios (DT-13).

---

### DT-13
**`match-result` y creación de partida aceptan cualquier JWT de jugador**

- **Severidad:** Alta si `jugador-service` / `ingame-service` son alcanzables sin pasar por el BFF; baja en caso contrario.
- **Servicios:** `jugador-service`, `ingame-service`
- **Descripción:** `POST /api/v1/players/match-result` (interno) y `POST /ingame/v1/partidas` solo exigen un JWT válido. Un jugador puede sumarse victorias o crear partidas sin desafío llamando directamente al servicio.
- **Fuente:** `SecurityConfig` de ambos servicios (`anyRequest().authenticated()`)
- **Corrección sugerida:** Autenticación de servicio a servicio (client credentials / scope interno) o aislar esos puertos en red privada.
- **Riesgo de integridad (análisis 2026-11-30):** con `match-result` abierto, un jugador podía inflar sus estadísticas sin límite (sin `partidaId` o con ids inventados), cargarle derrotas a cualquiera (los UUID son públicos en el leaderboard) y, por la deduplicación de DT-11, **bloquear el resultado real de una partida futura** registrando antes un resultado falso con su id (los ids son secuenciales). `gw_partida` no se puede corromper desde afuera, así que las estadísticas se pueden recalcular desde ahí.
- **Estado:** **Mitigado en `match-result` (2026-11-30); abierto en la creación de partidas y en la autenticación entre servicios.**
  - `jugador-service` verifica cada resultado contra `ingame-service` antes de sumarlo, con `GET /ingame/v1/partidas/{id}/resultado` y el mismo JWT recibido. Exige `partidaId` (si falta, 400). La partida tiene que existir y haberla jugado quien llama (si no, 422), estar `TERMINADA` (si no, 422, y no queda registrada) y coincidir jugadores, ganador y empate (si no, 422). Las estadísticas se aplican con los datos de ingame. Si ingame no responde: 503, e ingame lo deja pendiente y reintenta. Con esto `match-result` solo puede registrar resultados verdaderos, aunque lo llame cualquiera.
  - `GET /resultado` es un endpoint aparte de `GET /partidas/{id}` a propósito: no reintenta la notificación pendiente. Si la verificación usara `getPartida`, se armaría un bucle entre los dos servicios.
  - **Orden de despliegue:** primero ingame-service (endpoint `/resultado`, `partidaId` en el body). Un jugador-service nuevo rechaza los reportes sin `partidaId`; mientras tanto los resultados quedan pendientes y se reintentan.
  - Tests: `JugadorServiceMatchResultTest` (12), RS-01 a RS-03 y PC-19 en ingame.
  - **Sigue abierto:** `POST /ingame/v1/partidas` acepta cualquier JWT (partidas no aceptadas, victorias regaladas abandonando) y no hay identidad de servicio para jobs. El arreglo de fondo sigue siendo client credentials.
  - **Aislamiento de red (2026-12-01):** `start.ps1` arranca los seis servicios con `--server.address=127.0.0.1` y `configurar-lan.ps1` desactiva las reglas del firewall que dejaban entrar todo a `java.exe` en redes Públicas. Desde otra máquina ya no se llega a `jugador-service` ni a `ingame-service`: solo al frontend, y por él al BFF. Un jugador con su JWT todavía puede llamar a `POST /ingame/v1/partidas` **desde esta misma PC**, así que el arreglo de fondo sigue pendiente. Un servicio arrancado a mano desde el IDE no recibe `--server.address`. Ver `docs/plan-acceso-lan.md`.

---

### DT-14
**Copias por carta en el mazo sin validar; el catálogo no alcanza para 22 unidades**

- **Severidad:** Alta
- **Servicios:** `ingame-service`
- **Descripción:** `MazoService.validateCartas()` comprueba que cada carta esté desbloqueada, pero no que `cantidad` sea positiva ni que no supere las copias que el jugador posee o `maxCopias`. Además, editar un mazo `ACTIVO` no revalida el mínimo de 22 unidades. Con el catálogo de `seed-data.sql`, ninguna facción llega a 22 unidades respetando `maxCopias` (el máximo es 20, en Reinos del Norte); hoy los mazos se activan solo gracias a esta falta de validación.
- **Fuente:** `ingame-service/.../service/MazoService.java` (`validateCartas()`, `updateMazo()`, `setActiveMazo()`); `seed-data.sql`.
- **Corrección sugerida:** Primero ampliar el catálogo o bajar `MIN_UNIDADES_PARA_ACTIVAR`; después validar `1 ≤ cantidad ≤ min(copias poseídas, maxCopias)` y revalidar al editar un mazo activo. Agregar la validación sola deja a todos sin poder activar mazos.
- **Estado:** **Resuelto (2026-11-30).**
  - Al guardar un mazo: cada entrada necesita `cartaCatalogoId`, no puede repetirse, `cantidad >= 1` y `cantidad <=` copias poseídas (que nunca superan `maxCopias`). Errores 422 con el nombre de la carta.
  - Mínimo de unidades configurable: `gwent.mazos.min-unidades` (`MazoReglasConfig`, por defecto 22). `application.yml` lo fija en **22** desde que `seed-data.sql` tiene el catálogo propio (23-24 unidades por facción sin contar neutrales). Antes estuvo en 10 porque el catálogo anterior no llegaba a 22.
  - `MazoService.problemaParaJugar()` revalida el mínimo y las copias contra la colección actual al activar un mazo y en `createPartida` (los dos mazos). Un mazo guardado antes de este cambio con más copias de las poseídas da 422 con el motivo hasta que se corrija.
  - Editar un mazo activo que queda por debajo del mínimo lo pasa a `INACTIVO` (no se rechaza la edición, porque no hay endpoint para desactivar).
  - **Consecuencia con DT-17:** la colección inicial incluye las unidades no héroe de cada facción, así que un jugador nuevo puede armar y activar un mazo de cualquier facción sin desbloquear nada (antes traía solo las neutrales y no alcanzaba).
  - Tests: `MazoServiceCopiasTest`, PS-C07c, PS-C10b.

---

### DT-15
**Editar el líder de un mazo cambia el líder de la partida en curso**

- **Severidad:** Alta
- **Servicios:** `ingame-service`
- **Descripción:** `Partida` guarda una referencia al `Mazo`, no una copia del líder. `PartidaService` lee `mazo.getLider()` en cada resolución de ronda, al usar el líder y al armar el DTO. `updateMazo()` no comprueba si el mazo está en una partida activa, así que un jugador puede cambiar de líder en plena partida (incluso después de haber usado el anterior).
- **Fuente:** `PartidaService.getLiderHabilidadSafe()`, `MazoService.updateMazo()`.
- **Corrección sugerida:** Copiar el líder (o su habilidad) a `Partida` al crearla, o rechazar con 409 la edición de un mazo que está en una partida no terminada.
- **Estado:** **Resuelto (2026-11-30).** `Partida` guarda `liderJugadorUno` / `liderJugadorDos` (columnas `lider_jugador_uno_id` / `lider_jugador_dos_id`, FK a `gw_carta_catalogo`), copiados del mazo en `createPartida`. `PartidaService` y `LiderService` leen el líder solo con `partida.liderDe(jugadorId)`. Sin vuelta atrás al mazo: si el líder copiado es `null`, el jugador juega sin líder aunque después le agregue uno al mazo. Regresión: PS-X01, PS-X02, PS-X03, PS-C20, LS-03.
- **Al desplegar:** `ddl-auto: update` crea las columnas vacías. Las partidas no terminadas en ese momento quedarían sin líder; para conservarlos, ejecutar una vez:
  ```sql
  UPDATE gw_partida p
    JOIN gw_mazo m1 ON m1.id = p.mazo_jugador_uno_id
    JOIN gw_mazo m2 ON m2.id = p.mazo_jugador_dos_id
     SET p.lider_jugador_uno_id = m1.lider_id,
         p.lider_jugador_dos_id = m2.lider_id
   WHERE p.estado <> 'TERMINADA';
  ```
  (Las terminadas no lo necesitan: el líder solo se usa en partidas en curso. Su DTO mostrará `lider = null`.)

---

### DT-16
**Un mazo usado en una partida no se puede borrar (409 genérico)**

- **Severidad:** Media
- **Servicios:** `ingame-service`
- **Descripción:** `gw_partida` tiene FK a `gw_mazo` sin `ON DELETE`. Borrar un mazo que se usó en cualquier partida, aunque esté terminada, falla con `DataIntegrityViolationException`, que el handler devuelve como 409 "Data integrity violation", sin explicar la causa. Como esos mazos cuentan para el límite de 3 por facción, un jugador puede quedar sin poder crear mazos nuevos en esa facción.
- **Fuente:** `seed-data.sql` (FK de `gw_partida`), `MazoService.deleteMazo()`, `GlobalExceptionHandler`.
- **Corrección sugerida:** Borrado lógico o estado "archivado" que no cuente para el límite; como mínimo, comprobar antes de borrar y devolver un mensaje claro.
- **Estado:** **Resuelto (2026-11-30).** `DELETE` borra físicamente si el mazo nunca se usó en una partida; si se usó, lo **archiva** (`Mazo.deletedAt`, columna `deleted_at`, y `INACTIVO`). Un mazo archivado no aparece en el listado, da 404 al consultarlo, editarlo, activarlo, volver a borrarlo o usarlo en una partida nueva, y no cuenta para el límite de 3 por facción. La FK de `gw_partida` queda intacta. En ambos casos responde 204, con log `[M-{id}] Mazo borrado` o `Mazo archivado`. Tests: `MazoServiceArchivadoTest`, PS-C07b y `RepositoriosJpaTest` (H2 en modo MySQL, que verifica las consultas derivadas). Al desplegar, `ddl-auto: update` agrega la columna vacía: no hace falta backfill.

---

### DT-17
**Desbloqueo de cartas gratuito y autoservicio**

- **Severidad:** Media (baja mientras el sistema sea de pruebas)
- **Servicios:** `ingame-service`, `bff-service`
- **Descripción:** `POST /api/v1/players/me/cards` permite a cualquier jugador autenticado desbloquear cualquier carta, incluidos líderes, sin costo ni límite. La colección no restringe nada en la práctica.
- **Fuente:** `CartaJugadorController`, `CartaJugadorService.unlockCards()`, `PlayerCardGatewayController` (BFF).
- **Corrección sugerida:** Que el desbloqueo lo dispare el servidor (mazo inicial al registrarse, recompensas por partida) y quitar o proteger el endpoint público.
- **Estado:** **Parcial (2026-11-30).** Resuelto: un jugador nuevo ya no depende del endpoint para tener cartas. `CartaJugadorService.asegurarColeccionInicial()` le otorga todas las cartas neutrales no líder y todas las **unidades no héroe** de cada facción, con sus copias máximas, más un líder por facción (el de id más bajo). Con `seed-data.sql` cada facción llega a 25-27 unidades contando las neutrales, así que se puede armar un mazo (22) de cualquier facción sin desbloquear nada; quedan para desbloquear los héroes, los otros 3 líderes de cada facción y las especiales y climas de facción. **Completa en vez de otorgar una vez:** agrega lo que falte y sube las copias que estén por debajo, sin quitar nada; así los jugadores con la colección inicial anterior (solo neutrales y líderes) quedan al día la próxima vez que abren su colección o sus mazos. Se ejecuta antes de consultar la colección, desbloquear, crear o editar un mazo. **Se mantiene por decisión del dueño del producto:** `POST /players/me/cards` sigue siendo libre y no hay recompensas por partida. Riesgo menor: dos primeras requests simultáneas del mismo jugador pueden chocar con la restricción única `(jugador_id, carta_catalogo_id)` y una responde 409; reintentar la resuelve.

---

### DT-18
**`match-result` exitoso (204) se trata como error: WARN falso en cada partida**

- **Severidad:** Media (las estadísticas sí se actualizan, pero el monitoreo queda inútil)
- **Servicios:** `ingame-service`, `gwent-commons` (`gwent-communication`)
- **Descripción:** `jugador-service` responde `204 No Content` a `POST /api/v1/players/match-result`. `GenericRestInvokerImpl` devuelve `ServiceCallResponse(204, ok = null, error = null)` para un 204, y `isOk()` es `ok != null`, así que da `false`. `JugadorServiceClient.reportMatchResult()` interpreta eso como error y lanza la excepción de `errorMapper`. `PartidaService.notificarResultado()` la captura y escribe `Failed to update player stats for match …` en **cada** partida terminada, aunque la actualización haya funcionado. Así no se puede distinguir un fallo real de uno falso.
- **Fuente:** `gwent-commons/.../invoker/GenericRestInvokerImpl.java` (rama `status == NO_CONTENT`), `ServiceCallResponse.isOk()`, `ingame-service/.../client/JugadorServiceClient.java`.
- **Corrección sugerida:** En el cliente, considerar éxito cualquier `httpStatus().is2xxSuccessful()` sin `error`. O, en commons, que `isOk()` sea `error == null && httpStatus.is2xxSuccessful()` (afecta a todos los servicios: revisar otros endpoints 204, como `DELETE` de mazos desde el BFF).
- **Estado:** **Resuelto en `ingame-service` (2026-11-30).** `JugadorServiceClient` considera éxito cualquier 2xx sin `ErrorDTO`. Regresión: JC-04 (204 no es error) y JC-05 (2xx con `ErrorDTO` sí es error). No se tocó `gwent-commons`.
- **Mismo patrón en el BFF (resuelto 2026-11-30):** `bff-service` `IngameServiceClient.deleteMazo()` llamaba a `DELETE /ingame/v1/players/me/mazos/{id}` (204) con el mismo control. Confirmado por test: borrar un mazo desde el BFF respondía **500 aunque el mazo se borraba**. Corregido igual; tests en `IngameServiceClientMazoTest` (204 OK, 404, 409, 503 y 2xx con `ErrorDTO`).
- **Arreglo de fondo en `gwent-commons` 0.13.0 (2026-11-30):** `ServiceCallResponse.isOk()` pasa a ser `error == null && httpStatus.is2xxSuccessful()` y `RemoteServiceCommunicationException` tolera `error == null` (ya no hay NPE). Los 6 servicios usan 0.13.0; los parches locales de `JugadorServiceClient` (ingame) y `IngameServiceClient.deleteMazo()` (BFF) se quitaron y sus tests (JC-04, JC-05, `IngameServiceClientMazoTest`) ahora prueban el comportamiento de commons. Commons: commits `165dbc5` (release 0.12.0, que estaba sin commitear) y `e7c48d9` (0.13.0), tags `v0.12.0` y `v0.13.0`, con sus primeros tests (`ServiceCallResponseTest`, `RemoteServiceErrorMapperImplTest`).
- **A tener en cuenta:** con 0.13.0, `isOk()` puede ser `true` con `ok() == null` (respuestas 2xx sin body). Un cliente de un endpoint que devuelve body puede seguir haciendo `response.ok().getData()`; uno de un endpoint 204 no debe leer `ok()`.

---

### DT-19
**Bugs menores de habilidades confirmados por tests**

- **Severidad:** Baja
- **Servicios:** `ingame-service`
- **Descripción:** Cada ítem tiene un test con `@Tag("bug-conocido")` que hoy falla (ver `testing/plan-tests-partidas.md` §6):
  - **SM-09:** una carta con zona `null` lanza `NullPointerException` en `CartaPartidaStateMachine` (el mapa de transiciones es un `Map.of()`), en vez de `IllegalStateException` con mensaje.
  - **HA-31:** el Médico revive un Berserker con `transformado = true`; AbilityRules dice que debe resetearse a `false`. Ningún código pone el flag en `false` (tampoco al ir al cementerio ni al barajar cementerios).
  - **HA-56 / HA-57:** el Señuelo acepta como objetivo una carta de clima o una de slot lateral (Cuerno, Mardroeme) y la devuelve a la mano.
  - **HA-71:** un Scorch especial que no alcanza el umbral (o no tiene candidatos) queda en CAMPO con fila `null` hasta el fin de la ronda, porque el `return` temprano saltea el autodescarte (AbilityRules, SCORCH regla 5).
  - **LS-53:** `LIDER_DISCARD_DRAW` con el mismo id dos veces pasa la validación; la segunda llamada a `usarInstantaneo` intenta CEMENTERIO → CEMENTERIO y lanza `IllegalStateException` (500).
  - **LS-63:** el Scorch de líder (`procesarScorchFila` de `LiderService`) no tiene el control `maxFuerza <= 0` que sí tiene el de cartas: con un héroe de 10 y un Señuelo en la fila, destruye el Señuelo.
  - **PS-D08:** con `LIDER_DOUBLE_SPIES` activo, `buildTableroDTO` usa `calcularFilaPublica`, que no dobla espías: el tablero muestra menos fuerza que la que se usa al resolver la ronda.
  - **PS-M16:** `POST /mulligan` con `"cartaPartidaIds": null` lanza `NullPointerException` (500). El DTO no tiene `@NotNull` ni el servicio trata `null` como lista vacía.
  - **PC-02 / PC-06 / PC-07:** `GlobalExceptionHandler` de `ingame-service` no maneja `MethodArgumentNotValidException` ni `HttpMessageNotReadableException`; las captura el handler genérico y responden 500 "Internal server error" en lugar de 400. Afecta a cualquier body con campos `@NotNull` vacíos o enums inválidos. (El BFF valida algunos DTOs antes, pero no todos.)
  - **BF-06:** en el BFF, una ruta inexistente (`POST /api/v1/partidas`) responde 500 en lugar de 404, porque el handler genérico captura `NoResourceFoundException`. Además, `IngameServiceClient.createPartida()` del BFF quedó sin uso desde que se retiró el endpoint.
  - **Infraestructura:** `Partida` y `CartaPartida` usan `@Data` y se referencian mutuamente, así que `toString()` entra en recursión infinita (`StackOverflowError`). Hoy no se loguea ninguna entidad entera, pero bastaría un `log.debug("{}", partida)`. Corrección: `@ToString.Exclude` en `Partida.cartas`, `Partida.rondas` y en las referencias a `partida` (lo mismo para `equals/hashCode`).
- **Fuente:** `CartaPartidaStateMachine.transicionar()`; `HabilidadService.procesarMedico()`, `validateDecoyTarget()`, `procesarScorch()`.
- **Corrección sugerida:** Validar zona no nula; resetear `transformado` al revivir (o al descartar); exigir `tipo == UNIDAD` y `!esSlotLateral` en el objetivo del Señuelo; descartar el Scorch especial antes de los `return`.
- **Estado:** **Resuelto (2026-11-30).** Todos los ítems de la lista quedaron corregidos y sus tests ya no llevan `@Tag("bug-conocido")`:
  - SM-09: la máquina de estados trata la zona `null` como "sin transiciones" e informa `null → X`.
  - HA-31: `descartar`, `usarInstantaneo` y `revivirCarta` ponen `transformado = false`.
  - HA-56 / HA-57: el Señuelo solo acepta unidades que no sean de slot lateral (422 "DECOY can only target unit cards").
  - HA-71: el Scorch especial se descarta siempre (`procesarScorch` envuelve a `aplicarScorch`).
  - LS-53: `LIDER_DISCARD_DRAW` exige 2 ids distintos (422).
  - LS-63: el Scorch de líder tiene el control `maxFuerza <= 0`.
  - PS-D08: el tablero del DTO aplica `LIDER_DOUBLE_SPIES` (`PartidaService.dobleEspiasActivo()`, compartido con la resolución).
  - PS-M16: `cartaPartidaIds: null` equivale a lista vacía.
  - PC-02 / PC-06 / PC-07: `GlobalExceptionHandler` de ingame responde 400 para `MethodArgumentNotValidException` y `HttpMessageNotReadableException` (con los valores permitidos si es un enum).
  - BF-06: ingame y BFF responden 404 para `NoResourceFoundException` y 405 para `HttpRequestMethodNotSupportedException`. El BFF también responde 400 a los errores de `@Valid` (antes 500, p. ej. al crear un mazo).
  - Infraestructura: `@ToString.Exclude` y `@EqualsAndHashCode.Exclude` en las referencias bidireccionales de `Partida`, `CartaPartida`, `Ronda`, `Mazo` y `MazoCarta`.

---

### DT-20
**MUSTER con copias en el mazo falla con 500**

- **Severidad:** Alta — una habilidad entera no funciona.
- **Servicios:** `ingame-service`
- **Descripción:** `HabilidadService.procesarMuster()` llama a `cartaStateMachine.jugar(cp, fila)` sobre las copias que están en `MAZO`, pero `CartaPartidaStateMachine` solo permite `MAZO → MANO`. Se lanza `IllegalStateException`, el handler la devuelve como 500 y la transacción revierte la jugada. Un jugador no puede jugar una carta con MUSTER mientras queden copias en su mazo; solo funciona cuando no hay copias (y entonces no hace nada).
- **Fuente:** `HabilidadService.procesarMuster()`; test HA-40 de `HabilidadServiceAlJugarTest`.
- **Corrección sugerida:** Mismo patrón que `LiderService.procesarPickClima()`: `robar(cp)` y luego `jugar(cp, fila)`. O agregar a la máquina de estados un método explícito `invocarDesdeMazo()` con la transición `MAZO → CAMPO`, documentada en `MachineStates.md`.
- **Estado:** **Resuelto (2026-11-30).** `procesarMuster` ahora hace `robar` + `jugar`. El test HA-40 quedó como regresión.

---

### DT-21
**Cuerno y Mardroeme como slot lateral quedan sin fila: no tienen efecto**

- **Severidad:** Alta — dos cartas especiales no hacen nada.
- **Servicios:** `ingame-service`
- **Descripción:** En `PartidaService.jugarCarta()`, para las cartas de slot lateral se valida `req.fila` (no puede ser `null` ni `AGIL` ni estar ocupada), pero la fila que se asigna sale de `determinarFila(carta, req.getFila())`, que para una carta de fila fija devuelve la del catálogo. En `seed-data.sql` "Cuerno del Comandante" y "Mardroeme" tienen fila `NULL`, así que quedan en `CAMPO` con `filaEnCampo = null`. Consecuencias:
  - `tieneHorn()` busca por fila: el Cuerno nunca dobla.
  - `procesarMardroeme()` sale si la fila es `null`, y `procesarBerserker()` tampoco la encuentra: nunca transforma.
  - El control de "slot ocupado" compara por fila: nunca salta, se pueden apilar.
  - `buildTableroDTO()` nunca los muestra en `slotLateral*`.
- **Fuente:** `PartidaService.jugarCarta()` (cálculo de `filaDestino`); `seed-data.sql` (filas de esas cartas); test PS-J17.
- **Corrección sugerida:** para `esSlotLateral`, usar `req.getFila()` como `filaDestino` en lugar de `determinarFila()`.
- **Estado:** **Resuelto (2026-11-30).** Para cartas de slot lateral, `filaDestino = req.getFila()`. Regresión: PS-J17, PS-J17b (el Cuerno dobla al resolver), PS-J17c (la Mardroeme transforma) y PS-J17d (segundo Cuerno en la misma fila → 422).

---

### DT-22
**La clave privada que firma los JWT estaba versionada en git**

- **Severidad:** Crítica — con esa clave cualquiera que lea el repositorio puede firmar un token válido a nombre de cualquier jugador.
- **Servicios:** `auth-service` (y todos los que confían en sus tokens).
- **Descripción:** `auth-service/src/main/resources/keys/private.pem` y `public.pem` se agregaron en el commit `9111784` (2026-02-06). El `.gitignore` tenía `**/private.pem` y `**/keys/`, pero no tenía efecto: git ignora solo archivos que todavía no rastrea. Además el `kid` era fijo (`gwent-auth-key`), así que una rotación no se notaba en los servicios que cachean el JWKS.
- **Fuente:** `git ls-files`; `application.yml` de auth-service (`classpath:keys/...`); `JwtService`.
- **Estado:** **Resuelto (2026-12-01).**
  - Los dos archivos salieron del repositorio (`git rm --cached`) y se borraron del árbol de trabajo.
  - El par vive en `%LOCALAPPDATA%\GwentMS\keys` (`GWENT_JWT_KEYS_DIR` lo cambia). Si no existe ninguna de las dos claves, auth-service genera un par RSA 2048 nuevo al arrancar y lo avisa con un WARN. Si existe solo una, no arranca: generar la otra daría un par que no coincide.
  - El `kid` es la huella RFC 7638 de la clave pública: al rotarla, los demás servicios ven un `kid` desconocido y vuelven a bajar el JWKS sin reiniciarse.
  - Se generó un par nuevo. Se comprobó que un token firmado con la clave vieja recibe 401 en el BFF, con el `kid` viejo y también con el `kid` actual.
  - Los tests de auth-service usan su propio par en `target/test-jwt-keys`.
- **Pendiente:** la clave vieja sigue en el historial de git (y en cualquier clon o fork). Ya no sirve para firmar tokens aceptados, pero quitarla del historial exige reescribirlo (`git filter-repo`) y hacer un push forzado, lo que cambia los hashes de todos los commits desde `9111784`.

---

### DT-23
**Credenciales de desarrollo de MySQL públicas (`root` / `admin`)**

- **Severidad:** Baja — MySQL solo acepta conexiones de esta PC.
- **Servicios:** todos (los seis `application.yml`) y los scripts.
- **Descripción:** el usuario `root` y la clave `admin` estaban escritos en cada `application.yml` y en `scripts/common.ps1`, en un repositorio público. Quien tenga acceso de red a MySQL puede entrar como administrador de la base.
- **Fuente:** `spring.datasource` de cada servicio; `$DbUser` / `$DbPassword` en `scripts/common.ps1`.
- **Estado:** **Mitigado (2026-12-01).**
  - Los servicios y los scripts leen `GWENT_DB_USER` y `GWENT_DB_PASSWORD`. Si no están definidas usan `root` / `admin`, así que el repositorio sigue sirviendo tal como se clona.
  - MySQL escucha solo en `127.0.0.1` (`bind-address` en `my.ini`, puesto por `configurar-lan.ps1`).
- **Pendiente:** cambiar la clave real de MySQL y definir las variables. Por ejemplo, `ALTER USER 'root'@'localhost' IDENTIFIED BY '<nueva>';` y `setx GWENT_DB_PASSWORD "<nueva>"` (abrir una consola nueva antes de `start.ps1`). A futuro, un usuario propio para la aplicación con permisos solo sobre la base `gwent`, en lugar de `root`.
