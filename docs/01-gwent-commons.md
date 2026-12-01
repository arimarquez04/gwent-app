# 01 — gwent-commons: Librería Compartida

| | |
|---|---|
| **Versión** | 1.1 |
| **Fecha** | 2026-12-01 (1.0: 2026-11-02) |
| **Responsable** | Arielito |
| **Audiencia** | Desarrolladores que consumen o modifican la librería; equipo de soporte |
| **Versión de commons documentada** | `0.13.1` (historial en §8) |
| **Repositorio** | [arimarquez04/gwent-commons](https://github.com/arimarquez04/gwent-commons) (se clona aparte de este repo) |

---

## 1. Qué es

`gwent-commons` es una librería Maven multi-módulo que centraliza el código transversal compartido entre todos los microservicios de Gwent MS. Su objetivo es evitar duplicación de DTOs, contratos de API, lógica de autenticación y comunicación inter-servicio.

**No es un microservicio**: no corre como proceso independiente, no tiene endpoints propios y no se despliega. Es un JAR (o conjunto de JARs) que se declara como dependencia en el `pom.xml` de cada servicio y queda embebido en su empaquetado final.

**Cómo se publica:** se instala en el repositorio Maven local (`~/.m2`) mediante `mvn install` desde la carpeta donde se clonó gwent-commons. Los servicios la consumen desde ahí. No está publicada en un repositorio remoto (Maven Central, Nexus, etc.).

---

## 2. Módulos de gwent-commons

La librería está organizada en 5 módulos JAR independientes, todos bajo `com.arimar.gwent` versión `0.13.1`.

```
gwent-commons (pom raíz)
├── gwent-common          → DTOs de respuesta, excepciones, serializadores
├── gwent-contracts       → Contratos de autenticación, claims JWT
├── gwent-domain          → Entidades JPA compartidas
├── gwent-security        → Auto-config JWT, record Actor
└── gwent-communication   → Cliente HTTP genérico, interceptor de auth, mapeo de errores
```

### Dependencias internas entre módulos

```mermaid
flowchart LR
    gc["gwent-common"]
    gct["gwent-contracts"]
    gd["gwent-domain"]
    gs["gwent-security"]
    gcom["gwent-communication"]

    gcom --> gc
    gcom --> gct
    gcom --> gd

    style gc fill:#d4edda
    style gct fill:#d4edda
    style gd fill:#d4edda
    style gs fill:#cce5ff
    style gcom fill:#fff3cd
```

- `gwent-common`, `gwent-contracts` y `gwent-domain` son módulos base: no dependen de ningún otro módulo interno.
- `gwent-security` es independiente de los demás módulos de commons.
- `gwent-communication` es el módulo más alto en la jerarquía: depende de `gwent-common`, `gwent-contracts` y `gwent-domain`.

---

## 3. Detalle de cada módulo

### 3.1 gwent-common

**Propósito:** Tipos de uso universal: el envoltorio de respuesta que todos los servicios devuelven, las excepciones que representan errores de servicios remotos, y los serializadores Jackson para tipos no triviales.

| Clase | Package | Qué es | Cómo se usa en Gwent MS |
|---|---|---|---|
| `GenericResponseDTO<T>` | `common.response` | Envoltorio genérico de respuesta. Campos: `serviceOrigin`, `status` (Integer), `data` (T). Lombok `@Data @Builder`. | Tipo de retorno de **todos** los controllers y clientes internos. Es la única versión a usar (hay una segunda en `common.utils.response`, obsoleta). |
| `ErrorDTO` | `common.exception` | DTO de error estándar. Campos: `serviceOrigin`, `status` (HttpStatusCode), `path`, `message`, `type`, `body`. | Devuelto por todos los `GlobalExceptionHandler`. Parseado por `GenericRestInvokerImpl` al recibir errores 4xx/5xx remotos. |
| `InternalService4xxErrorException` | `common.exception` | Excepción lanzada cuando un servicio interno responde 4xx. Contiene el `ErrorDTO` original. | Lanzada por `RemoteServiceErrorMapperImpl`. Capturada por los `GlobalExceptionHandler` del BFF para propagar el error original al cliente. |
| `InternalService5xxErrorException` | `common.exception` | Igual que la anterior pero para respuestas 5xx. | Ídem. El BFF la convierte en HTTP 502. |
| `RemoteServiceCommunicationException` | `common.exception` | Excepción para errores de transporte (timeout, conexión rechazada). | Lanzada por `GenericRestInvokerImpl` cuando no llega ninguna respuesta HTTP. |
| `BadRequestException` | `common.utils.exception` | Excepción de validación con `BindingResult` adjunto. | Lanzada en controllers del BFF cuando falla `@Valid`. Capturada por `GlobalExceptionHandler` para devolver mensajes de campo detallados. |
| `HttpStatusCodeSerializer` | `common.exception.jackson` | `JsonSerializer<HttpStatusCode>` que serializa el código HTTP como entero (ej: `401`). | Anotado en `ErrorDTO.status` con `@JsonSerialize`. Necesario porque `HttpStatusCode` no tiene serialización JSON nativa en Spring. |
| `HttpStatusCodeDeserializer` | `common.exception.jackson` | `JsonDeserializer<HttpStatusCode>` que reconstruye `HttpStatusCode` desde un entero. | Anotado en `ErrorDTO.status` con `@JsonDeserialize`. Permite que `GenericRestInvokerImpl` parsee el `ErrorDTO` recibido de otro servicio. |

**Nota:** Existe `com.arimar.gwent.common.utils.response.GenericResponseDTO` (versión sin Lombok). Está deprecada; no usar.

---

### 3.2 gwent-contracts

**Propósito:** Contratos de la API de autenticación (DTOs de request y response) y constantes de claims JWT. Son los tipos que el BFF y `auth-service` comparten para hablar el mismo idioma.

| Clase | Package | Qué es | Cómo se usa en Gwent MS |
|---|---|---|---|
| `RegisterRequest` | `contracts.auth.request` | Request de registro. Campos con validaciones Jakarta: `username` (3–20 chars), `password` (min 8), `email`, `gameId` (3–15, regex alfanumérico), `tag` (exactamente 4 dígitos). | Recibido en `bff-service` → `AuthControllerImpl.register()`. Enviado a `auth-service`. |
| `LoginRequest` | `contracts.auth.request` | Request de login. Campos: `identifier` (email / gameId#tag / username), `password`. Ambos `@NotBlank`. | Recibido en `bff-service` → `AuthControllerImpl.login()`. Enviado a `auth-service`. |
| `TokenResponse` | `contracts.auth.response` | Respuesta de autenticación. Campos: `accessToken`, `tokenType` (default "Bearer"), `expiresIn`. | Devuelto por `auth-service` y propagado al cliente por el BFF. |
| `RegisterResponse` | `contracts.auth.response` | Respuesta de registro. Campos: `playerId` (Long), `gameId`, `tag`. | Devuelto por `auth-service` tras crear el usuario. |
| `JwtClaimNames` | `contracts.auth.claims` | Constantes de los nombres de claims del JWT: `USER_ID="userId"`, `USERNAME="username"`, `GAME_ID="gameId"`, `TAG="tag"`, `SUBJECT="sub"`, `ISSUER`, `AUDIENCE`, etc. | Usadas en `ActorResolver` de cada servicio para extraer los valores correctos del JWT validado. |
| `PlayerPublicResponse` | `contracts.player.response` | Clase vacía, pendiente de implementar. | No usada aún. |

---

### 3.3 gwent-domain

**Propósito:** Entidades JPA (objetos de dominio persistidos en base de datos) que se comparten entre servicios. Actualmente solo contiene la entidad de usuario de autenticación.

| Clase | Package | Qué es | Cómo se usa en Gwent MS |
|---|---|---|---|
| `UserEntity` | `domain.user` | Entidad JPA para la tabla `gw_user`. Campos: `userId` (UUID, PK, generado en `@PrePersist`), `username`, `password`, `email`, `gameId`, `tag` (columna `user_tag`), `createdAt`. | Usada **exclusivamente** por `auth-service` en su `UserRepository`. Ningún otro servicio depende de ella. |

> **Nota de diseño:** Los demás servicios definen sus entidades localmente (`JugadorEntity` en `jugador-service`, `CartaCatalogo` en `ingame-service`, etc.) y no las comparten por commons. Esto es consistente: solo `UserEntity` vive en commons porque `auth-service` necesita acceder al mismo esquema de usuario que podría querer reutilizarse.

---

### 3.4 gwent-security

**Propósito:** Auto-configuración de validación JWT, la abstracción de identidad del usuario autenticado y (desde 0.13.1) el contexto de log de cada pedido. Cualquier servicio que declare esta dependencia obtiene automáticamente un `JwtDecoder` configurado, sin copiar claves PEM ni escribir configuración de Spring Security.

| Clase | Package | Tipo | Qué es y cómo funciona |
|---|---|---|---|
| `Actor` | `security.actor` | Record (Lombok `@Data @Builder`) | Representa al jugador autenticado. Campos: `userId` (UUID), `gameId`, `username`, `tag`. Es el tipo que devuelve `ActorResolver.currentActor()` en cada servicio. |
| `GwentJwtProperties` | `security.jwt` | Record `@ConfigurationProperties("gwent.security.jwt")` | Lee `gwent.security.jwt.jwks-uri` del `application.yml` del servicio. |
| `GwentJwtDecoderAutoConfig` | `security.jwt` | `@AutoConfiguration` | Registra un bean `JwtDecoder` configurado con `NimbusJwtDecoder.withJwkSetUri(...)`. Se activa solo si `gwent.security.jwt.jwks-uri` está definido. Usa `@ConditionalOnMissingBean` para permitir override. |
| `LogContext` | `security.logging` | Constantes | Nombres compartidos: header `X-Correlation-Id`, claves del MDC `correlationId` y `user`. |
| `CorrelationIdFilter` | `security.logging` | Filtro servlet (`OncePerRequestFilter`) | Antes que todo: toma el `X-Correlation-Id` del pedido (si es válido, `[A-Za-z0-9-]{1,64}`) o genera uno de 12 caracteres, lo pone en el MDC y lo devuelve en la respuesta. Lo limpia al terminar. |
| `UserMdcFilter` | `security.logging` | Filtro servlet | Después de Spring Security: pone en el MDC el `gameId#tag` del JWT (o el comienzo del `sub`). Sin token no agrega nada. |
| `GwentLoggingAutoConfig` | `security.logging` | `@AutoConfiguration` (solo aplicaciones web servlet) | Registra los dos filtros: el de correlación con `HIGHEST_PRECEDENCE` y el de usuario en `SecurityProperties.DEFAULT_FILTER_ORDER + 1`. Cada servicio muestra esos valores con `logging.pattern.level: "%5p [%X{correlationId:-}] [%X{user:-}]"`. |

**Cómo se activa:** está registrada en `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`. Spring Boot la descubre automáticamente al arrancar cualquier servicio que tenga `gwent-security` en el classpath y la propiedad `gwent.security.jwt.jwks-uri` configurada.

**`ActorResolver`** (clase que vive en cada servicio, no en commons): cada microservicio implementa su propio `ActorResolver` que extrae los claims del `SecurityContextHolder` usando `JwtClaimNames` [commons] y construye un `Actor`. El código es idéntico en todos los servicios pero no fue centralizado en commons.

---

### 3.5 gwent-communication

**Propósito:** Todo lo necesario para que un servicio llame a otro servicio interno de forma consistente: cliente HTTP genérico con logging, propagación automática del token JWT y conversión de errores remotos en excepciones locales tipadas.

| Clase / Interface | Package | Tipo | Qué es y cómo funciona |
|---|---|---|---|
| `GenericRestInvoker` | `communication.invoker` | Interface | Contrato del cliente HTTP interno. Método: `exchange(HttpMethod, url, body, headers, okType) → ServiceCallResponse<T>`. |
| `GenericRestInvokerImpl` | `communication.invoker` | Implementación (`@Slf4j`) | Implementa `exchange()`. Loguea cada llamada saliente, ejecuta el request con `RestClient`, y según el status devuelve `ServiceCallResponse.ok` (2xx) o `ServiceCallResponse.error` (4xx/5xx). Intenta parsear el error como `GenericResponseDTO<ErrorDTO>` o como `ErrorDTO` directo (cuerpo máximo logueado: 3000 chars). |
| `ServiceCallResponse<T>` | `communication.invoker` | Record | Encapsula el resultado de una llamada remota. Campos: `httpStatus`, `ok` (GenericResponseDTO<T>), `error` (ErrorDTO). `isOk()` retorna `true` si no hay `error` y el status es 2xx (desde 0.13.0; antes era `ok != null`, y un 204 contaba como error). `ok()` puede ser null en un 204. |
| `RemoteServiceErrorMapper` | `communication.error` | Interface | Convierte un `ErrorDTO` + `HttpStatusCode` en una excepción local (`InternalService4xxErrorException`, `InternalService5xxErrorException` o `RemoteServiceCommunicationException`). |
| `RemoteServiceErrorMapperImpl` | `communication.error` | Implementación (final) | Implementa el mapeo: 4xx → `InternalService4xxErrorException`, 5xx → `InternalService5xxErrorException`, otros → `RemoteServiceCommunicationException`. |
| `AuthForwardingInterceptor` | `communication.security` | `ClientHttpRequestInterceptor` | Intercepta cada request saliente del `RestClient`. Si el request entrante tiene header `Authorization`, lo copia al saliente (si este no lo tiene ya). Garantiza que el JWT del usuario llegue a todos los servicios internos sin que el código de negocio lo gestione. |
| `CorrelationIdForwardingInterceptor` | `communication.security` | `ClientHttpRequestInterceptor` | Desde 0.13.1: agrega a cada request saliente el `X-Correlation-Id` del MDC (si no viene ya). Así el mismo id aparece en los logs de todos los servicios que tocó un pedido. |
| `CommonsCommunicationAutoConfig` | `communication.config` | `@AutoConfiguration` | Registra los beans anteriores con `@ConditionalOnMissingBean`; el `RestClient` lleva los dos interceptores (token y correlationId). Se activa automáticamente en cualquier servicio con `gwent-communication` en el classpath. |

**Cómo se activa:** registrada en `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`. No requiere ninguna declaración en el código del servicio consumidor. (Hasta 0.13.0 el archivo estaba en otra ruta y Spring no lo descubría: los servicios la importaban a mano con `@ImportAutoConfiguration`. **Ya no hay que hacerlo**; un test de la librería verifica que se descubra.)

**Logs del invoker (desde 0.13.1):** una línea por llamada, `HTTP POST url -> 200 (34 ms)` en INFO; 4xx en WARN y 5xx o sin respuesta en ERROR, con el cuerpo del error. El inicio de la llamada va en DEBUG.

**Patrón de uso en los `*ServiceClient`** de cada servicio:

```java
// Fuente: bff-service/src/main/java/com/arimar/gwent/bff/client/JugadorServiceClient.java (ejemplo representativo)
ServiceCallResponse<PlayerProfileDTO> response =
    invoker.exchange(HttpMethod.GET, cfg.getPlayersMeUrl(), null, Map.of(),
        new ParameterizedTypeReference<GenericResponseDTO<PlayerProfileDTO>>() {});

if (response.isOk()) return response.ok().getData();
throw errorMapper.toException(cfg.getName(), cfg.getPlayersMeUrl(),
    response.httpStatus(), response.error());
```

---

## 4. Matriz de consumo por servicio

| Módulo commons | auth-service | bff-service | jugador-service | ingame-service | ranking-service | solicitud-service |
|---|:---:|:---:|:---:|:---:|:---:|:---:|
| `gwent-common` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `gwent-contracts` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `gwent-domain` | ✓ | — | — | — | — | — |
| `gwent-security` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `gwent-communication` | — | ✓ | ✓ | ✓ | ✓ | ✓ |

**`auth-service` y `gwent-security`:** lo declara por los filtros de log (correlationId). No usa la validación de JWTs: `auth-service` no valida tokens ajenos, los *firma*, y como no define `gwent.security.jwt.jwks-uri`, `GwentJwtDecoderAutoConfig` no se activa. Todos sus endpoints son `permitAll`.

**Por qué `auth-service` no usa `gwent-communication`:** es el único servicio que no llama a ningún otro servicio interno.

---

## 5. Auto-configuraciones activas

| Auto-config | Módulo | Se activa cuando | Beans que registra |
|---|---|---|---|
| `GwentJwtDecoderAutoConfig` | `gwent-security` | `gwent.security.jwt.jwks-uri` está definido en `application.yml` | `JwtDecoder` (NimbusJwtDecoder con JWKS dinámico) |
| `CommonsCommunicationAutoConfig` | `gwent-communication` | Siempre que el módulo esté en el classpath | `AuthForwardingInterceptor`, `CorrelationIdForwardingInterceptor`, `RestClient`, `GenericRestInvoker`, `RemoteServiceErrorMapper` |
| `GwentLoggingAutoConfig` | `gwent-security` | Aplicación web servlet | `FilterRegistrationBean` de `CorrelationIdFilter` y de `UserMdcFilter` |

Todas usan `@ConditionalOnMissingBean`: si un servicio necesita comportamiento diferente, puede declarar su propio bean con el mismo tipo y la auto-config lo respeta.

---

## 6. Flujo completo de una llamada inter-servicio

*Responde: ¿qué pasa internamente cuando el BFF llama a jugador-service?*

```mermaid
sequenceDiagram
    participant Cliente as Cliente (Postman)
    participant BFF as bff-service
    participant AFI as AuthForwardingInterceptor [commons]
    participant GRI as GenericRestInvokerImpl [commons]
    participant JS as jugador-service
    participant RSEM as RemoteServiceErrorMapper [commons]

    Cliente->>BFF: GET /api/players/me\nAuthorization: Bearer <JWT>
    BFF->>BFF: ActorResolver extrae Actor del JWT
    BFF->>GRI: invoker.exchange(GET, /api/v1/players/me, ...)
    GRI->>AFI: (RestClient intercepta el request saliente)
    AFI->>AFI: Copia "Authorization: Bearer <JWT>" al request saliente
    GRI->>JS: GET /api/v1/players/me\nAuthorization: Bearer <JWT>
    JS->>JS: Valida JWT via GwentJwtDecoderAutoConfig
    JS->>JS: ActorResolver extrae Actor
    alt Éxito (2xx)
        JS-->>GRI: 200 OK — GenericResponseDTO<PlayerProfileDTO>
        GRI-->>BFF: ServiceCallResponse.ok
        BFF-->>Cliente: 200 OK — GenericResponseDTO<PlayerProfileDTO>
    else Error 4xx (ej: perfil no encontrado)
        JS-->>GRI: 404 — ErrorDTO
        GRI-->>BFF: ServiceCallResponse.error
        BFF->>RSEM: toException("jugador-service", url, 404, errorDTO)
        RSEM-->>BFF: lanza InternalService4xxErrorException
        BFF->>BFF: GlobalExceptionHandler captura y propaga ErrorDTO
        BFF-->>Cliente: 404 — ErrorDTO original de jugador-service
    end
```

---

## 7. Impacto de un cambio en gwent-commons

Como la librería se publica en el repositorio Maven local y los servicios la declaran con versión fija (`0.13.1`, propiedad `gwent.commons.version` del pom), **cualquier cambio requiere un proceso explícito**:

1. Modificar el código en `gwent-commons`.
2. Ejecutar `mvn install` en el proyecto `gwent-commons` para publicar el nuevo JAR en `~/.m2`.
3. Si se cambia la versión (ej: `0.13.0`), actualizar `gwent-commons.version` en el `pom.xml` de **cada** servicio afectado.
4. Recompilar y redeployar los servicios afectados.

### Matriz de impacto por módulo modificado

| Si se modifica... | Impacto | Servicios a redeployar |
|---|---|---|
| `gwent-common` (ej: campos de `ErrorDTO` o `GenericResponseDTO`) | **Alto** — afecta la serialización de todas las respuestas y el parsing de errores remotos. | Todos |
| `gwent-contracts` (ej: campos de `RegisterRequest`) | **Medio-Alto** — rompe el contrato entre BFF y auth-service. | `auth-service`, `bff-service` |
| `gwent-domain` (`UserEntity`) | **Bajo** — solo afecta `auth-service`. | `auth-service` |
| `gwent-security` (ej: campos de `Actor`, filtros de log) | **Medio** — afecta los `ActorResolver` y los logs de todos los servicios. | Todos (`auth-service` solo por los filtros de log) |
| `gwent-communication` (ej: lógica de `GenericRestInvokerImpl`) | **Medio** — cambia el comportamiento de todas las llamadas inter-servicio. | Todos excepto `auth-service` |

> **Recomendación para cambios breaking (rompen compatibilidad):** incrementar la versión minor (ej: `0.12.0` → `0.13.0`) y migrar los servicios uno a uno. Cambios incompatibles en `gwent-common` son los de mayor riesgo porque afectan a todos.

---

## 8. Historial de versiones

| Versión | Cambios | Qué cambia en los servicios |
|---|---|---|
| `0.12.0` | Versión documentada originalmente. | — |
| `0.13.0` | `ServiceCallResponse.isOk()` = sin `ErrorDTO` y status 2xx; `RemoteServiceCommunicationException` tolera `error == null` (DT-18). | Un 204 ya no se trata como error: se quitaron los parches locales de `JugadorServiceClient` (ingame) e `IngameServiceClient.deleteMazo()` (BFF). |
| `0.13.1` | El `AutoConfiguration.imports` de gwent-communication pasa a `META-INF/spring/` (se descubre solo). Contexto de log: `CorrelationIdFilter`, `UserMdcFilter`, `GwentLoggingAutoConfig` y `CorrelationIdForwardingInterceptor`. El invoker loguea una línea por llamada (4xx WARN, 5xx ERROR). | Se quitaron los `@ImportAutoConfiguration(CommonsCommunicationAutoConfig.class)`. Cada `application.yml` define `logging.pattern.level` con `[correlationId] [usuario]` y deja Spring Security en INFO. |
