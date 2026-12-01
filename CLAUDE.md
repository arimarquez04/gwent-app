# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Run Commands

Each service is built and run independently with Maven. From the service directory:

```bash
# Build
./mvnw clean package -DskipTests

# Run
./mvnw spring-boot:run

# Run tests
./mvnw test

# Run a single test class
./mvnw test -Dtest=MyTestClass

# Run a single test method
./mvnw test -Dtest=MyTestClass#myMethod
```

On Windows without the Maven wrapper:
```bash
mvn spring-boot:run
```

Services must be started independently; there is no root aggregator POM.

**Everything at once (Windows):** `scripts\start.ps1` starts MySQL80, builds the services whose code changed, runs the six jars from `%LOCALAPPDATA%\GwentMS` (logs in `...\GwentMS\logs`) and starts Vite; `scripts\stop.ps1` closes only what start.ps1 opened. `start.ps1 -ReiniciarBase` drops the `gwent` database and reloads `seed-data.sql` (asks for confirmation). `scripts\create-shortcuts.ps1` creates the desktop shortcuts.

**LAN play:** `start.ps1` always runs the services with `--server.address=127.0.0.1` (so the Vite proxy targets `127.0.0.1:8080`, not `localhost`); `start.ps1 -Lan` starts Vite with `--host` and prints the LAN URL. `scripts\configurar-lan.ps1` (run once, self-elevates; `-Deshacer` reverts) opens TCP 5173 for Private networks / LocalSubnet only, disables the catch-all inbound rules for `java.exe`/`node.exe` on Public networks, binds MySQL to 127.0.0.1 in `my.ini` and offers to mark the network Private. See `docs/plan-acceso-lan.md`.

**Frontend** (`frontend/`, React + Vite + TypeScript): `npm install`, then `npm run dev` (port 5173, proxies `/api` to the BFF on 8080) or `npm run build`. It only talks to the BFF; TS mirrors of the BFF DTOs live in `frontend/src/api/types.ts` — update them when a BFF DTO changes. See `frontend/README.md`.

**MCP server** (`mcp-server/`, Spring Boot 3.5 + Spring AI 1.1.x, stdio transport): lets a Claude session play through the BFF with one account per instance (`GWENT_IDENTIFIER` / `GWENT_PASSWORD`). `mvn clean package` builds `target/gwent-mcp.jar`; Claude Code runs a copy from `%LOCALAPPDATA%\GwentMS\mcp\`; `scripts\start.ps1` rebuilds and copies it when its code changes, and `scripts\registrar-mcp.ps1 -Identificador <account> [-Permisos]` verifies the account and registers it (`claude mcp add --scope local`). Its Java DTOs (`bff/dto/Dto.java`) and the move rules in `juego/JugadasValidas.java` mirror the BFF DTOs and `frontend/src/pages/partida/` — update them together. stdout belongs to the protocol: never log to the console there. See `mcp-server/README.md` and `docs/plan-mcp-server.md`.

## Architecture

Spring Boot 3.x microservices (Java 21) with a BFF pattern. All public traffic enters through `bff-service` on port 8080. Internal services communicate over plain HTTP REST using Spring's `RestClient`.

**Service ports:**
- `bff-service` — 8080 (public entry, `/api/**`)
- `jugador-service` — 8082
- `ingame-service` — 8083 (`/ingame/v1`)
- `ranking-service` — 8084 (`/ranking/v1`)
- `auth-service` — 8085 (`/auth/v1`)
- `solicitud-service` — 8086 (`/solicitud/v1`)

**Database:** MySQL on `localhost:3306`, database `gwent`, user `root`/`admin` by default (dev values; override with the `GWENT_DB_USER` / `GWENT_DB_PASSWORD` env vars, read by every service's `application.yml` and by `scripts\common.ps1`). All services share the same DB instance.

## gwent-commons Library

All services depend on a shared library (`gwent-commons`, version `0.13.1`, repo `arimarquez04/gwent-commons`) installed to local Maven with `mvn clean install` (release steps in its `REALISING.md`). Since 0.13.0, `ServiceCallResponse.isOk()` means "2xx without ErrorDTO": `ok()` can be null for 204 responses. Since 0.13.1, `CommonsCommunicationAutoConfig` (GenericRestInvoker, RemoteServiceErrorMapper, AuthForwardingInterceptor) is auto-discovered like `GwentJwtDecoderAutoConfig`: services must **not** add `@ImportAutoConfiguration` for it. Key packages:

| Module | Key types |
|---|---|
| `gwent-common` | `com.arimar.gwent.common.response.GenericResponseDTO` (the **only** version to use everywhere — controllers and clients) |
| `gwent-contracts` | `com.arimar.gwent.contracts.auth.request.{LoginRequest, RegisterRequest}`, `com.arimar.gwent.contracts.auth.response.TokenResponse`, `com.arimar.gwent.contracts.auth.claims.JwtClaimNames` |
| `gwent-security` | `com.arimar.gwent.security.actor.Actor` (fields: userId, gameId, username, tag) |
| `gwent-communication` | `com.arimar.gwent.communication.invoker.{GenericRestInvoker, ServiceCallResponse}`, `com.arimar.gwent.communication.error.RemoteServiceErrorMapper` |
| `gwent-domain` | `com.arimar.gwent.domain.user.UserEntity` |

## Identity & Security Rules

- JWT is RS256, signed by `auth-service`. The key pair is **never in the repo**: it lives in `%LOCALAPPDATA%\GwentMS\keys\{private,public}.pem` (override with the `GWENT_JWT_KEYS_DIR` env var; property `gwent.jwt.keys-dir`). If neither file exists, auth-service generates a new pair at startup (`gwent.jwt.generate-if-missing`); deleting both rotates the key. Its tests use their own pair in `target/test-jwt-keys`.
- The `kid` is the key's RFC 7638 thumbprint, so after a rotation the other services see an unknown `kid` and re-download the JWKS (`/.well-known/jwks.json`) without a restart. They validate via Spring OAuth2 resource server; no service keeps a copy of `public.pem`.
- The pair committed before 2026-12-01 (commit 9111784) is still in git history: it was rotated and is no longer accepted.
- JWT claims: `sub` = userId, `username`, `gameId`, `tag`.
- **The actor's `playerId` is never sent by the client in the request body.** It is always extracted from the JWT via `ActorResolver` on the server side.
- BFF propagates the Bearer token as-is when calling internal services.

## Internal Communication Pattern

Internal service calls use `GenericRestInvoker` from `gwent-communication`:

```java
ServiceCallResponse<T> response = invoker.exchange(method, url, body, headers, okType);
if (response.isOk()) return response.ok();
throw errorMapper.toException(serviceName, url, response.httpStatus(), response.error());
```

Service URLs are configured in `application.yml` under `gwent.services.*` and injected via `@ConfigurationProperties` classes (e.g., `JugadorServiceConfig`, `AuthServiceConfig`).

## Error Handling Pattern

Every service must have a `GlobalExceptionHandler` (`@RestControllerAdvice`) that always returns `ErrorDTO` from `com.arimar.gwent.common.exception.ErrorDTO`. This is required for `GenericRestInvoker` (in gwent-communication) to correctly parse error responses from upstream services.

**Per layer:**
- **Internal services** (jugador-service, auth-service): handle domain exceptions → return `ErrorDTO` with the real HTTP status.
- **BFF**: catches `InternalService4xxErrorException` / `InternalService5xxErrorException` (thrown by `RemoteServiceErrorMapper`) → propagates the upstream `ErrorDTO` to the client. Also handles `BadRequestException` for validation errors.

Exception handlers location:
- `auth-service`: `com.arimar.gwent.authservice.exception.ApiExceptionHandler`
- `jugador-service`: `com.arimar.gwent.jugadorservice.exception.GlobalExceptionHandler`
- `ingame-service`: `com.arimar.gwent.ingameservice.exception.GlobalExceptionHandler`
- `ranking-service`: `com.arimar.gwent.rankingservice.exception.GlobalExceptionHandler`
- `solicitud-service`: `com.arimar.gwent.solicitudservice.exception.GlobalExceptionHandler`
- `bff-service`: `com.arimar.gwent.bff.exception.GlobalExceptionHandler`

## Adding New Functionality — Checklist

### If the feature lives entirely in one internal service (e.g., jugador-service)

1. **Entity / DB** — add or modify `@Entity` fields, let `ddl-auto: update` apply the schema change.
2. **Repository** — add query methods to the `JpaRepository` if needed.
3. **Service** — implement business logic; throw `ResponseStatusException` for domain errors (404, 409, etc.).
4. **DTOs** — create request/response DTOs in the `dto` package of that service.
5. **Controller** — add the endpoint; use `actorResolver.currentActor()` to identify the user; never accept the userId from the request body.
6. **Exception handler** — no extra work needed; `GlobalExceptionHandler` already covers `ResponseStatusException`, `DataIntegrityViolationException`, and `IllegalArgumentException`.

### If BFF needs to expose the feature publicly

7. **BFF DTO** — mirror the response DTO in `bff.dto.<domain>` (only the fields the client needs).
8. **ServiceClient** — add a method in the corresponding `*ServiceClient` using `GenericRestInvoker`:
   ```java
   ServiceCallResponse<MyDTO> response = invoker.exchange(method, url, body, Map.of(), okType);
   if (response.isOk()) return response.ok();
   throw errorMapper.toException(cfg.getName(), url, response.httpStatus(), response.error());
   ```
9. **Config** — add the new URL to the `*ServiceConfig` `@ConfigurationProperties` class and to `application.yml`.
10. **BFF Controller** — add the endpoint; delegate to the `*ServiceClient`; the `GlobalExceptionHandler` handles all errors automatically.
11. **SecurityConfig (bff-service)** — if the new endpoint must be public (no JWT), add it to `permitAll` matchers. Otherwise nothing to do — `/api/**` already requires authentication.

### Cross-cutting concerns

- **JWT identity**: always extract the actor from `actorResolver.currentActor()`. Never trust userId from the request body.
- **Auth forwarding**: `AuthForwardingInterceptor` (gwent-commons) propagates the Bearer token automatically to all outgoing calls. No manual header passing needed.
- **New service**: if adding a new microservice, it needs: `SecurityConfig` with `oauth2ResourceServer`, `ActorResolver`, `gwent.security.jwt.jwks-uri` in `application.yml`, and a `GlobalExceptionHandler`.

## Logging

- Live view of every service's log, merged and ordered by time: `scripts\logs.ps1` (filters: `-Servicio ingame,bff`, `-Nivel WARN`, `-Buscar <correlationId>`), the "Gwent MS - Logs" desktop shortcut, or `start.ps1 -Logs`. Files live in `%LOCALAPPDATA%\GwentMS\logs\<service>.log` and are recreated on each start.
- Every log line carries `[correlationId] [gameId#tag]` (MDC filled by `GwentLoggingAutoConfig` in gwent-security; pattern in each `application.yml` under `logging.pattern.level`). The id is generated by the first service that gets the request (the BFF), forwarded in `X-Correlation-Id` by the commons `RestClient`, and returned to the client. To follow a request across services: grep its correlationId in every log.
- `org.springframework.security` stays at INFO (DEBUG writes several lines per request). The per-card strength breakdown in `HabilidadService` is TRACE.
- `GenericRestInvokerImpl`: one INFO line per call (`HTTP POST url -> 200 (34 ms)`), 4xx WARN, 5xx and transport errors ERROR, with the upstream body.
- Never log passwords or tokens; mask emails (see `AuthService.enmascarar`).

## Known Issues / Gotchas

- `ranking-service` reads the `gw_jugador` table directly (read-only `@Immutable` entity) instead of calling `jugador-service`. Schema changes to `gw_jugador` can break it (DT-01).
- `ingame-service` game matches (partidas): `UNIDAD` and `CLIMA` cards are playable, plus `ESPECIAL` cards with `DECOY`, `CLIMA_LIMPIO`, `SCORCH`, `MARDROEME` or `CUERNO_DEL_COMANDANTE`. Card abilities and leader abilities are implemented (see `AbilityRules.md`). `ESCUDO_IMPENETRABLE` has no implementation and is rejected with 422; the current catalog has no card with it (DT-04 in `docs/deuda-tecnica.md`).
- Matches are created only through `solicitud-service` when a challenge is accepted (the BFF no longer exposes `POST /api/v1/partidas`). The player who accepts becomes J1. `CreatePartidaRequest` in `ingame-service` still takes both players' deck IDs in the body (DT-03).

- Card catalog: `ingame-service/src/main/resources/seed-data.sql` holds the project's own catalog (original names; 73 cards + 18 leaders). `LIDER_PICK_FOG/RAIN/FROST` find weather cards **by name** ('Niebla espesa', 'Lluvia acida', 'Tormenta de escarcha'); don't rename them without changing `LiderService`. The seed drops and recreates every table.
- Deck rules: card copies in a deck are validated against the player's collection, and the minimum number of unit cards is `gwent.mazos.min-unidades` in `ingame-service/application.yml` (currently **22**, the design value; every faction reaches 23-24 units without neutrals, DT-14).

## OpenAPI / Swagger

Available at `/swagger-ui/index.html` on each service that has `springdoc-openapi` configured (auth-service, bff-service, jugador-service, ingame-service, ranking-service, solicitud-service).
