# Ciclo de Desafío entre Jugadores (Solicitud)

| | |
|---|---|
| **Versión** | 1.0 |
| **Fecha** | 2026-11-02 |
| **Responsable** | Arielito |
| **Audiencia** | Desarrolladores, equipo de soporte |
| **Servicios involucrados** | `bff-service`, `solicitud-service`, `ingame-service`, `jugador-service` |
| **Tablas afectadas** | `gw_solicitud`, `gw_partida` (creada al aceptar) |

---

## 1. Propósito y alcance

Este documento describe el ciclo de vida completo de un **desafío entre jugadores**: desde que el jugador A reta al jugador B hasta que la partida queda creada (al aceptar) o la solicitud queda descartada (al rechazar o cancelar).

**Qué cubre:**
- Crear, aceptar, rechazar y cancelar solicitudes.
- Validaciones de negocio en cada transición.
- La orquestación con `ingame-service` al aceptar.
- La máquina de estados completa de `Solicitud`.

**Qué no cubre:**
- El ciclo de vida de la partida creada (ver [ingame-ciclo-partida.md](ingame-ciclo-partida.md)).
- Cómo se arma y activa un mazo (ver [ingame-mazos-y-cartas.md](ingame-mazos-y-cartas.md)).
- Consulta de historial de solicitudes no pendientes (no implementado; ver §10).

---

## 2. Actores y sistemas

| Actor / Sistema | Rol |
|---|---|
| **Jugador A (creador)** | Envía el desafío indicando su mazo. Solo él puede cancelarlo. |
| **Jugador B (oponente)** | Recibe el desafío. Solo él puede aceptarlo o rechazarlo. |
| `bff-service` (:8080) | Valida el JWT, delega a `solicitud-service` propagando el token. |
| `solicitud-service` (:8086) | Gestiona el ciclo de vida de la solicitud y orquesta la creación de la partida. |
| `ingame-service` (:8083) | Valida el estado del mazo y crea la partida al aceptarse el desafío. |
| `jugador-service` (:8082) | Confirma que el jugador oponente existe al crear la solicitud. |
| MySQL (`gw_solicitud`) | Persiste el ciclo de vida de la solicitud. |
| MySQL (`gw_partida`) | Recibe la partida creada por `ingame-service` al aceptar. |

---

## 3. Glosario local

| Término | Definición |
|---|---|
| **Creador (A)** | Jugador que inicia el desafío con `POST /api/v1/solicitudes`. |
| **Oponente (B)** | Jugador que recibe el desafío. Su `UUID` lo envía el creador en el body. |
| **Mazo activo** | Mazo con `estado = ACTIVO` en `ingame-service`. Condición necesaria para crear o aceptar una solicitud. Un jugador activa su mazo con `PATCH /api/v1/players/me/mazos/{id}/activate`. |
| **Partida** | Entidad creada en `ingame-service` cuando se acepta una solicitud. La solicitud guarda el `partidaId` resultante. |

---

## 4. Máquina de estados de Solicitud

```mermaid
stateDiagram-v2
    [*] --> PENDIENTE : POST /solicitudes\n(Creador A)

    PENDIENTE --> ACEPTADA : POST /{id}/aceptar\n(Oponente B)
    PENDIENTE --> RECHAZADA : POST /{id}/rechazar\n(Oponente B)
    PENDIENTE --> CANCELADA : POST /{id}/cancelar\n(Creador A)

    ACEPTADA --> [*] : (crea Partida en ingame-service)
    RECHAZADA --> [*]
    CANCELADA --> [*]
```

**Reglas de transición:**
- Solo una solicitud en estado `PENDIENTE` puede cambiar de estado. Los estados `ACEPTADA`, `RECHAZADA` y `CANCELADA` son **terminales** — no hay vuelta atrás.
- Solo el **oponente (B)** puede aceptar o rechazar. Solo el **creador (A)** puede cancelar. Intentar la acción contraria devuelve 403.
- Las consultas `GET /recibidas` y `GET /enviadas` devuelven **únicamente** solicitudes en estado `PENDIENTE`.

Fuente: `solicitud-service/.../service/SolicitudService.java` — `validatePendiente()`, `validateOponente()`, `cancelarSolicitud()`.

---

## 5. Entradas y salidas por operación

### 5.1 Crear solicitud

**Endpoint BFF:** `POST /api/v1/solicitudes`
**Autenticación:** JWT requerido (el `userId` del creador se extrae del token).

```json
{
  "oponenteId": "550e8400-e29b-41d4-a716-446655440000",
  "mazoId": 42
}
```

| # | Campo | Regla |
|---|---|---|
| CS-1 | `oponenteId` | `@NotNull`. No puede ser el mismo UUID que el del creador (400 "No puedes desafiarte a ti mismo"). |
| CS-2 | `oponenteId` | Debe existir como jugador en `jugador-service` (404 si no existe). |
| CS-3 | `mazoId` | `@NotNull`. El mazo debe tener `estado = ACTIVO` en `ingame-service` (422 si no). |

**Salida exitosa (HTTP 201):**
```json
{
  "serviceOrigin": "solicitud-service",
  "status": 201,
  "data": {
    "id": 7,
    "jugadorCreadorId": "aaaaaaaa-...",
    "jugadorOponenteId": "550e8400-...",
    "mazoCreadorId": 42,
    "mazoOponenteId": null,
    "estado": "PENDIENTE",
    "partidaId": null,
    "createdAt": "2026-11-02T14:30:00",
    "modifiedAt": "2026-11-02T14:30:00"
  }
}
```

---

### 5.2 Aceptar solicitud

**Endpoint BFF:** `POST /api/v1/solicitudes/{id}/aceptar`
**Autenticación:** JWT del oponente (B).

```json
{
  "mazoId": 17
}
```

| # | Campo | Regla |
|---|---|---|
| AS-1 | `mazoId` | `@NotNull`. El mazo debe tener `estado = ACTIVO` (422 si no). Debe pertenecer al oponente (la validación es implícita: `ingame-service` rechaza con 404/403 si el mazo no es del actor del JWT). |
| AS-2 | Actor del JWT | Debe coincidir con `jugadorOponenteId` de la solicitud (403 si no). |
| AS-3 | Estado solicitud | Debe ser `PENDIENTE` (409 si no). |

**Salida exitosa (HTTP 200):**
```json
{
  "serviceOrigin": "solicitud-service",
  "status": 200,
  "data": {
    "id": 7,
    "jugadorCreadorId": "aaaaaaaa-...",
    "jugadorOponenteId": "bbbbbbbb-...",
    "mazoCreadorId": 42,
    "mazoOponenteId": 17,
    "estado": "ACEPTADA",
    "partidaId": 99,
    "createdAt": "2026-11-02T14:30:00",
    "modifiedAt": "2026-11-02T14:35:00"
  }
}
```

---

### 5.3 Rechazar solicitud

**Endpoint BFF:** `POST /api/v1/solicitudes/{id}/rechazar`
**Body:** ninguno.

| # | Regla |
|---|---|
| RS-1 | Actor del JWT debe coincidir con `jugadorOponenteId` (403 si no). |
| RS-2 | Estado debe ser `PENDIENTE` (409 si no). |

---

### 5.4 Cancelar solicitud

**Endpoint BFF:** `POST /api/v1/solicitudes/{id}/cancelar`
**Body:** ninguno.

| # | Regla |
|---|---|
| CA-1 | Actor del JWT debe coincidir con `jugadorCreadorId` (403 si no). |
| CA-2 | Estado debe ser `PENDIENTE` (409 si no). |

---

## 6. Flujo paso a paso — Crear solicitud

```mermaid
sequenceDiagram
    participant A as Jugador A (Postman)
    participant BFF as bff-service
    participant SS as solicitud-service<br/>SolicitudService
    participant JS as jugador-service
    participant IS as ingame-service
    participant DB as MySQL gw_solicitud

    A->>BFF: POST /api/v1/solicitudes<br/>{oponenteId, mazoId}<br/>Authorization: Bearer JWT-A

    BFF->>SS: POST /solicitud/v1/solicitudes<br/>(AuthForwardingInterceptor propaga JWT-A)

    SS->>SS: Extrae creadorId del JWT (ActorResolver)
    SS->>SS: Valida creadorId != oponenteId [CS-1]

    SS->>JS: validarJugadorExiste(oponenteId)
    alt Oponente no existe
        JS-->>SS: 404
        SS-->>BFF: lanza InternalService4xxErrorException
        BFF-->>A: 404 — ErrorDTO
    end

    SS->>IS: GET /ingame/v1/players/me/mazos/{mazoId}<br/>(con JWT-A → /me = creador A)
    alt Mazo no encontrado o no pertenece al creador
        IS-->>SS: 404
        SS-->>BFF: lanza InternalService4xxErrorException
        BFF-->>A: 404 — ErrorDTO
    end
    alt Mazo no está ACTIVO
        SS-->>BFF: 422 "El mazo seleccionado no está activo"
        BFF-->>A: 422 — ErrorDTO
    end

    SS->>DB: save(Solicitud{estado=PENDIENTE, mazoOponenteId=null})
    SS-->>BFF: SolicitudDTO (PENDIENTE)
    BFF-->>A: 201 — SolicitudDTO
```

---

## 7. Flujo paso a paso — Aceptar solicitud

Este es el flujo más importante: coordina `solicitud-service` con `ingame-service` para crear la partida.

```mermaid
sequenceDiagram
    participant B as Jugador B (Postman)
    participant BFF as bff-service
    participant SS as solicitud-service<br/>SolicitudService
    participant IS as ingame-service
    participant DB_S as MySQL gw_solicitud
    participant DB_P as MySQL gw_partida

    B->>BFF: POST /api/v1/solicitudes/{id}/aceptar<br/>{mazoId: 17}<br/>Authorization: Bearer JWT-B

    BFF->>SS: POST /solicitud/v1/solicitudes/{id}/aceptar<br/>(AuthForwardingInterceptor propaga JWT-B)

    SS->>SS: Extrae oponenteId del JWT (= B)
    SS->>SS: findOrThrow(id) → carga Solicitud
    SS->>SS: validateOponente → jugadorOponenteId == B [AS-2]
    SS->>SS: validatePendiente → estado == PENDIENTE [AS-3]

    SS->>IS: GET /ingame/v1/players/me/mazos/{mazoId}<br/>(con JWT-B → /me = B)
    Note over SS,IS: Validación implícita: si el mazo no pertenece a B,<br/>ingame-service rechaza con 403/404
    alt Mazo de B no está ACTIVO
        SS-->>BFF: 422 "El mazo seleccionado no está activo"
        BFF-->>B: 422 — ErrorDTO
    end

    Note over SS,IS: Inversión de roles al crear la partida:<br/>B (quien acepta) = jugador 1 en ingame-service<br/>A (creador) = jugador 2 (oponenteId para ingame)
    SS->>IS: POST /ingame/v1/partidas<br/>{oponenteId: UUID-A, mazoId: 17, mazoOponenteId: 42}<br/>(con JWT-B → B es el actor = jugador 1)

    IS->>DB_P: Crea Partida (jugadorUno=B, jugadorDos=A)
    IS-->>SS: 201 — PartidaDTO {id: 99}

    SS->>DB_S: update Solicitud{estado=ACEPTADA, mazoOponenteId=17, partidaId=99}
    SS-->>BFF: SolicitudDTO (ACEPTADA, partidaId=99)
    BFF-->>B: 200 — SolicitudDTO
```

### Inversión de roles — detalle importante

Al aceptar, `solicitud-service` llama a `ingame-service` con:

```java
ingameClient.crearPartida(
    s.getJugadorCreadorId(),  // → oponenteId para ingame (jugador 2)
    req.getMazoId(),           // → mazo del aceptante B (jugador 1)
    s.getMazoCreadorId()       // → mazo del creador A (jugador 2)
);
```

El JWT propagado es el de **B** (el oponente que acepta). `ingame-service` extrae el actor del JWT, por lo tanto:

| En `solicitud-service` | En `ingame-service` |
|---|---|
| Jugador creador (A) | jugador 2 (`jugadorDosId`) |
| Jugador oponente B (quien acepta) | jugador 1 (`jugadorUnoId`, el actor del JWT) |

Fuente: `solicitud-service/.../service/SolicitudService.java`, método `aceptarSolicitud()`.

---

## 8. Flujo paso a paso — Rechazar y Cancelar

Ambas operaciones son simétricas y simples: cambian el estado de la solicitud sin llamadas a otros servicios.

```mermaid
sequenceDiagram
    participant X as Jugador (A o B)
    participant BFF as bff-service
    participant SS as solicitud-service
    participant DB as MySQL gw_solicitud

    X->>BFF: POST /api/v1/solicitudes/{id}/rechazar (B)\n o /cancelar (A)
    BFF->>SS: propaga JWT
    SS->>SS: findOrThrow → validateActor → validatePendiente
    SS->>DB: update estado = RECHAZADA / CANCELADA
    SS-->>BFF: SolicitudDTO actualizado
    BFF-->>X: 200 — SolicitudDTO
```

---

## 9. Escenarios de error

| # | Causa | Origen | HTTP | Mensaje | ¿Reint.? | Quién actúa | Recuperación |
|---|---|---|:---:|---|:---:|---|---|
| E1 | `oponenteId` o `mazoId` nulo | BFF (`@Valid`) | 400 | Mensaje por campo | Sí | Cliente | Completar el campo. |
| E2 | Creador se desafía a sí mismo | `solicitud-service` | 400 | "No puedes desafiarte a ti mismo" | Sí | Cliente | Elegir otro `oponenteId`. |
| E3 | Oponente no existe en jugador-service | `jugador-service` | 404 | "Player profile not found" (propagado) | Sí | Cliente | Verificar el UUID del oponente. |
| E4 | Mazo no encontrado o no pertenece al actor | `ingame-service` | 404 | Propagado desde ingame | Sí | Cliente | Verificar que el `mazoId` pertenece al jugador autenticado. |
| E5 | Mazo no está ACTIVO | `solicitud-service` | 422 | "El mazo seleccionado no está activo (estado: X)" | Sí | Cliente | Activar el mazo antes de desafiar. |
| E6 | Solicitud no encontrada | `solicitud-service` | 404 | "Solicitud no encontrada" | Sí | Cliente | Verificar el `id`. |
| E7 | Actor no autorizado para la acción | `solicitud-service` | 403 | "No tienes permiso..." / "Solo el creador puede cancelar..." | No | Cliente | El jugador A solo cancela; el B solo acepta o rechaza. |
| E8 | Solicitud no está en PENDIENTE | `solicitud-service` | 409 | "La solicitud no está en estado PENDIENTE (estado: X)" | No | Cliente | Verificar el estado actual con GET /enviadas o /recibidas. |
| E9 | `ingame-service` falla al crear la partida al aceptar | `ingame-service` (propagado) | 4xx/502 | ErrorDTO del ingame | Depende | Soporte | La solicitud **no cambia de estado** (el `save` ocurre solo si `crearPartida` tiene éxito). Ver nota §10. |
| E10 | `jugador-service` o `ingame-service` no disponibles al crear solicitud | BFF (transporte) | 502 | Error de comunicación | Sí (cuando vuelva) | Soporte | Reintentar cuando el servicio esté disponible. La solicitud no se crea. |

---

## 10. Validación de mazo y seguridad implícita

Al validar el mazo via `GET /ingame/v1/players/me/mazos/{mazoId}`, el `/me` se resuelve a partir del JWT propagado por `AuthForwardingInterceptor` [commons]. Esto garantiza automáticamente que:

- El creador solo puede usar **sus propios mazos** al crear la solicitud.
- El oponente solo puede usar **sus propios mazos** al aceptar.

Si se intenta usar un `mazoId` que no pertenece al actor, `ingame-service` responde 404 (el mazo no existe "para ese usuario"). No es un 403 explícito; el efecto es el mismo: la solicitud no avanza.

Fuente: `solicitud-service/src/main/resources/application.yml` → `mazos-url: "/ingame/v1/players/me/mazos"`.

---

## 11. Valores por defecto y límites

| Parámetro | Valor | Fuente |
|---|---|---|
| Estado inicial de la solicitud | `PENDIENTE` | `SolicitudService.crearSolicitud()` |
| `mazoOponenteId` al crear | `null` (se llena al aceptar) | `Solicitud` entity |
| `partidaId` al crear | `null` (se llena al aceptar) | `Solicitud` entity |
| `createdAt` / `modifiedAt` | Generados en `@PrePersist` / `@PreUpdate` | `Solicitud.java` |
| URL de mazos en ingame | `/ingame/v1/players/me/mazos` | `solicitud-service/application.yml` |
| URL de partidas en ingame | `/ingame/v1/partidas` | `solicitud-service/application.yml` |
| URL de jugadores en jugador | `/v1/players` | `solicitud-service/application.yml` |

---

## 12. Limitaciones conocidas

| # | Descripción | Impacto |
|---|---|---|
| L1 | `GET /recibidas` y `GET /enviadas` devuelven **solo solicitudes en estado PENDIENTE**. No hay forma de consultar el historial de solicitudes completadas (ACEPTADAS, RECHAZADAS, CANCELADAS) a través de la API actual. Fuente: `SolicitudRepository.findByJugadorOponenteIdAndEstado(..., PENDIENTE)`. | Medio — soporte no puede ver el historial de desafíos de un jugador. |
| L2 | No hay validación de que el jugador oponente tenga al menos un mazo activo antes de enviarle el desafío. El creador puede desafiar a alguien que no puede aceptar por no tener mazo activo. | Bajo — el oponente simplemente no podrá aceptar. |
| L3 | No hay límite de solicitudes PENDIENTES simultáneas por par de jugadores. Un jugador puede enviarle múltiples desafíos al mismo oponente. | Bajo. |

---

## 13. Deuda técnica asociada

| ID | Descripción |
|---|---|
| [DT-03](../deuda-tecnica.md#dt-03) | `CreatePartidaRequest` requiere `mazoOponenteId` explícito. Actualmente `solicitud-service` lo resuelve correctamente, pero el endpoint de `ingame-service` sigue exponiendo ese campo en el body. |
