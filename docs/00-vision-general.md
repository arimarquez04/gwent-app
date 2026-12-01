# 00 — Visión General del Sistema Gwent MS

| | |
|---|---|
| **Versión** | 1.1 |
| **Fecha** | 2026-12-01 (1.0: 2026-11-02) |
| **Responsable** | Arielito |
| **Audiencia** | Desarrolladores actuales y futuros, equipo de soporte y mantenimiento |

---

## 1. Propósito y alcance

Gwent MS es el backend de un videojuego de cartas basado en Gwent (el juego dentro de The Witcher 3). Implementa el ciclo de vida completo del juego: autenticación de usuarios, gestión de perfiles, colección de cartas, construcción de mazos, partidas con lógica de rondas y habilidades, sistema de desafíos entre jugadores y ranking global.

**Qué cubre este sistema:**
- Registro, autenticación y autorización de jugadores.
- Gestión de perfiles y estadísticas (victorias, derrotas, empates).
- Catálogo de cartas y colección personal de cada jugador.
- Construcción de mazos con validaciones de negocio.
- Partidas completas con máquina de estados (mulligan → rondas → fin).
- Desafíos entre jugadores que derivan en partidas.
- Leaderboard (tabla de posiciones) global.
- Frontend web (`frontend/`, React + Vite + TypeScript) que consume el BFF.
- Servidor MCP (`mcp-server/`) para que una sesión de Claude juegue como un jugador más, también a través del BFF.

**Qué no cubre:**
- Clientes nativos o móviles: los clientes son el frontend web y el servidor MCP (y Postman / Swagger para pruebas).
- Notificaciones en tiempo real (WebSockets, Server-Sent Events).
- Monetización, microtransacciones ni marketplace de cartas.
- Migraciones de base de datos automáticas (Flyway/Liquibase); el esquema se gestiona manualmente con `seed-data.sql` y `ddl-auto: update`.

---

## 2. Audiencia

| Rol | Qué busca en esta documentación |
|---|---|
| **Desarrollador nuevo** | Entender el mapa del sistema antes de tocar código: qué hace cada servicio, cómo se comunican, cómo se autentica una llamada. |
| **Desarrollador actual** | Referencia de contratos, reglas de negocio y patrones que no están explícitos en el código. |
| **Equipo de soporte** | Saber qué servicio atiende cada error, cómo rastrear una falla entre servicios, qué tablas afecta cada proceso. |
| **Arquitecto** | Decisiones de diseño tomadas, deuda técnica conocida y trade-offs documentados. |

---

## 3. Glosario del dominio

### Términos del juego

| Término | Definición |
|---|---|
| **Carta** | Unidad básica del juego. Tiene tipo (UNIDAD, CLIMA, ESPECIAL, LIDER), facción, fila asignada y opcionalmente una habilidad. |
| **Mazo** | Colección de cartas seleccionadas por un jugador para jugar. Pertenece a una facción. Requiere mínimo 22 unidades para poder activarse. |
| **Líder** | Carta especial de tipo LIDER incluida en el mazo. Tiene una habilidad única que se puede usar una vez por partida. |
| **Facción** | Grupo temático de cartas: `REINO_DEL_NORTE`, `NILFGAARD`, `MONSTRUOS`, `SCOIA_TAEL`, `SKELLIGE`, `NEUTRAL`. |
| **Fila** | Zona del campo donde se juega una carta: `CUERPO_A_CUERPO`, `DISTANCIA`, `ASEDIO`. `AGIL` indica que la carta puede ir en cualquiera de las tres. |
| **Partida** | Enfrentamiento entre dos jugadores. Se juega en rondas; gana quien gane 2 de 3. |
| **Ronda** | Fase dentro de una partida. En cada ronda los jugadores juegan cartas o pasan. Gana la ronda quien tenga mayor puntaje en el campo. |
| **Mulligan** | Fase inicial de la partida donde cada jugador puede cambiar hasta 2 cartas de su mano por otras del mazo. |
| **Pasar** | Acción en la que un jugador indica que no jugará más cartas en la ronda actual. Cuando ambos pasan, la ronda se resuelve. |
| **Habilidad** | Efecto especial de una carta al ser jugada (ej: ESPIA, MEDICO, MUSTER, SCORCH). Ver `AbilityRules.md` para la lista completa. |
| **Slot lateral** | Posición especial en una fila para cartas de tipo ESPECIAL que modifican la fila (ej: Cuerno del Comandante). Solo hay 1 por fila por jugador. |
| **Vida** | Cantidad de rondas que le quedan a un jugador. Cada jugador comienza con 2 vidas; pierde una al perder una ronda. |

### Términos técnicos

| Término | Definición (primera aparición) |
|---|---|
| **BFF** (*Backend for Frontend*) | Patrón donde un servicio concentra todas las llamadas del cliente, haciendo de intermediario entre el frontend y los microservicios internos. Aquí es `bff-service`. |
| **JWT** (*JSON Web Token*) | Estándar para tokens de autenticación firmados digitalmente. El sistema usa RS256 (firma asimétrica con clave privada/pública). |
| **JWKS** (*JSON Web Key Set*) | Endpoint estándar que expone las claves públicas de verificación de JWTs. `auth-service` lo publica en `/.well-known/jwks.json`. |
| **RS256** | Algoritmo de firma JWT que usa un par de claves RSA: `private.pem` para firmar (solo `auth-service`) y la pública, publicada en el endpoint JWKS, para verificar (todos los demás). Las claves viven fuera del repositorio, en `%LOCALAPPDATA%\GwentMS\keys`. |
| **OAuth2 Resource Server** | Configuración de Spring Security que hace que un servicio valide JWTs de entrada en vez de emitirlos. Todos los servicios excepto `auth-service` la usan. |
| **Actor** | Record de `gwent-security` [commons] que representa al jugador autenticado dentro de un request: `userId`, `gameId`, `username`, `tag`. Se extrae del JWT en cada servicio via `ActorResolver`. |
| **RestClient** | Cliente HTTP de Spring (desde 6.1) usado internamente para comunicación entre servicios. Configurado con `AuthForwardingInterceptor` de `gwent-communication` [commons]. |
| **Auto-configuración** (*AutoConfiguration*) | Mecanismo de Spring Boot que activa beans automáticamente cuando se cumple una condición, sin que el servicio que consume la librería tenga que declarar nada. `gwent-commons` aporta dos: `GwentJwtDecoderAutoConfig` y `CommonsCommunicationAutoConfig`. |
| **ddl-auto** | Propiedad de Spring JPA que controla si Hibernate crea/modifica el esquema de base de datos al arrancar. Los servicios usan `update` (aplica cambios incrementales) excepto `ranking-service` que usa `validate`. |
| **Seed data** | Datos iniciales de catálogo (cartas y líderes) cargados manualmente via `ingame-service/src/main/resources/seed-data.sql`. |

---

## 4. Módulos y responsabilidades

| Módulo | Puerto | Responsabilidad | Base de datos |
|---|:---:|---|---|
| **bff-service** | 8080 | Único punto de entrada público (`/api/**`). Autentica el JWT entrante, extrae el `Actor` y delega cada request al microservicio correspondiente propagando el token. No tiene lógica de negocio propia. | Lee `gwent` vía JPA (sin tablas propias; solo actúa como proxy) |
| **auth-service** | 8085 | Registro de usuarios, login flexible (email / `gameId#tag` / username), cambio de contraseña. Firma JWTs RS256 y publica el endpoint JWKS. | Tabla `gw_user` |
| **jugador-service** | 8082 | Perfil del jugador (apodo, avatarUrl, nivel). Estadísticas de partidas (victorias, derrotas, empates). Endpoint interno `POST /match-result` llamado por `ingame-service` al terminar una partida. | Tabla `gw_jugador` |
| **ingame-service** | 8083 | Catálogo de cartas, colección del jugador, mazos y la lógica completa de partidas. Gestiona la máquina de estados de cada partida y todas las habilidades de cartas y líderes. | Tablas `gw_carta_catalogo`, `gw_carta_jugador`, `gw_mazo`, `gw_mazo_carta`, `gw_partida`, `gw_carta_partida`, `gw_ronda` |
| **ranking-service** | 8084 | Leaderboard global y posición individual. Lee directamente la tabla `gw_jugador` (propiedad de `jugador-service`) en modo solo lectura (`@Immutable`). Ver nota de deuda técnica en §7. | Tabla `gw_jugador` (compartida, lectura) |
| **solicitud-service** | 8086 | Gestión de desafíos entre jugadores: crear, aceptar, rechazar, cancelar. Al aceptar, llama a `ingame-service` para crear la partida y guarda el `partidaId` resultante. | Tabla `gw_solicitud` |
| **frontend** | 5173 (dev) | Cliente web: registro, perfil, colección, mazos, desafíos y la mesa de juego. Solo habla con el BFF (en desarrollo, Vite reenvía `/api` a `127.0.0.1:8080`). Es lo único que se puede abrir a la red local (`start.ps1 -Lan`, ver `docs/plan-acceso-lan.md`). Ver `frontend/README.md`. | — |
| **mcp-server** | — (stdio) | Servidor MCP: tools, resources y prompts para que Claude juegue con una cuenta. Es un cliente del BFF; Claude Code lo arranca como proceso hijo. Ver `mcp-server/README.md`. | — |

---

## 5. Diagrama de contexto (C4 — Nivel 1)

*Responde: ¿quiénes interactúan con el sistema y qué sistemas externos existen?*

```mermaid
---
id: 26f45824-83db-4b5d-b2ad-ba37ca41a1b1
---
flowchart TB
    user["👤 Jugador\n(frontend web :5173)"]
    claude["🤖 Claude\n(Claude Code + mcp-server)"]
    qa["👤 Desarrollador / QA\n(Postman / Swagger)"]

    subgraph gwentms["**Gwent MS**\nBackend del juego de cartas Gwent"]
        bff["bff-service\n:8080\nÚnico punto de entrada"]
    end

    mysql[("🗄️ MySQL\nlocalhost:3306\nBase de datos: gwent")]

    user -->|"HTTP REST\n/api/**"| bff
    claude -->|"HTTP REST\n/api/**"| bff
    qa -->|"HTTP REST\n/api/**"| bff
    gwentms -->|"JDBC / JPA\nTodos los servicios"| mysql
```

> No existen sistemas externos adicionales: sin broker de mensajes, sin caché ni proveedor de imágenes. El frontend y el servidor MCP están en este mismo repositorio y son clientes del BFF, como cualquier otro.

---

## 6. Diagrama de contenedores (C4 — Nivel 2)

*Responde: ¿qué servicios componen el sistema, en qué tecnología corren y cómo se comunican entre sí?*

```mermaid
---
id: 6f3364b8-923f-4ad4-9fae-196deca178de
---
flowchart TB
    user["👤 Jugador \n frontend web (React) :5173"]
    claude["🤖 Claude \n mcp-server (Java, stdio)"]

    subgraph gwentms["Gwent MS — Microservicios (Spring Boot 3.5.10 · Java 21)"]
        direction TB

        bff["**bff-service** \n :8080 \n API Gateway \n OAuth2 Resource Server"]

        subgraph internos["Servicios internos (sin acceso público directo)"]
            auth["**auth-service** \n :8085 \n Autenticación JWT RS256 \n Proveedor JWKS"]
            jugador["**jugador-service** \n :8082 \n Perfiles y estadísticas"]
            ingame["**ingame-service** \n :8083 \n Cartas, mazos y partidas"]
            ranking["**ranking-service** \n :8084 \n Leaderboard"]
            solicitud["**solicitud-service** \n :8086 \n Desafíos entre jugadores"]
        end
    end

    mysql[("🗄️ MySQL :3306 \n Base de datos: gwent")]

    user -->|"HTTP REST /api/**"| bff
    claude -->|"HTTP REST /api/**"| bff

    bff -->|"POST /auth/v1/register \n POST /auth/v1/login \n PATCH .../password"| auth
    bff -->|"GET·PATCH /api/v1/players/me \n POST /match-result (interno)"| jugador
    bff -->|"Cartas, mazos \n y partidas"| ingame
    bff -->|"GET /ranking/v1/..."| ranking
    bff -->|"POST·GET /solicitud/v1/..."| solicitud

    solicitud -->|"POST /ingame/v1/partidas \n (al aceptar desafío)"| ingame
    ingame -->|"POST /api/v1/players/match-result \n (al terminar partida)"| jugador

    auth --- mysql
    jugador --- mysql
    ingame --- mysql
    ranking -.-|"Lectura directa \n gw_jugador (⚠️ acoplamiento)"| mysql
    solicitud --- mysql
```

**Leyenda:**
- Flechas sólidas `→`: comunicación HTTP REST con JWT propagado.
- Flecha punteada `-.->`: `ranking-service` lee la tabla `gw_jugador` directamente, sin pasar por `jugador-service` (ver §7).
- La clave pública JWKS se descarga dinámicamente desde `auth-service` al arrancar cada servicio interno; no se copia localmente.

---

## 7. Mapa de dependencias entre módulos

```mermaid
---
id: 07e997c8-d847-449e-9231-9c777f952dd6
---
flowchart LR
    subgraph commons["gwent-commons 0.12.0 (librería externa compartida)"]
        gc["gwent-common\nGenericResponseDTO\nErrorDTO\nExcepciones"]
        gct["gwent-contracts\nRegisterRequest\nLoginRequest\nTokenResponse\nJwtClaimNames"]
        gd["gwent-domain\nUserEntity"]
        gs["gwent-security\nActor\nGwentJwtDecoderAutoConfig"]
        gcom["gwent-communication\nGenericRestInvoker\nAuthForwardingInterceptor\nRemoteServiceErrorMapper"]
    end

    gcom --> gc
    gcom --> gct
    gcom --> gd

    subgraph ms["Gwent MS"]
        auth2["auth-service"] --> gc & gct & gd
        bff2["bff-service"] --> gc & gct & gs & gcom
        jugador2["jugador-service"] --> gc & gct & gs & gcom
        ingame2["ingame-service"] --> gc & gct & gs & gcom
        ranking2["ranking-service"] --> gc & gct & gs & gcom
        solicitud2["solicitud-service"] --> gc & gct & gs & gcom
    end
```

**Notas sobre el mapa:**
- `auth-service` es el único que usa `gwent-domain` (la entidad `UserEntity` / tabla `gw_user`). Los demás servicios definen sus entidades localmente.
- `auth-service` es el único que **no** usa `gwent-communication` (no llama a otros servicios) ni `gwent-security` (no valida JWTs; los emite).
- Todos los servicios que usan `gwent-communication` obtienen `GenericRestInvoker`, `AuthForwardingInterceptor` y `RemoteServiceErrorMapper` automáticamente vía `CommonsCommunicationAutoConfig`.

---

## 8. Principios de diseño observados en el código

| Principio | Cómo se aplica |
|---|---|
| **Identidad desde el JWT, nunca desde el body** | Todos los servicios extraen el `userId` del actor via `actorResolver.currentActor()`. El cliente nunca envía su propio `playerId`. Fuente: CLAUDE.md y todos los controllers. |
| **BFF como único punto de entrada** | Solo `bff-service` expone la API pública (`/api/**`) y tiene `permitAll` en `/api/v1/auth/register` y `login`. `start.ps1` arranca los seis servicios con `--server.address=127.0.0.1` y MySQL escucha en `127.0.0.1` (`configurar-lan.ps1`): desde otra máquina solo se llega al frontend, que reenvía `/api` al BFF. Ver `docs/plan-acceso-lan.md`. |
| **Secretos fuera del repositorio** | La clave que firma los JWT vive en `%LOCALAPPDATA%\GwentMS\keys` y auth-service la genera si no existe. Las credenciales de MySQL salen de `GWENT_DB_USER` / `GWENT_DB_PASSWORD` (con valores de desarrollo por defecto). |
| **Token propagado, no reemitido** | `AuthForwardingInterceptor` [commons] copia el header `Authorization` entrante a cada llamada saliente. El BFF no regenera tokens. |
| **Errores estandarizados** | Cada servicio tiene un `GlobalExceptionHandler` que devuelve `ErrorDTO` [commons]. `GenericRestInvokerImpl` lo parsea al recibir respuestas de error de otros servicios. |
| **Auto-configuración vía librería** | `gwent-commons` activa beans mediante `@AutoConfiguration` registradas en `META-INF/spring/`. Los servicios no declaran esos beans; solo declaran la dependencia Maven. |

---

## 9. Deuda técnica y limitaciones conocidas

La deuda técnica del sistema está centralizada en [docs/deuda-tecnica.md](deuda-tecnica.md). Los ítems que afectan la arquitectura general son:

| ID | Descripción breve | Severidad |
|---|---|:---:|
| [DT-01](deuda-tecnica.md#dt-01) | `ranking-service` lee `gw_jugador` directo sin pasar por la API | Media |
| [DT-02](deuda-tecnica.md#dt-02) | Sin migraciones automáticas (Flyway / Liquibase) | Media |
| [DT-03](deuda-tecnica.md#dt-03) | `CreatePartidaRequest` requiere ambos mazoIds explícitos (temporal) | Baja |
| [DT-04](deuda-tecnica.md#dt-04) | Habilidad `ESCUDO_IMPENETRABLE` sin implementar (ninguna carta del catálogo actual la usa) | Baja |
| [DT-05](deuda-tecnica.md#dt-05) | ~~Estado de implementación de las 18 habilidades de líder sin confirmar~~ (confirmado: las 18 están implementadas) | — |
| [DT-13](deuda-tecnica.md#dt-13) | `match-result` y creación de partida aceptan cualquier JWT de jugador (mitigado: resultados verificados y servicios solo en `127.0.0.1`) | Media |
| [DT-22](deuda-tecnica.md#dt-22) | ~~La clave privada de los JWT estaba versionada en git~~ (rotada; queda en el historial) | Crítica |
| [DT-23](deuda-tecnica.md#dt-23) | Credenciales de desarrollo de MySQL públicas (`root` / `admin`) | Baja |
