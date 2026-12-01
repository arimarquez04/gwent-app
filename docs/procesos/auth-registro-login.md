# Registro y Login de Jugador

| | |
|---|---|
| **Versión** | 1.1 |
| **Fecha** | 2026-12-01 (1.0: 2026-11-02) |
| **Responsable** | Arielito |
| **Audiencia** | Desarrolladores, equipo de soporte |
| **Servicios involucrados** | `bff-service`, `auth-service`, `jugador-service` |
| **Tablas afectadas** | `gw_user`, `gw_jugador` |

---

## 1. Propósito y alcance

Este documento describe los procesos de **registro de cuenta nueva** y **login** de un jugador existente. Ambos son los únicos endpoints del sistema accesibles sin JWT previo.

**Qué cubre:**
- Validación del request en BFF.
- Creación del usuario en `auth-service` y emisión del JWT.
- Creación del perfil de jugador en `jugador-service` (solo en registro).
- Todos los escenarios de error en cada paso.

**Qué no cubre:**
- Cambio de contraseña (ver `auth-cambio-password.md` cuando esté disponible).
- Renovación de token (no implementada; el token expira y el usuario debe hacer login nuevamente).

---

## 2. Actores y sistemas

| Actor / Sistema | Rol |
|---|---|
| Cliente (Postman) | Envía el request al BFF. |
| `bff-service` (:8080) | Valida el request, orquesta las llamadas a `auth-service` y `jugador-service`. |
| `auth-service` (:8085) | Valida unicidad, persiste el usuario, firma el JWT RS256. |
| `jugador-service` (:8082) | Crea el perfil del jugador (solo en registro). |
| MySQL (`gw_user`) | Persiste la cuenta de autenticación. |
| MySQL (`gw_jugador`) | Persiste el perfil del jugador. |

---

## 3. Glosario local

| Término | Definición |
|---|---|
| `gameId` | Nombre de jugador en el juego (ej: `Duelista`). Debe tener entre 3 y 15 caracteres alfanuméricos. |
| `tag` | Identificador numérico de 4 dígitos que diferencia jugadores con igual `gameId` (ej: `1234`). La combinación `gameId#tag` debe ser única. |
| `identifier` | Campo del login que acepta cualquiera de: email, `gameId#tag` o `username`. |
| JWT (*JSON Web Token*) | Token firmado RS256 que acredita la identidad del usuario en todas las llamadas subsiguientes. |
| TTL | *Time to Live* — tiempo de vida del JWT: **900 segundos (15 minutos)**. Configurado en `auth-service/src/main/resources/application.yml` → `gwent.jwt.ttl-seconds`. |

---

## 4. Entradas y salidas

### 4.1 Registro — Entrada

**Endpoint:** `POST /api/v1/auth/register`
**Autenticación:** ninguna (endpoint público).
**Content-Type:** `application/json`

```json
{
  "username": "DuelistaDelNorte",
  "password": "contraseña123",
  "email": "duelista@ejemplo.com",
  "gameId": "Duelista",
  "tag": "1234"
}
```

**Reglas de validación** (aplicadas por BFF con `@Valid` + `BindingResult` sobre `RegisterRequest` [commons]):

| # | Campo | Regla | Error si falla |
|---|---|---|---|
| R1 | `username` | `@NotBlank`, `@Size(min=3, max=20)` | 400 |
| R2 | `password` | `@NotBlank`, `@Size(min=8)` | 400 |
| R3 | `email` | `@NotBlank`, `@Email` | 400 |
| R4 | `gameId` | `@NotBlank`, `@Pattern` (3–15 chars alfanumérico) | 400 |
| R5 | `tag` | `@NotBlank`, `@Pattern` (exactamente 4 dígitos) | 400 |

Fuente: `gwent-contracts/RegisterRequest.java` [commons].

### 4.2 Registro — Salida exitosa

**HTTP 201 Created**

```json
{
  "serviceOrigin": "bff-service",
  "status": 201,
  "data": {
    "accessToken": "<JWT RS256>",
    "tokenType": "Bearer",
    "expiresIn": 900
  }
}
```

---

### 4.3 Login — Entrada

**Endpoint:** `POST /api/v1/auth/login`
**Autenticación:** ninguna (endpoint público).

```json
{
  "identifier": "Duelista#1234",
  "password": "contraseña123"
}
```

El campo `identifier` acepta tres formatos (la lógica de detección está en `AuthService.findByIdentifier()`, `auth-service`):

| Formato | Ejemplo | Detección |
|---|---|---|
| Email | `duelista@ejemplo.com` | Contiene `@` |
| `gameId#tag` | `Duelista#1234` | Contiene `#` |
| Username | `DuelistaDelNorte` | Ninguno de los anteriores |

**Reglas de validación** (sobre `LoginRequest` [commons]):

| # | Campo | Regla |
|---|---|---|
| L1 | `identifier` | `@NotBlank` |
| L2 | `password` | `@NotBlank` |

### 4.4 Login — Salida exitosa

**HTTP 200 OK** (hasta el 2026-11-30 respondía 202 con `status: 201` en el body, DT-06)

```json
{
  "serviceOrigin": "bff-service",
  "status": 200,
  "data": {
    "accessToken": "<JWT RS256>",
    "tokenType": "Bearer",
    "expiresIn": 900
  }
}
```

---

## 5. Flujo paso a paso — Registro

```mermaid
sequenceDiagram
    participant C as Cliente (Postman)
    participant BFF as bff-service<br/>AuthControllerImpl
    participant ASC as AuthServiceClient<br/>(bff-service)
    participant AUTH as auth-service<br/>AuthService
    participant DB_U as MySQL<br/>gw_user
    participant JSC as JugadorServiceClient<br/>(bff-service)
    participant JUG as jugador-service<br/>JugadorService
    participant DB_J as MySQL<br/>gw_jugador

    C->>BFF: POST /api/v1/auth/register<br/>{username, password, email, gameId, tag}

    BFF->>BFF: @Valid + BindingResult<br/>(R1–R5)
    alt Validación falla
        BFF-->>C: 400 — ErrorDTO (campos inválidos)
    end

    BFF->>ASC: register(RegisterRequest)
    ASC->>AUTH: POST http://localhost:8085/auth/v1/register<br/>(vía GenericRestInvoker [commons])

    AUTH->>DB_U: existsByUsername(username)
    alt username ya existe
        AUTH-->>ASC: 409 — ErrorDTO "username already exists"
        ASC-->>BFF: lanza InternalService4xxErrorException
        BFF-->>C: 409 — ErrorDTO propagado
    end

    AUTH->>DB_U: existsByEmail(email)
    alt email ya existe
        AUTH-->>ASC: 409 — ErrorDTO "email already exists"
        ASC-->>BFF: lanza InternalService4xxErrorException
        BFF-->>C: 409 — ErrorDTO propagado
    end

    AUTH->>DB_U: existsByGameIdAndTag(gameId, tag)
    alt gameId#tag ya existe
        AUTH-->>ASC: 409 — ErrorDTO "gameId#tag already exists"
        ASC-->>BFF: lanza InternalService4xxErrorException
        BFF-->>C: 409 — ErrorDTO propagado
    end

    AUTH->>DB_U: save(UserEntity)<br/>UUID generado en @PrePersist<br/>password hasheada con BCrypt
    AUTH->>AUTH: jwtService.issueToken(user)<br/>RS256, TTL 900s
    AUTH-->>ASC: 201 — GenericResponseDTO<TokenResponse>
    ASC-->>BFF: TokenResponse (accessToken, expiresIn)

    Note over BFF,JSC: Con el nuevo JWT, el BFF crea el perfil<br/>en jugador-service usando ese token explícitamente
    BFF->>JSC: createProfile(username, accessToken)
    JSC->>JUG: POST http://localhost:8082/api/v1/players<br/>Authorization: Bearer <nuevoJWT>

    JUG->>DB_J: save(JugadorEntity)<br/>userId=sub del JWT, apodo=username
    JUG-->>JSC: 201 — PlayerProfileDTO
    JSC-->>BFF: OK

    BFF-->>C: 201 — GenericResponseDTO<TokenResponse>
```

**Punto clave — propagación del token en registro:**
En registro, el request entrante al BFF no tiene JWT (es público). Por lo tanto, `AuthForwardingInterceptor` [commons] no tiene nada que propagar al llamar a `jugador-service`. El BFF resuelve esto pasando el recién emitido `accessToken` explícitamente a `JugadorServiceClient.createProfile(username, accessToken)`.
Fuente: `bff-service/...controller/AuthControllerImpl.java`, método `register()`.

---

## 6. Flujo paso a paso — Login

```mermaid
sequenceDiagram
    participant C as Cliente (Postman)
    participant BFF as bff-service<br/>AuthControllerImpl
    participant ASC as AuthServiceClient<br/>(bff-service)
    participant AUTH as auth-service<br/>AuthService
    participant DB_U as MySQL<br/>gw_user

    C->>BFF: POST /api/v1/auth/login<br/>{identifier, password}

    BFF->>BFF: @Valid + BindingResult (L1–L2)
    alt Validación falla
        BFF-->>C: 400 — ErrorDTO
    end

    BFF->>ASC: login(LoginRequest)
    ASC->>AUTH: POST http://localhost:8085/auth/v1/login

    AUTH->>AUTH: findByIdentifier(identifier)
    Note right of AUTH: Si contiene "@" → findByEmail<br/>Si contiene "#" → findByGameIdAndTag<br/>Si ninguno → findByUsername

    alt Usuario no encontrado
        AUTH-->>ASC: 401 — ErrorDTO "invalid credentials"
        ASC-->>BFF: lanza InternalService4xxErrorException
        BFF-->>C: 401 — ErrorDTO propagado
    end

    AUTH->>AUTH: encoder.matches(password, hash)
    alt Password incorrecta
        AUTH-->>ASC: 401 — ErrorDTO "invalid credentials"
        ASC-->>BFF: lanza InternalService4xxErrorException
        BFF-->>C: 401 — ErrorDTO propagado
    end

    AUTH->>AUTH: jwtService.issueToken(user)<br/>RS256, TTL 900s
    AUTH-->>ASC: 200 — GenericResponseDTO<TokenResponse>
    ASC-->>BFF: TokenResponse

    BFF-->>C: 200 — GenericResponseDTO<TokenResponse>
```

---

## 7. Estructura del JWT emitido

El JWT está firmado con RS256. Claims incluidos:

| Claim | Valor | Fuente |
|---|---|---|
| `sub` (`JwtClaimNames.SUBJECT`) | UUID del usuario (`UserEntity.userId`) | `auth-service/JwtService` |
| `userId` (`JwtClaimNames.USER_ID`) | UUID del usuario | `auth-service/JwtService` |
| `username` (`JwtClaimNames.USERNAME`) | Username registrado | `auth-service/JwtService` |
| `gameId` (`JwtClaimNames.GAME_ID`) | gameId registrado | `auth-service/JwtService` |
| `tag` (`JwtClaimNames.TAG`) | tag registrado | `auth-service/JwtService` |
| `iss` | `"gwent-auth"` | `auth-service/application.yml` → `gwent.jwt.issuer` |
| `aud` | `"gwent-bff"` | `auth-service/application.yml` → `gwent.jwt.audience` |
| `exp` | `now + 900s` | `auth-service/application.yml` → `gwent.jwt.ttl-seconds` |

Las constantes de nombres de claims vienen de `JwtClaimNames` [commons] (`gwent-contracts`). Los `ActorResolver` de cada servicio las usan para extraer el `Actor` del `SecurityContext`.

### Clave de firma

| Regla | Detalle | Fuente |
|---|---|---|
| R-K1 | El par RSA **no está en el repositorio**. Vive en `%LOCALAPPDATA%\GwentMS\keys\private.pem` y `public.pem` (PKCS#8 y X.509). La carpeta se cambia con la variable de entorno `GWENT_JWT_KEYS_DIR`. | `auth-service/application.yml` → `gwent.jwt.keys-dir` |
| R-K2 | Si no existe **ninguna** de las dos claves, auth-service genera un par RSA 2048 nuevo al arrancar y lo avisa con un WARN. Si existe **solo una**, no arranca: generar la otra daría un par que no coincide. | `JwtService.prepararClaves()`, `gwent.jwt.generate-if-missing` |
| R-K3 | El header `kid` es la huella RFC 7638 de la clave pública (antes era fijo, `gwent-auth-key`). | `JwtService.huella()` |
| R-K4 | Los demás servicios validan con el JWKS (`GET /.well-known/jwks.json`). Lo cachean y lo vuelven a bajar cuando llega un `kid` desconocido, así que una rotación no requiere reiniciarlos. | `GwentJwtDecoderAutoConfig` [commons] |
| R-K5 | Los tests de auth-service usan su propio par en `target/test-jwt-keys`. | `AuthServiceApplicationTests` |

**Rotar la clave:** cerrar auth-service, borrar los dos archivos y volver a abrirlo. Los tokens emitidos con la clave anterior dejan de valer (401). El frontend cierra la sesión y pide volver a iniciarla; el servidor MCP se vuelve a loguear solo.

**Historia:** hasta el 2026-12-01 el par estaba versionado en `auth-service/src/main/resources/keys/`. Se rotó y ese par ya no se acepta, pero sigue en el historial de git (DT-22).

---

## 8. Escenarios de error

| # | Causa | Origen | HTTP | `ErrorDTO.message` | ¿Reintentable? | Quién actúa | Recuperación |
|---|---|---|:---:|---|:---:|---|---|
| E1 | Campo vacío o inválido en el request | BFF (`@Valid`) | 400 | Mensaje por campo del `BindingResult` | Sí | Cliente | Corregir el campo y reintentar. |
| E2 | `username` duplicado | `auth-service` | 409 | `"username already exists"` | Sí | Cliente | Elegir otro username. |
| E3 | `email` duplicado | `auth-service` | 409 | `"email already exists"` | Sí | Cliente | Usar otro email o hacer login. |
| E4 | `gameId#tag` duplicado | `auth-service` | 409 | `"gameId#tag already exists"` | Sí | Cliente | Cambiar `gameId` o `tag`. |
| E5 | Usuario no encontrado en login | `auth-service` | 401 | `"Credenciales invalidas"` | Sí | Cliente | Verificar el `identifier`. |
| E6 | Password incorrecta en login | `auth-service` | 401 | `"Credenciales invalidas"` | Sí | Cliente | Reingresarla correctamente. |
| E7 | `jugador-service` no disponible al registrar | `bff-service` (fallo de transporte) | 502 | Error de comunicación | Sí (después de que el servicio vuelva) | Soporte | El usuario quedó creado en `gw_user` pero **sin perfil en `gw_jugador`**. Ver nota §9. |
| E8 | Error interno en `auth-service` | `auth-service` | 500 | `"Internal server error"` | No inmediatamente | Soporte | Revisar logs de `auth-service`. |

**Nota sobre E7 (registro parcial):** Si `auth-service` responde 201 pero `jugador-service` falla, el usuario tiene cuenta pero no perfil de jugador. Al intentar usar el sistema verá errores 404 en cualquier endpoint de `jugador-service`. No hay rollback automático. La resolución es manual: crear el perfil directamente via `POST /api/v1/players` con el JWT del usuario afectado, o eliminar el registro de `gw_user` y pedirle que se registre de nuevo.
Fuente: ausencia de `@Transactional` o lógica de compensación en `bff-service/AuthControllerImpl.register()`.

---

## 9. Valores por defecto y límites

| Parámetro | Valor | Fuente |
|---|---|---|
| TTL del JWT | 900 segundos (15 minutos) | `auth-service/application.yml` → `gwent.jwt.ttl-seconds` |
| Issuer del JWT | `"gwent-auth"` | `auth-service/application.yml` → `gwent.jwt.issuer` |
| Audience del JWT | `"gwent-bff"` | `auth-service/application.yml` → `gwent.jwt.audience` |
| Clave de firma | RSA 2048, en `%LOCALAPPDATA%\GwentMS\keys` (o `GWENT_JWT_KEYS_DIR`); se genera si no existe | `auth-service/application.yml` → `gwent.jwt.keys-dir`, `generate-if-missing` |
| Longitud mínima de `username` | 3 caracteres | `RegisterRequest` [commons] |
| Longitud máxima de `username` | 20 caracteres | `RegisterRequest` [commons] |
| Longitud mínima de `password` | 8 caracteres | `RegisterRequest` [commons] |
| Longitud de `tag` | Exactamente 4 dígitos | `RegisterRequest` [commons] |
| Longitud de `gameId` | 3–15 caracteres alfanuméricos | `RegisterRequest` [commons] |
| Nivel inicial del jugador | 1 | `JugadorEntity` → campo `nivel` (default DB) |
| Estadísticas iniciales | victorias=0, derrotas=0, empates=0 | `JugadorEntity` (valores por defecto de JPA) |
| Hash de password | BCrypt | `auth-service/.../config/security/PasswordConfig.java` → `BCryptPasswordEncoder` |

---

## 10. Deuda técnica y pendientes

Los ítems de deuda asociados a este proceso están centralizados en [docs/deuda-tecnica.md](../deuda-tecnica.md):

| ID | Descripción breve |
|---|---|
| [DT-06](../deuda-tecnica.md#dt-06) | ~~Login devuelve HTTP 202 pero el body tiene `status: 201`~~ (resuelto) |
| [DT-07](../deuda-tecnica.md#dt-07) | ~~Métodos sin invoker en `AuthServiceClient` (código muerto)~~ (resuelto) |
| [DT-08](../deuda-tecnica.md#dt-08) | ~~`AuthService` en `bff-service` es una clase vacía sin rol~~ (resuelto) |
| [DT-09](../deuda-tecnica.md#dt-09) | Registro sin rollback: si `jugador-service` falla, el usuario queda sin perfil |
| [DT-22](../deuda-tecnica.md#dt-22) | ~~La clave privada que firma los JWT estaba versionada en git~~ (rotada; queda en el historial) |

**Pendiente de confirmar:**
- **P1:** Comportamiento al intentar login con un usuario que tiene cuenta en `gw_user` pero no tiene perfil en `gw_jugador` (inconsistencia DT-09): ¿el sistema devuelve un error útil o uno confuso para soporte?
