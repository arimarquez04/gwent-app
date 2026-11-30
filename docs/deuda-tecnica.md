# Deuda Técnica y Limitaciones Conocidas

| | |
|---|---|
| **Versión** | 1.0 |
| **Fecha** | 2026-11-02 |
| **Responsable** | Arielito |

Este archivo centraliza toda la deuda técnica y las limitaciones conocidas del sistema. Cada ítem tiene una referencia al proceso o módulo donde fue detectado.

---

## Índice de ítems

| ID | Descripción breve | Severidad | Servicio(s) | Detectado en |
|---|---|:---:|---|---|
| [DT-01](#dt-01) | `ranking-service` lee `gw_jugador` directo sin pasar por la API | Media | `ranking-service`, `jugador-service` | `00-vision-general` |
| [DT-02](#dt-02) | Sin migraciones automáticas (Flyway / Liquibase) | Media | Todos | `00-vision-general` |
| [DT-03](#dt-03) | `CreatePartidaRequest` requiere ambos mazoIds explícitos (temporal) | Baja | `ingame-service`, `solicitud-service` | `00-vision-general` |
| [DT-04](#dt-04) | Carta ESPECIAL "Toque de Axii" (`ESCUDO_IMPENETRABLE`) no se puede jugar | Baja | `ingame-service` | `00-vision-general` |
| [DT-05](#dt-05) | Estado de implementación de las 18 habilidades de líder sin confirmar | PENDIENTE | `ingame-service` | `00-vision-general` |
| [DT-06](#dt-06) | Login devuelve HTTP 202 pero el body tiene `status: 201` | Baja | `bff-service` | `auth-registro-login` |
| [DT-07](#dt-07) | Métodos `register()` y `login()` sin invoker en `AuthServiceClient` (código muerto) | Baja | `bff-service` | `auth-registro-login` |
| [DT-08](#dt-08) | `AuthService` en `bff-service` es una clase vacía sin rol | Baja | `bff-service` | `auth-registro-login` |
| [DT-09](#dt-09) | Registro sin rollback: si `jugador-service` falla, el usuario queda sin perfil | **Media** | `bff-service`, `jugador-service` | `auth-registro-login` |
| [DT-10](#dt-10) | ~~Partida que termina por `usar-lider` no notifica el resultado~~ (resuelto) | Alta | `ingame-service` | `ingame-ciclo-partida` |
| [DT-11](#dt-11) | Notificación de resultado best-effort, previa al commit y no idempotente | Media | `ingame-service`, `jugador-service` | `ingame-ciclo-partida` |
| [DT-12](#dt-12) | Sin abandono, rendición ni timeout de partida | Media | `ingame-service` | `ingame-ciclo-partida` |
| [DT-13](#dt-13) | `match-result` y creación de partida aceptan cualquier JWT de jugador | **Alta** (según exposición de red) | `jugador-service`, `ingame-service` | `ingame-ciclo-partida` |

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
- **Estado:** Actualizado 2026-11-30. Feature incompleta solo para esta carta.

---

### DT-05
**Estado de implementación de las 18 habilidades de líder sin confirmar**

- **Severidad:** PENDIENTE DE CONFIRMAR
- **Servicios:** `ingame-service`
- **Descripción:** `LiderService` declara despacho por enum para las 18 habilidades `LIDER_*`. No se ha verificado si todas están implementadas o si algunas son stubs. Ver `AbilityRules.md` en la raíz del proyecto para la lista completa.
- **Fuente:** `ingame-service/.../service/LiderService.java` — PENDIENTE revisar implementación real de cada método.
- **Estado:** **PENDIENTE DE CONFIRMAR.**

---

### DT-06
**Login devuelve HTTP 202 pero el body tiene `status: 201`**

- **Severidad:** Baja
- **Servicios:** `bff-service`
- **Descripción:** El método `login()` en `bff-service/AuthControllerImpl` tiene `@ResponseStatus(HttpStatus.ACCEPTED)` (HTTP 202), pero construye el `GenericResponseDTO` con `status(HttpStatus.CREATED.value())` (201). El cliente recibe HTTP 202 en los headers pero lee 201 en el campo `status` del body JSON.
- **Fuente:** `bff-service/src/main/java/com/arimar/gwent/bff/controller/AuthControllerImpl.java`, método `login()`
- **Corrección sugerida:** Cambiar a `@ResponseStatus(HttpStatus.OK)` y `status(HttpStatus.OK.value())`, consistente con el comportamiento esperado de un login.
- **Estado:** Conocido. Sin impacto funcional, pero confunde al cliente.

---

### DT-07
**Métodos `register()` y `login()` sin invoker en `AuthServiceClient` (código muerto)**

- **Severidad:** Baja
- **Servicios:** `bff-service`
- **Descripción:** `AuthServiceClient` tiene dos versiones de cada operación: `register()` / `registerWithInvoker()` y `login()` / `loginWithInvoker()`. Las versiones sin invoker usan `RestClient` directamente, sin manejo de errores ni logging centralizado, y nunca son llamadas. Son código muerto.
- **Fuente:** `bff-service/src/main/java/com/arimar/gwent/bff/client/AuthServiceClient.java`
- **Corrección sugerida:** Eliminar `register()` y `login()` (los que no usan invoker).
- **Estado:** Conocido.

---

### DT-08
**`AuthService` en `bff-service` es una clase vacía sin rol**

- **Severidad:** Baja
- **Servicios:** `bff-service`
- **Descripción:** Existe `bff-service/.../service/AuthService.java` anotada con `@Service` pero sin ningún método ni lógica. Es una clase stub que no cumple ninguna función. El `AuthControllerImpl` la recibe por inyección pero no la usa.
- **Fuente:** `bff-service/src/main/java/com/arimar/gwent/bff/service/AuthService.java`
- **Corrección sugerida:** Eliminar la clase y remover la inyección en `AuthControllerImpl`.
- **Estado:** Conocido.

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
- **Estado:** Conocido. Recuperación manual descrita en `procesos/ingame-ciclo-partida.md` §10.

---

### DT-12
**Sin abandono, rendición ni timeout de partida**

- **Severidad:** Media
- **Servicios:** `ingame-service`
- **Descripción:** Una partida solo termina jugándose. Si un jugador deja de responder, ambos quedan bloqueados para crear partidas nuevas porque se permite una sola partida activa por jugador.
- **Fuente:** `EstadoPartida`, `PartidaController`, `PartidaService.createPartida()` (validación de partida activa)
- **Corrección sugerida:** Endpoint de rendición y/o expiración por inactividad que deje la partida `TERMINADA` con ganador.
- **Estado:** Conocido.

---

### DT-13
**`match-result` y creación de partida aceptan cualquier JWT de jugador**

- **Severidad:** Alta si `jugador-service` / `ingame-service` son alcanzables sin pasar por el BFF; baja en caso contrario.
- **Servicios:** `jugador-service`, `ingame-service`
- **Descripción:** `POST /api/v1/players/match-result` (interno) y `POST /ingame/v1/partidas` solo exigen un JWT válido. Un jugador puede sumarse victorias o crear partidas sin desafío llamando directamente al servicio.
- **Fuente:** `SecurityConfig` de ambos servicios (`anyRequest().authenticated()`)
- **Corrección sugerida:** Autenticación de servicio a servicio (client credentials / scope interno) o aislar esos puertos en red privada.
- **Estado:** Conocido.
