# Desbloqueo de Cartas y Gestión de Mazos (ingame-service)

| | |
|---|---|
| **Versión** | 1.0 |
| **Fecha** | 2026-11-30 |
| **Responsable** | Arielito |
| **Audiencia** | Referente técnico / arquitecto |
| **Servicios involucrados** | `bff-service`, `ingame-service`; consumidores: `solicitud-service`, ciclo de partida |
| **Tablas afectadas** | `gw_carta_catalogo` (lectura), `gw_carta_jugador`, `gw_mazo`, `gw_mazo_carta` |

---

## 1. Propósito y alcance

Describe cómo un jugador obtiene cartas (**desbloqueo**) y cómo arma, edita, activa y borra **mazos** con ellas. Es la precondición de los otros dos procesos: para desafiar a alguien o jugar una partida hace falta un mazo `ACTIVO`.

El foco, como en el documento del ciclo de partida, está en las reglas que el código aplica (y las que **no** aplica), en cómo el mazo se acopla con la partida y en los riesgos.

**Qué cubre:**
- Desbloqueo de cartas y consulta de la colección.
- Crear, consultar, editar, activar y borrar mazos.
- Qué pasa con el mazo cuando ya está en una solicitud o en una partida.

**Qué no cubre:**
- Consulta y filtros del catálogo (`GET /api/v1/cards`): es lectura pura, sin reglas de negocio.
- Uso del mazo dentro de la partida → [ingame-ciclo-partida.md](ingame-ciclo-partida.md).
- Validación del mazo al crear o aceptar un desafío → [solicitud-ciclo-desafio.md](solicitud-ciclo-desafio.md).

**Fuentes principales:** `ingame-service/.../service/CartaJugadorService.java`, `service/MazoService.java`, las entidades `CartaJugador`, `Mazo`, `MazoCarta` y `src/main/resources/seed-data.sql`.

---

## 2. Glosario local

| Término | Definición |
|---|---|
| **Catálogo** | Todas las cartas que existen en el juego (`gw_carta_catalogo`). Cada carta tiene `faccion`, `tipo` (`UNIDAD`, `CLIMA`, `ESPECIAL`, `LIDER`) y `maxCopias`. |
| **Colección** | Las cartas que un jugador desbloqueó (`gw_carta_jugador`), con la **cantidad de copias** que posee de cada una. |
| **Desbloquear** | Agregar una copia de una carta del catálogo a la colección del jugador. |
| **`maxCopias`** | Tope de copias de una carta que un jugador puede tener en su colección. |
| **Mazo** | Conjunto de cartas de una facción, con un líder opcional, que el jugador lleva a una partida. |
| **Entrada de mazo** (`MazoCartaEntrada`) | Par `{cartaCatalogoId, cantidad}`: cuántas copias de esa carta lleva el mazo. |
| **Mazo activo** | Mazo en estado `ACTIVO`. Es el único que se puede usar en desafíos y partidas. Puede haber **uno por facción**. |
| **Neutral** | Cartas de facción `NEUTRAL`: entran en un mazo de cualquier facción. Los líderes nunca son neutrales. |

---

## 3. Modelo de datos

```mermaid
erDiagram
    gw_carta_catalogo ||--o{ gw_carta_jugador : "se desbloquea como"
    gw_carta_catalogo ||--o{ gw_mazo_carta : "se incluye como"
    gw_carta_catalogo |o--o{ gw_mazo : "es líder de"
    gw_mazo ||--o{ gw_mazo_carta : "contiene"
    gw_mazo ||--o{ gw_partida : "se juega en (J1 o J2)"

    gw_carta_jugador {
        Long id PK
        UUID jugador_id
        Long carta_catalogo_id FK
        int cantidad "copias poseídas"
        datetime unlocked_at
    }
    gw_mazo {
        Long id PK
        UUID jugador_id
        enum faccion
        string nombre
        enum estado "ACTIVO | INACTIVO"
        Long lider_id FK "nullable"
    }
    gw_mazo_carta {
        Long id PK
        Long mazo_id FK
        Long carta_catalogo_id FK
        int cantidad "copias en el mazo"
    }
```

*Qué responde:* dónde vive cada dato y qué referencias impiden borrar. Lo que el diagrama muestra y el texto no tanto:

- **El mazo no referencia a la colección.** `gw_mazo_carta` apunta al catálogo, no a `gw_carta_jugador`. La relación "esta carta del mazo es mía" solo se comprueba al guardar el mazo (§5.2) y no se vuelve a revisar.
- **`gw_partida` tiene FK a `gw_mazo` sin `ON DELETE`** (`seed-data.sql`). Por eso un mazo que se usó en alguna partida no se borra: se archiva con `deleted_at` (CB-4, DT-16).
- **`solicitud-service` guarda los ids de mazo como `Long` sin FK**, porque vive en otro servicio. Borrar o desactivar un mazo no avisa a las solicitudes pendientes.

Restricciones únicas: `(jugador_id, carta_catalogo_id)` en `gw_carta_jugador` y `(mazo_id, carta_catalogo_id)` en `gw_mazo_carta`.

---

## 4. Ciclo de vida del mazo

```mermaid
stateDiagram-v2
    [*] --> INACTIVO : POST /mazos<br/>(siempre nace inactivo)

    INACTIVO --> ACTIVO : PATCH /{id}/activate<br/>(≥ 22 unidades)
    ACTIVO --> INACTIVO : se activa otro mazo<br/>de la misma facción
    ACTIVO --> ACTIVO : PUT /{id}<br/>(sin revalidar 22)
    INACTIVO --> INACTIVO : PUT /{id}

    INACTIVO --> [*] : DELETE /{id}<br/>(si nunca se jugó)
    ACTIVO --> [*] : DELETE /{id}<br/>(si nunca se jugó)
```

*Qué responde:* qué operación cambia el estado del mazo. Observaciones:

- **No existe "desactivar".** La única forma de que un mazo deje de estar activo es activar otro de la misma facción, o borrarlo.
- Activar un mazo que ya está `ACTIVO` es válido: vuelve a contar las unidades y lo deja igual.
- Un jugador puede tener hasta 6 mazos activos a la vez (uno por cada facción jugable).

---

## 5. Reglas de negocio

### 5.1 Desbloqueo de cartas (`unlockCards`)

| # | Regla | Error si se viola |
|---|---|---|
| DC-1 | Cada id de `cardIds` debe existir en el catálogo. Si falta uno, **no se desbloquea ninguno**. | 404 |
| DC-2 | Por cada carta: si no está en la colección se crea con 1 copia; si está y tiene menos de `maxCopias`, se suma 1; si ya está en `maxCopias`, se ignora en silencio. | — |
| DC-3 | Cada llamada suma **como máximo una copia por carta**. Para llegar a 3 copias hay que llamar 3 veces. | — |
| DC-4 | La respuesta trae **solo las cartas que cambiaron**, no la colección completa. Una carta ignorada por DC-2 no aparece. | — |
| DC-5 | Se pueden desbloquear cartas de cualquier tipo, incluidos líderes, y de cualquier facción. | — |
| DC-6 | **No hay costo, recompensa ni límite**: cualquier jugador autenticado desbloquea cualquier carta cuando quiere (ver R4). Se mantiene así por decisión (DT-17). | — |
| DC-8 | **Colección inicial** (DT-17): antes de consultar la colección, desbloquear, crear o editar un mazo, el jugador recibe lo que le falte de: todas las neutrales no líder y todas las unidades no héroe de cada facción (con `maxCopias`), y un líder por facción (el de id más bajo). Completa sin quitar nada: un jugador con una colección inicial anterior queda al día. Con `seed-data.sql`, cada facción llega a 25-27 unidades con las neutrales (alcanza para un mazo). | — |
| DC-7 | Un id repetido en `cardIds` hace fallar toda la llamada con 404: `findAllById` devuelve cartas distintas y el conteo no coincide con la lista. *Comportamiento esperado de Spring Data; no verificado en ejecución.* | 404 |

### 5.2 Crear y editar un mazo

| # | Regla | Error |
|---|---|---|
| MZ-1 | `nombre` obligatorio y no vacío al **crear** (`@NotBlank`). Al **editar** no se valida: se acepta `""`. | 400 |
| MZ-2 | `faccion` obligatoria al crear y **no se puede cambiar después**. | 400 |
| MZ-3 | Máximo 3 mazos por jugador y facción. Se cuentan activos e inactivos. | 409 |
| MZ-4 | Todo mazo nuevo nace `INACTIVO`, aunque cumpla las condiciones de activación. | — |
| MZ-5 | **Líder** (opcional): debe existir, ser de tipo `LIDER`, ser **de la misma facción** (no neutral) y estar desbloqueado. | 404 / 422 |
| MZ-6 | **Cartas**: cada una debe existir, no ser `LIDER`, ser de la facción del mazo o `NEUTRAL`, y estar desbloqueada. | 404 / 422 |
| MZ-7 | Una validación que falla rechaza toda la operación: no hay guardado parcial. | — |
| MZ-8 | Al editar, cada campo es opcional: `null` significa "no cambiar". `liderId = -1` quita el líder. `cardEntries`, si viene, **reemplaza todas las cartas** del mazo (no suma). | — |
| MZ-9 | **Copias** (DT-14, desde 2026-11-30): cada entrada necesita `cartaCatalogoId`, no puede repetirse y su `cantidad` debe estar entre 1 y las copias que el jugador posee (nunca más que `maxCopias`). | 422 |
| MZ-10 | No hay tope de tamaño del mazo ni de cartas especiales. | — |
| MZ-11 | Si una edición deja un mazo `ACTIVO` por debajo del mínimo de unidades, pasa a `INACTIVO` (la respuesta trae el estado nuevo). | — |

### 5.3 Activar un mazo

| # | Regla | Error |
|---|---|---|
| AC-1 | El mazo debe sumar al menos `gwent.mazos.min-unidades` copias de cartas `UNIDAD` (hoy **22**, el valor de diseño). Las `CLIMA` y `ESPECIAL` no cuentan. Además, ninguna carta puede tener más copias de las que el jugador posee hoy. Lo mismo se revalida al crear una partida. | 422 |
| AC-2 | El líder no es obligatorio: un mazo sin líder se puede activar y en la partida se comporta como líder `NINGUNA`. | — |
| AC-3 | Si el jugador ya tiene otro mazo activo de **la misma facción**, ese pasa a `INACTIVO` en la misma transacción. Los mazos activos de otras facciones no cambian. | — |

### 5.4 Consultar y borrar

| # | Regla | Error |
|---|---|---|
| CB-1 | Un mazo inexistente y uno que es de otro jugador responden igual (404), para no revelar mazos ajenos. | 404 |
| CB-2 | `GET /mazos` devuelve todos los mazos del jugador, de todas las facciones, con `totalUnidades` calculado. | — |
| CB-3 | Se puede borrar un mazo activo. | — |
| CB-4 | Un mazo usado en alguna partida (aunque esté `TERMINADA`) no se borra físicamente: se **archiva** (`deletedAt`, `INACTIVO`). Desde ese momento es invisible para la API (404) y no cuenta para el límite por facción. Si nunca se usó, se borra. En ambos casos 204. (Hasta el 2026-11-30 respondía 409 "Data integrity violation", DT-16.) | — |

---

## 6. Flujos

### 6.1 Camino feliz: de cuenta nueva a mazo activo

```mermaid
sequenceDiagram
    autonumber
    participant J as Jugador
    participant BFF as bff-service
    participant IS as ingame-service
    participant DB as MySQL

    J->>BFF: GET /api/v1/cards?faccion=REINO_DEL_NORTE
    BFF->>IS: GET /ingame/v1/cards
    IS-->>J: catálogo filtrado

    J->>BFF: POST /api/v1/players/me/cards {cardIds:[...]}
    BFF->>IS: POST /ingame/v1/players/me/cards
    IS->>DB: inserta o suma 1 copia por carta (DC-2)
    IS-->>J: solo las cartas que cambiaron

    J->>BFF: POST /api/v1/players/me/mazos<br/>{nombre, faccion, liderId, cardEntries}
    BFF->>IS: POST /ingame/v1/players/me/mazos
    IS->>IS: límite por facción, líder y cartas (MZ-3, MZ-5, MZ-6)
    IS->>DB: gw_mazo (INACTIVO) + gw_mazo_carta
    IS-->>J: 201 MazoDTO (totalUnidades)

    J->>BFF: PATCH /api/v1/players/me/mazos/{id}/activate
    BFF->>IS: PATCH /ingame/v1/players/me/mazos/{id}/activate
    IS->>IS: ≥ 22 unidades (AC-1)
    IS->>DB: el activo anterior de la facción → INACTIVO, este → ACTIVO
    IS-->>J: 200 MazoDTO (ACTIVO)
```

*Qué responde:* el orden mínimo de llamadas para que un jugador nuevo pueda desafiar a alguien. Todo vive en `ingame-service`; el BFF solo valida el JWT y reenvía.

### 6.2 Validación de las cartas al guardar el mazo

```mermaid
flowchart TD
    A[cardEntries] --> B{¿Todos los ids existen<br/>en el catálogo?}
    B -- no --> E1[404]
    B -- sí --> C{¿Alguna es LIDER?}
    C -- sí --> E2[422 'Leaders must be set<br/>in the lider field']
    C -- no --> D{¿Facción del mazo<br/>o NEUTRAL?}
    D -- no --> E3[422 'does not belong<br/>to faction']
    D -- sí --> F{¿Desbloqueada por<br/>el jugador?}
    F -- no --> E4[422 'is not unlocked']
    F -- sí --> G[Guardar]
    G -.->|no se comprueba| H[["cantidad ≤ copias poseídas<br/>cantidad ≤ maxCopias<br/>cantidad > 0"]]
```

*Qué responde:* qué se revisa y en qué orden. El recuadro punteado muestra lo que **falta**: el código comprueba que el jugador tenga la carta, no cuántas copias tiene.

### 6.3 El mazo después de guardarse: solicitudes y partidas

```mermaid
sequenceDiagram
    participant A as Jugador A
    participant IS as ingame-service
    participant SS as solicitud-service
    participant B as Jugador B

    A->>SS: crear desafío con mazo 42 (ACTIVO)
    SS->>IS: GET mazo 42 → ACTIVO ✔
    Note over SS: guarda mazoCreadorId = 42 (sin FK)

    A->>IS: activa otro mazo de la misma facción<br/>(o edita o borra el 42)
    Note over IS,SS: solicitud-service no se entera

    B->>SS: aceptar
    SS->>IS: POST /partidas (mazoOponenteId = 42)
    IS-->>SS: 422 "Opponent deck is not active"<br/>(o 404 si se borró)
    SS-->>B: error; la solicitud sigue PENDIENTE

    Note over IS: Partida ya creada con el mazo 43:
    A->>IS: PUT /mazos/43 {liderId: otro líder}
    Note over IS: la partida lee mazo.lider en cada ronda<br/>→ el líder cambia en plena partida (R2)
```

*Qué responde:* qué pasa cuando el mazo cambia **después** de haberse comprometido. La partida copia las cartas al empezar (`CartaPartida`), pero **no copia el líder**: lo lee del mazo cada vez que lo necesita.

---

## 7. Escenarios de error

| # | Causa | HTTP | ¿Reint.? | Quién actúa | Recuperación |
|---|---|:---:|:---:|---|---|
| E1 | Desbloqueo con un id que no existe o con ids repetidos (DC-1, DC-7). | 404 | Sí, corrigiendo la lista | Cliente | No se guardó nada; reenviar sin el id inválido o repetido. |
| E2 | `nombre` vacío o `faccion` ausente al crear. | 400 (validación `@Valid` del BFF) | Sí | Cliente | Completar los campos. |
| E2b | `faccion` con un valor que no existe en el enum. El BFF la acepta (la recibe como `String`) e `ingame-service` falla al deserializar el body. | 400 con los valores permitidos (desde 2026-11-30; antes 500 en ingame y 502 en el BFF, DT-19) | Sí | Cliente | Usar uno de los valores que lista el mensaje. |
| E3 | Ya hay 3 mazos de esa facción (MZ-3). | 409 | Tras borrar uno | Cliente | Borrar o reutilizar un mazo existente. |
| E4 | Líder inexistente, no es `LIDER`, de otra facción o no desbloqueado (MZ-5). | 404 / 422 | Sí | Cliente | Elegir otro líder o desbloquearlo. |
| E5 | Carta inexistente, es un líder, de otra facción o no desbloqueada (MZ-6). | 404 / 422 | Sí | Cliente | El mensaje nombra la carta problemática. |
| E6 | Activar con menos de 22 unidades (AC-1). | 422 | Sí | Cliente | El mensaje dice cuántas tiene. |
| E7 | Mazo inexistente o de otro jugador (CB-1). | 404 | No | Cliente | — |
| E8 | `cartaCatalogoId: null` en una entrada, o `cardIds: null` en el desbloqueo. | 400 o 500 | Sí | Cliente | *No verificado en ejecución:* depende de cómo Spring traduzca el `IllegalArgumentException` de `findAllById`. |
| E9 | ~~Borrar un mazo que se usó en alguna partida → 409.~~ Desde el 2026-11-30 se archiva y responde 204 (DT-16). | — | — | — | — |
| E10 | Aceptar un desafío cuyo mazo se desactivó, editó o borró después de crearlo (§6.3). | 422 / 404 | No | Jugador A | A debe reactivar el mazo o crear un desafío nuevo; B puede rechazar el actual. |

---

## 8. Valores por defecto y límites

| Parámetro | Valor | Fuente |
|---|---|---|
| Mazos por jugador y facción | ≤ 3 (activos + inactivos) | `MazoService.MAX_MAZOS_POR_FACCION` |
| Mazos activos por jugador | 1 por facción (hasta 6) | `setActiveMazo()` |
| Unidades mínimas para activar y jugar | 22 (configurable) | `gwent.mazos.min-unidades`, `MazoReglasConfig` |
| Estado inicial del mazo | `INACTIVO` | `createMazo()` |
| Copias por desbloqueo | +1 por carta y por llamada, hasta `maxCopias` | `CartaJugadorService` |
| `maxCopias` por defecto | 1 (líderes siempre 1) | `seed-data.sql` |
| Tamaño máximo del mazo, máximo de especiales | Sin límite | — |
| Líder | Opcional | `CreateMazoRequest.liderId` |
| Quitar el líder al editar | `liderId = -1` | `UpdateMazoRequest` |
| Facciones jugables | `REINO_DEL_NORTE`, `NILFGAARD`, `MONSTRUOS`, `SCOIA_TAEL`, `SKELLIGE` (`NEUTRAL` no tiene líderes, así que no sirve como facción de mazo) | `Faccion`, `seed-data.sql` |

### 8.1 El catálogo inicial no alcanza para activar un mazo honesto

Sumando `maxCopias` de las cartas `UNIDAD` de `seed-data.sql` (cálculo propio sobre el script):

| Facción | Unidades distintas | Copias máximas | + neutrales (3) | ¿Llega a 22? |
|---|:---:|:---:|:---:|:---:|
| Reinos del Norte | 9 | 17 | 20 | ❌ |
| Monstruos | 5 | 11 | 14 | ❌ |
| Nilfgaard | 4 | 10 | 13 | ❌ |
| Skellige | 4 | 10 | 13 | ❌ |
| Scoia'tael | 3 | 7 | 10 | ❌ |

> **Actualización 2026-11-30 (DT-14):** las copias ya se validan y el mínimo bajó a 10 (configurable), con lo que las 5 facciones son jugables. La tabla sigue siendo la referencia para decidir cuándo volver a 22.

Hoy los mazos se activan **solo porque `cantidad` no se valida** (MZ-9): basta con declarar, por ejemplo, 22 copias de una carta desbloqueada una vez. Esto tiene una consecuencia de diseño importante (ver R1): **si se agrega la validación de copias sin ampliar el catálogo o bajar el mínimo, nadie podrá activar un mazo y no habrá partidas posibles.**

---

## 9. Operación

A diferencia de `PartidaService` y `SolicitudService`, **`MazoService` y `CartaJugadorService` no escriben logs**. Lo único que queda registrado es el `show-sql: true` de Hibernate y los errores del handler genérico.

Consultas útiles para soporte:

| Pregunta | Consulta |
|---|---|
| ¿Qué mazos activos tiene un jugador? | `SELECT id, faccion, nombre FROM gw_mazo WHERE jugador_id = ? AND estado = 'ACTIVO'` |
| ¿Por qué no puedo borrar este mazo? | `SELECT id, estado FROM gw_partida WHERE mazo_jugador_uno_id = ? OR mazo_jugador_dos_id = ?` |
| ¿Hay mazos con más copias de las que el jugador posee? | Unir `gw_mazo` + `gw_mazo_carta` con `gw_carta_jugador` por `jugador_id` y `carta_catalogo_id`, filtrando `mazo_carta.cantidad > carta_jugador.cantidad`. |

**Atención:** `seed-data.sql` hace `DROP TABLE` de todas las tablas, incluidas `gw_user` y `gw_jugador`. Ejecutarlo para "recargar el catálogo" borra cuentas, colecciones, mazos y partidas.

---

## 10. Decisiones de diseño observadas

| # | Decisión | Por qué (inferido del código) | Coste o alternativa |
|---|---|---|---|
| D1 | El mazo referencia al catálogo, no a la colección. | Modelo simple; el mazo describe "qué cartas", no "qué copias mías". | La propiedad solo se valida al guardar; si la colección cambia, el mazo no se entera. |
| D2 | Un mazo activo por facción, en lugar de uno por jugador. | El jugador elige con qué facción desafiar y cada facción tiene su mazo listo. | — |
| D3 | `PUT` con semántica de `PATCH` (campos `null` = sin cambio) y `-1` como valor especial para quitar el líder. | Evita un endpoint aparte para quitar el líder. | Un valor "mágico" en un campo de id; `null` no puede significar "quitar". Lo convencional sería un `PATCH` con JSON Merge Patch o un `DELETE /{id}/lider`. |
| D4 | Reemplazo total de cartas al editar (`orphanRemoval`). | Simplifica: el cliente manda el mazo completo. | Sin edición incremental; el cliente debe tener el estado completo. |
| D5 | Desbloqueo autoservicio y gratuito. | Facilita probar el sistema mientras no hay economía ni recompensas. | Ver R4. |
| D6 | La partida guarda una referencia al mazo, no una copia. | Las cartas sí se copian (`CartaPartida`), pero el líder se lee del mazo. | Ver R2 y R3. |

---

## 11. Riesgos, supuestos y puntos pendientes

| # | Riesgo / hallazgo | Impacto | Fuente | Propuesta |
|---|---|---|---|---|
| R1 | ~~La cantidad de copias en el mazo no se validaba.~~ **Resuelto 2026-11-30** con el mínimo bajado a 10 ([DT-14](../deuda-tecnica.md#dt-14)). Queda pendiente ampliar el catálogo para volver a 22. | — | — | — |
| R2 | ~~**Editar el líder de un mazo cambia el líder de la partida en curso.**~~ **Resuelto 2026-11-30:** la partida copia el líder al crearse. `PartidaService` lee `mazo.getLider()` en cada resolución de ronda y al armar el DTO. Un jugador puede, por ejemplo, usar un líder pasivo y después cambiarlo por otro con un efecto más útil. | **Alto** — trampa posible en partidas en curso. | `PartidaService.getLiderHabilidadSafe()`, `MazoService.updateMazo()` | Copiar el líder a `Partida` al crearla, o bloquear la edición de mazos con una partida activa. [DT-15](../deuda-tecnica.md#dt-15) |
| R3 | ~~Un mazo usado en una partida no se podía borrar y seguía contando para el límite.~~ **Resuelto 2026-11-30:** se archiva ([DT-16](../deuda-tecnica.md#dt-16)). | — | — | — |
| R4 | El desbloqueo es gratuito y sin límite: el concepto de colección no restringe nada en la práctica. | Medio (bajo mientras sea un entorno de pruebas) | `CartaJugadorController` | Mover el desbloqueo a un proceso del servidor (recompensa por partida, mazo inicial al registrarse) y quitar o proteger el endpoint. [DT-17](../deuda-tecnica.md#dt-17) |
| R5 | ~~Editar un mazo activo no revalidaba el mínimo.~~ **Resuelto 2026-11-30:** pasa a `INACTIVO` (MZ-11). | — | — | — |
| R6 | Las solicitudes pendientes no se enteran de cambios en el mazo (§6.3, E10). | Bajo | Sin FK entre servicios | Aceptable si el mensaje de error es claro; alternativa: revalidar al listar solicitudes recibidas. |
| R7 | Carrera en el límite de 3 mazos: dos `POST` simultáneos pueden pasar el conteo y crear un cuarto mazo. | Bajo. *Supuesto, no reproducido.* | `createMazo()` | Aceptable en este contexto. |
| R8 | Sin logs en mazos ni en desbloqueos: no se puede reconstruir quién desbloqueó qué ni cuándo cambió un mazo (salvo `unlockedAt` y `modifiedAt`). | Bajo | `MazoService`, `CartaJugadorService` | Logs INFO con el formato `[M-{id}]` usado en partidas. |

**Supuestos:**
- El cálculo de §8.1 se hizo sobre `seed-data.sql`; si el catálogo en la base se cargó de otra forma, los números pueden ser otros.
- R2 y R1 se dedujeron leyendo el código; no se reprodujeron en ejecución.

**Pendientes:**
- No hay tests de mazos ni de desbloqueo.
- ~~Definir cómo obtiene cartas un jugador nuevo.~~ Resuelto con la colección inicial (DC-8). Las recompensas por partida quedan sin definir.
