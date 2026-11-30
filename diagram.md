# Ms-Gwent — Diagramas de flujo de negocio

Cada sección describe una acción del usuario, el endpoint del BFF que debe invocar, y las llamadas internas que se realizan.

---

## 1. Registro de usuario

**Acción:** El usuario crea una cuenta por primera vez.

```
POST /api/v1/auth/register
Body: { username, password, email, gameId, tag }
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant AS as auth-service :8085
    participant JS as jugador-service :8082
    participant DBA as MySQL (gw_user)
    participant DBJ as MySQL (gw_jugador)

    C->>BFF: POST /api/v1/auth/register
    BFF->>AS: POST /auth/v1/register { username, password, email, gameId, tag }
    AS->>DBA: Verifica unicidad (username, email, gameId#tag)
    DBA-->>AS: OK
    AS->>DBA: INSERT gw_user (userId=UUID, hash de password)
    DBA-->>AS: usuario creado
    AS-->>BFF: GenericResponseDTO { accessToken, tokenType, expiresIn }
    BFF->>JS: POST /api/v1/players { apodo=username }<br/>Authorization: Bearer <accessToken>
    JS->>JS: Valida JWT → extrae userId del token
    JS->>DBJ: INSERT gw_jugador (userId, apodo, nivel=1, stats=0)
    DBJ-->>JS: perfil creado
    JS-->>BFF: GenericResponseDTO { PlayerProfileDTO }
    BFF-->>C: GenericResponseDTO { accessToken, tokenType, expiresIn }
```

**Errores posibles:**
- `409 Conflict` — username, email o gameId#tag ya en uso

---

## 2. Login

**Acción:** El usuario inicia sesión y obtiene un JWT.

```
POST /api/v1/auth/login
Body: { identifier, password }
```
> `identifier` puede ser `username`, `email` o `gameId#tag`

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant AS as auth-service :8085
    participant DB as MySQL (gw_user)

    C->>BFF: POST /api/v1/auth/login { identifier, password }
    BFF->>AS: POST /auth/v1/login
    AS->>DB: Busca usuario por identifier
    DB-->>AS: UserEntity
    AS->>AS: Verifica password (BCrypt)
    AS->>AS: Firma JWT RS256<br/>claims: sub=userId, username, gameId, tag<br/>TTL: 900s
    AS-->>BFF: GenericResponseDTO { accessToken, tokenType, expiresIn }
    BFF-->>C: GenericResponseDTO { accessToken, tokenType, expiresIn }
```

**Errores posibles:**
- `401 Unauthorized` — credenciales incorrectas

---

## 3. Obtener mi perfil de jugador

**Acción:** El usuario autenticado consulta su propio perfil.

```
GET /api/players/me
Authorization: Bearer <token>
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant JS as jugador-service :8082
    participant DB as MySQL (gw_jugador)

    C->>BFF: GET /api/players/me
    BFF->>JS: GET /api/v1/players/me (Bearer propagado)
    JS->>JS: Valida JWT → extrae userId
    JS->>DB: SELECT gw_jugador WHERE userId = ?

    alt Perfil existe
        DB-->>JS: JugadorEntity
        JS-->>BFF: GenericResponseDTO { PlayerProfileDTO }
        BFF-->>C: GenericResponseDTO { PlayerProfileDTO }
    else Perfil no existe (404)
        JS-->>BFF: ErrorDTO { status: 404 }
        BFF->>JS: POST /api/v1/players { apodo=username } (lazy creation)
        JS->>DB: INSERT gw_jugador
        DB-->>JS: perfil creado
        BFF->>JS: GET /api/v1/players/me (reintento)
        JS-->>BFF: GenericResponseDTO { PlayerProfileDTO }
        BFF-->>C: GenericResponseDTO { PlayerProfileDTO }
    end
```

**Nota:** La creación lazy ocurre cuando el registro falló silenciosamente en jugador-service pero el usuario ya existe en auth-service.

---

## 4. Actualizar mi perfil de jugador

**Acción:** El usuario cambia su apodo o avatar.

```
PATCH /api/players/me
Authorization: Bearer <token>
Body: { apodo?, avatarUrl? }
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant JS as jugador-service :8082
    participant DB as MySQL (gw_jugador)

    C->>BFF: PATCH /api/players/me { apodo?, avatarUrl? }
    BFF->>JS: PATCH /api/v1/players/me (Bearer propagado)
    JS->>JS: Valida JWT → extrae userId
    JS->>DB: SELECT gw_jugador WHERE userId = ?
    DB-->>JS: JugadorEntity
    JS->>JS: Aplica cambios (solo campos no nulos)
    JS->>DB: UPDATE gw_jugador
    DB-->>JS: ok
    JS-->>BFF: GenericResponseDTO { PlayerProfileDTO actualizado }
    BFF-->>C: GenericResponseDTO { PlayerProfileDTO actualizado }
```

**Errores posibles:**
- `404 Not Found` — perfil no existe
- `409 Conflict` — el apodo ya está en uso por otro jugador

---

## 5. Cambiar contraseña

**Acción:** El usuario autenticado cambia su contraseña.

```
PATCH /api/v1/auth/password
Authorization: Bearer <token>
Body: { currentPassword, newPassword }
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant AS as auth-service :8085
    participant DB as MySQL (gw_user)

    C->>BFF: PATCH /api/v1/auth/password { currentPassword, newPassword }
    BFF->>BFF: Valida JWT → extrae username del Actor
    BFF->>AS: PATCH /auth/v1/users/me/password<br/>{ username (del JWT), currentPassword, newPassword }
    AS->>DB: SELECT gw_user WHERE username = ?
    DB-->>AS: UserEntity
    AS->>AS: BCrypt.matches(currentPassword, hash)

    alt Contraseña correcta
        AS->>AS: BCrypt.encode(newPassword)
        AS->>DB: UPDATE gw_user SET password = newHash
        DB-->>AS: ok
        AS-->>BFF: GenericResponseDTO { "Password changed successfully" }
        BFF-->>C: GenericResponseDTO { "Password changed successfully" }
    else Contraseña incorrecta
        AS-->>BFF: ErrorDTO { status: 401 }
        BFF-->>C: ErrorDTO { status: 401, message: "Credenciales invalidas" }
    end
```

---

## 6. Flujo de propagación de JWT entre servicios

**Contexto:** Cómo el token viaja del cliente hasta los microservicios internos en cualquier request autenticado.

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant AFI as AuthForwardingInterceptor
    participant MS as Microservicio interno
    participant JWKS as auth-service /.well-known/jwks.json

    C->>BFF: Cualquier endpoint autenticado<br/>Authorization: Bearer <token>
    BFF->>BFF: OAuth2ResourceServer valida JWT<br/>(NimbusJwtDecoder con JWKS cacheado)

    alt Clave pública en cache
        BFF->>BFF: JWT válido → SecurityContext poblado
    else Primera vez / kid desconocido
        BFF->>JWKS: GET http://localhost:8085/.well-known/jwks.json
        JWKS-->>BFF: RSA public key
        BFF->>BFF: Cachea clave, valida JWT
    end

    BFF->>BFF: ActorResolver.currentActor() → Actor { userId, username, gameId, tag }
    BFF->>AFI: RestClient.exchange(...)
    AFI->>AFI: Copia Authorization header del request entrante
    AFI->>MS: Request interno<br/>Authorization: Bearer <token> (mismo token)
    MS->>MS: Valida JWT con su propio NimbusJwtDecoder
    MS->>MS: ActorResolver.currentActor() → Actor
    MS-->>BFF: Respuesta
    BFF-->>C: Respuesta
```

---

## 7. Consultar catálogo de cartas

**Acción:** El usuario autenticado consulta el catálogo de cartas con filtros combinables.

```
GET /api/v1/cards
GET /api/v1/cards?faccion=REINO_DEL_NORTE&fila=ASEDIO
GET /api/v1/cards?esEspecial=true
GET /api/v1/cards?esHeroe=true&habilidad=MEDICO
GET /api/v1/cards/{id}
Authorization: Bearer <token>
```

Filtros disponibles (todos opcionales, combinables): `faccion`, `fila`, `tipo`, `esHeroe`, `habilidad`, `esEspecial` (tipo CLIMA + ESPECIAL, tiene precedencia sobre `tipo`).

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant IS as ingame-service :8083
    participant DB as MySQL (gw_carta_catalogo)

    C->>BFF: GET /api/v1/cards[?filtros]
    BFF->>BFF: Valida JWT
    BFF->>IS: GET /ingame/v1/cards[?filtros] (Bearer propagado)
    IS->>IS: Valida JWT
    IS->>IS: Construye JPA Specification<br/>combinando predicados activos
    IS->>DB: SELECT * WHERE [predicados AND]
    DB-->>IS: List<CartaCatalogo>
    IS-->>BFF: GenericResponseDTO { List<CartaCatalogoDTO> }
    BFF-->>C: GenericResponseDTO { List<CartaCatalogoDTO> }
```

**Errores posibles:**
- `400 Bad Request` — valor de enum inválido (incluye valores permitidos en el mensaje)
- `404 Not Found` — carta no encontrada (solo para `GET /cards/{id}`)

---

## 8. Desbloquear múltiples cartas

**Acción:** El jugador desbloquea una o más cartas del catálogo en una sola llamada.

```
POST /api/v1/players/me/cards
Authorization: Bearer <token>
Body: { "cardIds": [1, 2, 3] }
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant IS as ingame-service :8083
    participant DB as MySQL

    C->>BFF: POST /api/v1/players/me/cards { cardIds: [1,2,3] }
    BFF->>BFF: Valida JWT
    BFF->>IS: POST /ingame/v1/players/me/cards (Bearer propagado)
    IS->>IS: Valida JWT → extrae userId

    IS->>DB: SELECT gw_carta_catalogo WHERE id IN (1,2,3)
    DB-->>IS: 3 cartas encontradas

    IS->>DB: SELECT gw_carta_jugador WHERE jugador_id=? AND carta_catalogo_id IN (1,2,3)
    DB-->>IS: carta 1 ya desbloqueada

    IS->>DB: INSERT gw_carta_jugador (carta 2)
    IS->>DB: INSERT gw_carta_jugador (carta 3)
    DB-->>IS: ok

    IS-->>BFF: GenericResponseDTO { [CartaJugadorDTO x2] } (solo las nuevas)
    BFF-->>C: GenericResponseDTO { [CartaJugadorDTO x2] }
```

**Errores posibles:**
- `404 Not Found` — algún `cardId` no existe en el catálogo

---

## 9. Crear mazo

**Acción:** El jugador crea un nuevo mazo para una facción.

```
POST /api/v1/players/me/mazos
Authorization: Bearer <token>
Body: { "nombre", "faccion", "liderId"?, "cardEntries"? }
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant IS as ingame-service :8083
    participant DB as MySQL

    C->>BFF: POST /api/v1/players/me/mazos
    BFF->>BFF: Valida JWT
    BFF->>IS: POST /ingame/v1/players/me/mazos (Bearer propagado)
    IS->>IS: Valida JWT → extrae userId

    IS->>DB: countByJugadorIdAndFaccion
    alt >= 3 mazos
        IS-->>BFF: 409 Deck limit reached
        BFF-->>C: 409
    else OK
        IS->>DB: SELECT cartas pedidas (validación facción + desbloqueadas)
        alt Carta inválida
            IS-->>BFF: 422 (facción incorrecta / no desbloqueada / líder en cartas)
            BFF-->>C: 422
        else OK
            IS->>DB: INSERT gw_mazo (estado=INACTIVO)
            IS->>DB: INSERT gw_mazo_carta (por cada carta)
            DB-->>IS: ok
            IS-->>BFF: GenericResponseDTO { MazoDTO }
            BFF-->>C: 201 GenericResponseDTO { MazoDTO }
        end
    end
```

**Errores posibles:**
- `409 Conflict` — ya existen 3 mazos de esa facción
- `422 Unprocessable Entity` — carta de otra facción / no desbloqueada / líder en cardEntries

---

## 10. Activar mazo

**Acción:** El jugador activa un mazo como el mazo activo de su facción.

```
PATCH /api/v1/players/me/mazos/{id}/activate
Authorization: Bearer <token>
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant IS as ingame-service :8083
    participant DB as MySQL

    C->>BFF: PATCH /api/v1/players/me/mazos/{id}/activate
    BFF->>BFF: Valida JWT
    BFF->>IS: PATCH /ingame/v1/players/me/mazos/{id}/activate (Bearer propagado)
    IS->>IS: Valida JWT → extrae userId
    IS->>DB: SELECT gw_mazo WHERE id=? AND jugadorId=?
    alt No existe o no pertenece al jugador
        IS-->>BFF: 404
        BFF-->>C: 404
    else Encontrado
        IS->>IS: Cuenta unidades (suma cantidad donde tipo=UNIDAD)
        alt < 22 unidades
            IS-->>BFF: 422 Deck needs at least 22 unit cards
            BFF-->>C: 422
        else >= 22 unidades
            IS->>DB: UPDATE mazo activo anterior → INACTIVO (si existe)
            IS->>DB: UPDATE este mazo → ACTIVO
            DB-->>IS: ok
            IS-->>BFF: GenericResponseDTO { MazoDTO (estado=ACTIVO) }
            BFF-->>C: 200 GenericResponseDTO { MazoDTO }
        end
    end
```

**Errores posibles:**
- `404 Not Found` — mazo no existe o no pertenece al jugador
- `422 Unprocessable Entity` — menos de 22 cartas de tipo UNIDAD

---

## 11. Flujo de errores entre servicios

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant GEH as GlobalExceptionHandler (BFF)
    participant MS as Microservicio interno
    participant MEH as GlobalExceptionHandler (MS)

    C->>BFF: Request
    BFF->>MS: Llamada interna (GenericRestInvoker)
    MS->>MEH: Excepción de dominio (ej: ResponseStatusException 404)
    MEH-->>MS: ErrorDTO { serviceOrigin, status, message }
    MS-->>BFF: HTTP 4xx/5xx con body ErrorDTO

    BFF->>BFF: GenericRestInvoker parsea ErrorDTO
    BFF->>BFF: RemoteServiceErrorMapper → InternalService4xxErrorException(errorDTO)
    BFF->>GEH: Lanza excepción
    GEH-->>BFF: Propaga el ErrorDTO original con el mismo HTTP status
    BFF-->>C: HTTP 4xx + ErrorDTO { serviceOrigin, status, message }
```

---

## 12. Crear partida

**Acción:** Se crea una partida entre dos jugadores con mazos activos. Se reparten 10 cartas aleatorias a cada uno. Si algún jugador tiene el líder `LIDER_CANCEL_LEADER` (Emhyr: El Blanco Llama), ambos líderes quedan bloqueados permanentemente al instante.

> En el flujo normal este endpoint lo invoca **solicitud-service** al aceptar un desafío (ver secciones 23-25). Los tres campos del body los provee solicitud-service con los datos de ambos jugadores.

```
POST /ingame/v1/partidas
Authorization: Bearer <token>
Body: { "oponenteId": "uuid", "mazoId": 5, "mazoOponenteId": 8 }
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant IS as ingame-service :8083
    participant DB as MySQL

    C->>IS: POST /ingame/v1/partidas
    IS->>IS: Valida JWT → extrae userId (jugadorUno)

    IS->>DB: SELECT gw_mazo WHERE id=mazoId
    alt Mazo no pertenece al jugador o no ACTIVO
        IS-->>C: 404 / 422
    else OK
        IS->>DB: SELECT gw_mazo WHERE id=mazoOponenteId
        alt Mazo no pertenece al oponente o no ACTIVO
            IS-->>C: 404 / 422
        else OK
            IS->>DB: findActiveByJugadorId(TERMINADA, jugadorId)
            alt Jugador ya tiene partida activa
                IS-->>C: 409 You already have an active match
            else OK
                IS->>DB: findActiveByJugadorId(TERMINADA, oponenteId)
                alt Oponente ya tiene partida activa
                    IS-->>C: 409 Opponent already has an active match
                else OK
            IS->>DB: INSERT gw_partida (estado=MULLIGAN, vidas=2/2, turno=aleatorio)
            IS->>IS: Para cada jugador: expandir MazoCarta (cantidad→N instancias)<br/>Shuffle, primeras 10 → MANO, resto → MAZO
            IS->>DB: INSERT gw_carta_partida (N registros por jugador)
            IS->>IS: ¿Algún líder tiene LIDER_CANCEL_LEADER?
            opt LIDER_CANCEL_LEADER activo
                IS->>DB: UPDATE gw_partida SET lider_usado_j1=true, lider_usado_j2=true
            end
            DB-->>IS: ok
            IS-->>C: 201 GenericResponseDTO { PartidaDTO }
                end
            end
        end
    end
```

---

## 13. Mulligan

**Acción:** Cada jugador intercambia 0 a 2 cartas de su mano por cartas aleatorias del mazo. Cuando ambos completan el mulligan, la partida pasa a EN_CURSO.

```
POST /ingame/v1/partidas/{id}/mulligan
Authorization: Bearer <token>
Body: { "cartaPartidaIds": [101, 105] }
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant IS as ingame-service :8083
    participant DB as MySQL

    C->>IS: POST /ingame/v1/partidas/{id}/mulligan
    IS->>IS: Valida JWT → extrae userId
    IS->>DB: SELECT gw_partida WHERE id=?

    alt estado ≠ MULLIGAN
        IS-->>C: 409 Match is not in mulligan phase
    else Mulligan ya completado por este jugador
        IS-->>C: 409 Mulligan already completed
    else OK
        IS->>IS: Valida cartaPartidaIds.size() ≤ 2
        loop Por cada carta a intercambiar
            IS->>IS: Carta de MANO → MAZO
            IS->>IS: Carta aleatoria de MAZO → MANO
        end
        IS->>DB: UPDATE gw_carta_partida (zonas)
        IS->>DB: UPDATE gw_partida (jugadorXMulligan=true)

        alt Ambos completaron mulligan
            IS->>DB: UPDATE gw_partida (estado=EN_CURSO, rondaActual=1)
            IS->>IS: ¿Algún jugador tiene LIDER_DRAW_EXTRA y no lo usó?
            opt LIDER_DRAW_EXTRA activo
                IS->>DB: UPDATE carta MAZO→MANO (roba 1 extra)
                IS->>DB: UPDATE gw_partida SET lider_usado_jX=true
            end
        end
        IS-->>C: 200 GenericResponseDTO { PartidaDTO }
    end
```

---

## 14. Jugar carta

**Acción:** El jugador con turno juega una carta de su mano al campo. Tras colocarla, se ejecuta el efecto de la habilidad.

```
POST /ingame/v1/partidas/{id}/jugar-carta
Authorization: Bearer <token>
Body: {
  "cartaPartidaId": 101,
  "fila": "CUERPO_A_CUERPO",  ← requerido para AGIL y cartas de slot lateral
  "reviveCartaId": 55,         ← solo MEDICO
  "reviveFila": "DISTANCIA",   ← solo si la carta a revivir es AGIL
  "targetCartaId": 72          ← solo DECOY
}
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant IS as ingame-service :8083
    participant HS as HabilidadService
    participant DB as MySQL

    C->>IS: POST /ingame/v1/partidas/{id}/jugar-carta
    IS->>IS: Valida JWT → extrae userId
    IS->>DB: SELECT gw_partida

    alt estado ≠ EN_CURSO
        IS-->>C: 409 Match is not in progress
    else No es su turno
        IS-->>C: 409 It is not your turn
    else Jugador ya pasó
        IS-->>C: 409 You have already passed
    else OK
        IS->>DB: SELECT gw_carta_partida WHERE id=cartaPartidaId
        alt Carta no en MANO del jugador
            IS-->>C: 422
        else Tipo LIDER (no jugable)
            IS-->>C: 422
        else Slot lateral ocupado (para Cuerno/Mardroeme ESPECIAL)
            IS-->>C: 422
        else OK
            IS->>IS: Determinar fila (AGIL/slot lateral → del request, otras → del catálogo)
            IS->>DB: UPDATE gw_carta_partida (zona=CAMPO, filaEnCampo=fila, esSlotLateral si aplica)

            IS->>HS: procesarAlJugar(carta, partida, jugadorId, req)
            alt ESPIA
                HS->>DB: UPDATE carta.jugadorId = oponenteId
                HS->>DB: UPDATE 2 cartas MAZO→MANO (jugador)
            else MEDICO + reviveCartaId
                HS->>DB: UPDATE carta cementerio (zona=CAMPO, filaEnCampo)
            else MUSTER
                HS->>DB: UPDATE copias en MAZO→CAMPO (misma fila)
            else DECOY
                HS->>DB: UPDATE targetCarta (zona=MANO, filaEnCampo=null)
                HS->>DB: UPDATE decoy.filaEnCampo = fila del objetivo
            else CLIMA_LIMPIO
                HS->>DB: UPDATE cartas CLIMA (zona=CEMENTERIO) + se descarta a sí mismo
            else SCORCH (ESPECIAL)
                HS->>DB: Destruye unidades con max fuerza si total ≥ 10, luego se descarta
            else SCORCH_FILA (UNIDAD)
                HS->>DB: Destruye unidades enemigas más fuertes en su fila si total enemigo ≥ 10
            else BERSERKER
                HS->>HS: setTransformado(true) si hay Mardroeme en la fila
            else MARDROEME
                HS->>DB: UPDATE Berserkers de la fila (transformado=true)
            end

            IS->>IS: Cambiar turno (si oponente pasó → mantener turno)
            IS->>IS: Auto-pass si mano vacía

            alt Ambos pasaron
                IS->>IS: Resolver ronda (ver diagrama 16)
            end
            IS-->>C: 200 GenericResponseDTO { PartidaDTO }
        end
    end
```

---

## 15. Pasar turno

**Acción:** El jugador deja de jugar cartas por el resto de la ronda. Si ambos pasaron, se resuelve la ronda.

```
POST /ingame/v1/partidas/{id}/pasar
Authorization: Bearer <token>
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant IS as ingame-service :8083
    participant DB as MySQL

    C->>IS: POST /ingame/v1/partidas/{id}/pasar
    IS->>IS: Valida JWT → extrae userId
    IS->>DB: SELECT gw_partida

    alt estado ≠ EN_CURSO o no es su turno
        IS-->>C: 409
    else Ya pasó
        IS-->>C: 409 You have already passed
    else OK
        IS->>DB: UPDATE gw_partida (jugadorXPaso=true)

        alt Oponente también pasó
            IS->>IS: Resolver ronda (ver diagrama 16)
        else Oponente no pasó
            IS->>DB: UPDATE turnoJugadorId → oponente
        end
        IS-->>C: 200 GenericResponseDTO { PartidaDTO }
    end
```

---

## 16. Resolución de ronda (interno)

**Contexto:** Se ejecuta automáticamente cuando ambos jugadores han pasado en la ronda actual.

```mermaid
sequenceDiagram
    autonumber
    participant IS as ingame-service
    participant HS as HabilidadService
    participant DB as MySQL

    IS->>DB: SELECT gw_carta_partida WHERE zona=CAMPO (ambos jugadores)
    IS->>HS: resolverClimaActivo(campoJ1, campoJ2)
    note over HS: Detecta cartas tipo CLIMA en campo<br/>TORMENTA_SKELLIGE → afecta DISTANCIA+ASEDIO
    IS->>HS: calcularFuerzaTotal(campoJ1, climaActivo, liderHabJ1, liderUsadoJ1, dobleEspias)
    note over HS: Por carta: héroe→fuerza base sin modificar<br/>clima→1 (o ceil/2 si LIDER_HALF_WEATHER)<br/>ENLACE/VINCULO×copias, MORAL+1<br/>Horn: sumaHeroes + sumaNoHeroes×2<br/>Líderes pasivos: ×2 fila correspondiente
    IS->>HS: calcularFuerzaTotal(campoJ2, climaActivo, liderHabJ2, liderUsadoJ2, dobleEspias)

    alt J1 > J2
        IS->>IS: J2 pierde 1 vida
    else J2 > J1
        IS->>IS: J1 pierde 1 vida
    else Empate
        IS->>IS: Ambos pierden 1 vida
    end

    IS->>DB: INSERT gw_ronda (puntajes, ganador/empate)
    IS->>DB: UPDATE gw_carta_partida SET zona=CEMENTERIO (todas las del campo)

    alt Algún jugador con 0 vidas o ronda ≥ 3
        IS->>DB: UPDATE gw_partida (estado=TERMINADA, ganadorId/empate)
    else Partida continúa
        IS->>IS: Robar cartas (2 tras R1, 1 tras R2)
        IS->>DB: UPDATE gw_carta_partida (MAZO→MANO, aleatorias)
        IS->>DB: UPDATE gw_partida (rondaActual++, turno=ganador de ronda)
    end
```

---

## 17. Usar líder

**Acción:** El jugador activa la habilidad de su líder una vez por partida. Consume el turno (pasa turno al oponente, salvo que el oponente ya haya pasado).

```
POST /ingame/v1/partidas/{id}/usar-lider
Authorization: Bearer <token>
Body: { "targetCartaPartidaId": 123, "descartarIds": [45, 67] }
```

Los campos del body son opcionales y dependen del líder. Ver [AbilityRules.md](AbilityRules.md#habilidades-de-líder).

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant IS as ingame-service :8083
    participant LS as LiderService
    participant DB as MySQL

    C->>IS: POST /ingame/v1/partidas/{id}/usar-lider
    IS->>IS: Valida JWT → extrae userId
    IS->>DB: SELECT gw_partida

    alt estado ≠ EN_CURSO o no es su turno
        IS-->>C: 409
    else Jugador ya pasó
        IS-->>C: 409 You have already passed
    else Líder ya usado
        IS-->>C: 409 Leader ability already used
    else Mazo sin líder
        IS-->>C: 422 Your deck has no leader
    else OK
        IS->>LS: procesarLider(partida, jugadorId, req)
        alt LIDER_CLEAR_WEATHER
            LS->>DB: UPDATE cartas CLIMA (zona=CEMENTERIO)
        else LIDER_PICK_FOG / PICK_RAIN / PICK_FROST
            LS->>DB: UPDATE carta clima específica (zona=MANO)
        else LIDER_STEAL_GRAVEYARD
            LS->>DB: UPDATE carta oponente (jugadorId=propio, zona=MANO)
        else LIDER_RESTORE_GRAVEYARD
            LS->>DB: UPDATE carta propia cementerio (zona=MANO)
        else LIDER_DISCARD_DRAW
            LS->>DB: UPDATE 2 cartas mano (zona=CEMENTERIO)
            LS->>DB: UPDATE 1 carta mazo aleatoria (zona=MANO)
        else LIDER_SCORCH_CAC / SCORCH_RANGED
            LS->>DB: Destruye unidades enemigas más fuertes en la fila si total ≥ 10
        else LIDER_REVEAL_HAND
            LS->>DB: UPDATE gw_partida (cartasReveladasJX = IDs de 3 cartas aleatorias del oponente)
        else LIDER_SHUFFLE_GRAVEYARDS
            LS->>DB: UPDATE todas las cartas cementerio (zona=MAZO, ambos jugadores)
        else Pasivos (DOUBLE_*, HALF_WEATHER, DOUBLE_SPIES)
            note over LS: Sin transición de carta; el efecto se aplica<br/>en calcularFuerzaTotal cuando liderUsado=true
        end

        IS->>DB: UPDATE gw_partida (lider_usado_jX=true)
        IS->>IS: Cambiar turno al oponente (si no pasó)
        IS-->>C: 200 GenericResponseDTO { PartidaDTO }
    end
```

---

## 18. Actualización de estadísticas al terminar partida

**Contexto:** Ocurre automáticamente dentro de `jugarCarta` o `pasar` en cuanto `resolverRonda` marca `estado = TERMINADA`. La llamada es **best-effort**: si jugador-service falla, la partida ya fue persistida y solo se loguea un `WARN`.

```mermaid
sequenceDiagram
    autonumber
    participant IS as ingame-service :8083
    participant JC as JugadorServiceClient
    participant JS as jugador-service :8082
    participant DB as MySQL (gw_jugador)

    note over IS: resolverRonda() → estado=TERMINADA
    IS->>IS: partidaRepo.save(partida) — partida persistida
    IS->>IS: notificarResultado(partida)

    IS->>JC: reportMatchResult(j1Id, j2Id, ganadorId, empate)
    JC->>JS: POST /api/v1/players/match-result<br/>Authorization: Bearer <token propagado>

    JS->>DB: SELECT gw_jugador WHERE userId IN (j1Id, j2Id)

    alt empate=true
        JS->>DB: UPDATE empates+1 para J1 y J2
    else ganadorId != null
        JS->>DB: UPDATE victorias+1 al ganador
        JS->>DB: UPDATE derrotas+1 al perdedor
    end

    JS-->>JC: 204 No Content
    JC-->>IS: ok

    alt jugador-service no disponible
        JC-->>IS: excepción
        IS->>IS: log.warn("Failed to update player stats...")
        note over IS: La partida ya está guardada — el juego no se ve afectado
    end
```

---

## 19. Sistema de logs

**Contexto:** Los cuatro servicios del flujo de partida emiten logs estructurados. El nivel `INFO` cubre todos los eventos de juego; el nivel `DEBUG` activa el desglose carta por carta del cálculo de fuerza.

### Árbol de componentes con logging

```mermaid
graph TD
    PS[PartidaService<br/>INFO: partida creada, mulligan, carta jugada<br/>INFO: pasa, resultado ronda, partida terminada<br/>WARN: fallo stats]
    HS[HabilidadService<br/>INFO: habilidad activada, SCORCH detalle<br/>DEBUG: desglose por fila y carta]
    LS[LiderService<br/>INFO: líder activado, efecto ejecutado]
    SM[CartaPartidaStateMachine<br/>DEBUG: cada transición de zona]

    PS -->|"procesarAlJugar()"| HS
    PS -->|"procesarLider()"| LS
    PS -->|"jugar/robar/descartar..."| SM
    HS -->|"robar/descartar/revivirCarta..."| SM
    LS -->|"tomarDelCementerio/devolverAlMazo..."| SM
```

### Flujo de logs para una jugada típica

```mermaid
sequenceDiagram
    participant PS as PartidaService
    participant HS as HabilidadService
    participant SM as CartaPartidaStateMachine

    note over PS: jugarCarta()
    PS->>PS: INFO "[P-5] uuid jugó 'Guerrero' [tipo=UNIDAD, hab=ENLACE, fila=CAC]"
    PS->>SM: jugar(carta, CAC)
    SM->>SM: DEBUG "[carta-42] 'Guerrero': MANO → CAMPO"
    PS->>HS: procesarAlJugar()
    HS->>HS: INFO "[P-5] MUSTER: 2 copia(s) de 'Guerrero' pasan al campo en fila CAC"
    SM->>SM: DEBUG "[carta-43] 'Guerrero': MAZO → CAMPO"
    SM->>SM: DEBUG "[carta-44] 'Guerrero': MAZO → CAMPO"

    note over PS: resolverRonda() (cuando ambos pasan)
    PS->>HS: resolverClimaActivo()
    HS->>HS: DEBUG "Clima activo en filas: [CUERPO_A_CUERPO]"
    PS->>HS: calcularFuerzaTotal(J1)
    HS->>HS: DEBUG "  [CAC] 3 unidad(es) | clima=true horn=false ..."
    HS->>HS: DEBUG "    'Guerrero': 4 → 1 (clima)"
    HS->>HS: DEBUG "    'Guerrero': 4 → 1 (clima)"
    HS->>HS: DEBUG "    'Guerrero': 4 → 1 (clima)"
    HS->>HS: DEBUG "  [CAC] héroes=0 no-héroes=3 factor=1 → total=3"
    HS->>HS: DEBUG "Fuerza total: CAC=3 + DIST=0 + ASEDIO=0 = 3 [liderActivo=NINGUNA]"
    PS->>PS: INFO "[P-5] === Ronda 1 === J1=3 pts vs J2=15 pts → J2 gana ..."
    PS->>PS: INFO "[P-5] J1 pierde 1 vida → vidasJ1=1 vidasJ2=2"
```

### Configuración de niveles recomendada

```yaml
# Desarrollo — ver desglose completo
logging:
  level:
    com.arimar.gwent.ingameservice.service: DEBUG

# Producción — solo eventos de juego
logging:
  level:
    com.arimar.gwent.ingameservice.service: INFO
```

---

## 20. Ranking — Leaderboard global

**Acción:** El usuario autenticado consulta el top N de jugadores ordenados por victorias.

```
GET /api/v1/ranking/leaderboard?top=N
Authorization: Bearer <token>
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant RS as ranking-service :8084
    participant DB as MySQL (gw_jugador, read-only)

    C->>BFF: GET /api/v1/ranking/leaderboard?top=10
    BFF->>BFF: Valida JWT
    BFF->>RS: GET /ranking/v1/leaderboard?top=10<br/>(Bearer propagado por AuthForwardingInterceptor)
    RS->>RS: Valida JWT
    RS->>RS: clamp top → [1, 100]
    RS->>DB: SELECT * FROM gw_jugador<br/>ORDER BY victories DESC, nivel DESC, created_at ASC<br/>LIMIT 10
    DB-->>RS: List<JugadorRankingEntity>
    RS->>RS: toDTO() — calcula posicion, totalPartidas, tasaVictorias
    RS->>RS: INFO "Leaderboard solicitado: top=10 → 10 jugadores devueltos"
    RS-->>BFF: GenericResponseDTO { List<RankingEntryDTO> }
    BFF-->>C: GenericResponseDTO { List<RankingEntryDTO> }
```

**Criterio de ordenación:** `victorias DESC` → `nivel DESC` → `createdAt ASC`

**Errores posibles:**
- `401 Unauthorized` — sin JWT o expirado

---

## 21. Ranking — Mi posición

**Acción:** El jugador autenticado consulta su puesto exacto en el ranking global.

```
GET /api/v1/ranking/me
Authorization: Bearer <token>
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant BFF as BFF :8080
    participant RS as ranking-service :8084
    participant DB as MySQL (gw_jugador, read-only)

    C->>BFF: GET /api/v1/ranking/me
    BFF->>BFF: Valida JWT
    BFF->>RS: GET /ranking/v1/players/me (Bearer propagado)
    RS->>RS: Valida JWT → extrae userId
    RS->>DB: SELECT * FROM gw_jugador<br/>ORDER BY victories DESC, nivel DESC, created_at ASC
    DB-->>RS: List<JugadorRankingEntity> (todos los jugadores)
    RS->>RS: Busca userId en la lista → posicion = índice + 1
    RS->>RS: INFO "Rango de {apodo}: posicion=X de Y jugadores — V:.. D:.. E:.. tasa:.."

    alt Jugador encontrado
        RS-->>BFF: GenericResponseDTO { RankingEntryDTO }
        BFF-->>C: GenericResponseDTO { RankingEntryDTO }
    else Jugador no encontrado en gw_jugador
        RS->>RS: WARN "Jugador {uuid} no encontrado en el ranking"
        RS-->>BFF: 404 Player not found in ranking
        BFF-->>C: 404 ErrorDTO
    end
```

**Errores posibles:**
- `401 Unauthorized` — sin JWT o expirado
- `404 Not Found` — el userId del token no tiene perfil en `gw_jugador`

---

## 22. Arquitectura de servicios — estado actual

```mermaid
graph LR
    C[Cliente / Frontend]

    subgraph "Público :8080"
        BFF[BFF Service]
    end

    subgraph "Internos"
        AUTH[auth-service :8085\nJWT RS256]
        JS[jugador-service :8082\nPerfiles + stats]
        IS[ingame-service :8083\nPartidas + habilidades]
        RS[ranking-service :8084\ngw_jugador read-only]
        SS[solicitud-service :8086\nDesafíos]
    end

    DB[(MySQL\ngwent)]

    C -->|REST /api/**| BFF
    BFF -->|register / login| AUTH
    BFF -->|perfil jugador| JS
    BFF -->|cartas / mazos / partidas / lideres| IS
    BFF -->|leaderboard / mi posicion| RS
    BFF -->|desafios| SS

    AUTH --> DB
    JS --> DB
    IS --> DB
    RS -.->|solo lectura| DB
    SS --> DB

    IS -->|POST match-result al terminar| JS
    SS -->|POST crear partida al aceptar| IS
```

---

## 23. Enviar desafío

**Acción:** El jugador A desafía al jugador B eligiendo su mazo activo.

```
POST /api/v1/solicitudes
Authorization: Bearer <token>
Body: { "oponenteId": "uuid-B", "mazoId": 5 }
```

```mermaid
sequenceDiagram
    autonumber
    participant A as Jugador A (Cliente)
    participant BFF as BFF :8080
    participant SS as solicitud-service :8086
    participant JS as jugador-service :8082
    participant IS as ingame-service :8083
    participant DB as MySQL (gw_solicitud)

    A->>BFF: POST /api/v1/solicitudes { oponenteId: B, mazoId: 5 }
    BFF->>BFF: Valida JWT → extrae creadorId (A)
    BFF->>SS: POST /solicitud/v1/solicitudes (Bearer de A propagado)
    SS->>SS: Valida JWT → extrae creadorId
    SS->>SS: Valida que creadorId ≠ oponenteId

    SS->>JS: GET /api/v1/players/B (Bearer de A propagado)
    alt Oponente no tiene perfil registrado
        JS-->>SS: 404 Not Found
        SS-->>BFF: 404 ErrorDTO
        BFF-->>A: 404 ErrorDTO
    else Oponente existe
        JS-->>SS: 200 PlayerProfileDTO
    end

    SS->>IS: GET /ingame/v1/players/me/mazos/5<br/>(Bearer de A → ingame-service ve al actor A)
    alt Mazo no existe o no pertenece a A
        IS-->>SS: 404 Not Found
        SS-->>BFF: 404 ErrorDTO
        BFF-->>A: 404 ErrorDTO
    else Mazo existe pero no está ACTIVO
        IS-->>SS: MazoDTO { estado: "INACTIVO" }
        SS-->>BFF: 422 El mazo seleccionado no está activo
        BFF-->>A: 422 ErrorDTO
    else Mazo válido (ACTIVO y pertenece a A)
        IS-->>SS: MazoDTO { id: 5, estado: "ACTIVO" }
        SS->>DB: INSERT gw_solicitud (creador=A, oponente=B, mazo=5, estado=PENDIENTE)
        DB-->>SS: SolicitudEntity
        SS-->>BFF: GenericResponseDTO { SolicitudDTO (estado=PENDIENTE) }
        BFF-->>A: 201 GenericResponseDTO { SolicitudDTO }
    end
```

**Errores posibles:**
- `400 Bad Request` — el oponente eres tú mismo
- `404 Not Found` — el oponente no tiene perfil, o el mazo no existe / no te pertenece
- `422 Unprocessable Entity` — el mazo existe pero no está activo

---

## 24. Aceptar desafío

**Acción:** El jugador B acepta el desafío eligiendo su mazo activo. solicitud-service orquesta la creación de la partida en ingame-service.

```
POST /api/v1/solicitudes/{id}/aceptar
Authorization: Bearer <token>
Body: { "mazoId": 8 }
```

```mermaid
sequenceDiagram
    autonumber
    participant B as Jugador B (Cliente)
    participant BFF as BFF :8080
    participant SS as solicitud-service :8086
    participant IS as ingame-service :8083
    participant DBS as MySQL (gw_solicitud)
    participant DBI as MySQL (gw_partida)

    B->>BFF: POST /api/v1/solicitudes/{id}/aceptar { mazoId: 8 }
    BFF->>BFF: Valida JWT → extrae oponenteId (B)
    BFF->>SS: POST /solicitud/v1/solicitudes/{id}/aceptar (Bearer de B propagado)
    SS->>SS: Valida JWT → extrae oponenteId
    SS->>DBS: SELECT gw_solicitud WHERE id=?
    DBS-->>SS: Solicitud (creador=A, oponente=B, mazo=5, estado=PENDIENTE)

    SS->>SS: Valida: oponenteId == B
    SS->>SS: Valida: estado == PENDIENTE

    SS->>IS: GET /ingame/v1/players/me/mazos/8<br/>(Bearer de B → ingame-service ve al actor B)
    alt Mazo no existe o no pertenece a B
        IS-->>SS: 404 Not Found
        SS-->>BFF: 404 ErrorDTO
        BFF-->>B: 404 ErrorDTO
    else Mazo existe pero no está ACTIVO
        IS-->>SS: MazoDTO { estado: "INACTIVO" }
        SS-->>BFF: 422 El mazo seleccionado no está activo
        BFF-->>B: 422 ErrorDTO
    else Mazo válido (ACTIVO y pertenece a B)
        IS-->>SS: MazoDTO { id: 8, estado: "ACTIVO" }
    end

    note over SS: B es jugador 1 (actor del JWT propagado)<br/>A es el oponente con mazoCreadorId
    SS->>IS: POST /ingame/v1/partidas<br/>{ oponenteId: A, mazoId: 8, mazoOponenteId: 5 }<br/>Authorization: Bearer <token de B>
    IS->>IS: Valida JWT → actor = B (jugador 1)
    IS->>DBI: INSERT gw_partida (jugador1=B, jugador2=A, estado=MULLIGAN)
    IS->>DBI: INSERT gw_carta_partida (10 cartas por jugador)
    DBI-->>IS: PartidaDTO { id: 42, estado: MULLIGAN }
    IS-->>SS: GenericResponseDTO { PartidaDTO }

    SS->>DBS: UPDATE gw_solicitud (mazoOponente=8, partidaId=42, estado=ACEPTADA)
    DBS-->>SS: ok
    SS-->>BFF: GenericResponseDTO { SolicitudDTO (estado=ACEPTADA, partidaId=42) }
    BFF-->>B: GenericResponseDTO { SolicitudDTO }

    note over B: B obtiene partidaId=42 → puede continuar con mulligan
```

**Errores posibles:**
- `403 Forbidden` — no eres el oponente de esta solicitud
- `404 Not Found` — solicitud no encontrada, o el mazo no existe / no te pertenece
- `409 Conflict` — la solicitud no está en estado PENDIENTE
- `422 Unprocessable Entity` — el mazo de B existe pero no está activo
- Errores de ingame-service propagados (ej. jugador ya tiene partida activa)

---

## 25. Rechazar o cancelar desafío

**Acción:** El oponente rechaza el desafío, o el creador lo cancela mientras está PENDIENTE.

```
POST /api/v1/solicitudes/{id}/rechazar    ← solo el oponente
POST /api/v1/solicitudes/{id}/cancelar   ← solo el creador
```

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente (A o B)
    participant BFF as BFF :8080
    participant SS as solicitud-service :8086
    participant DB as MySQL (gw_solicitud)

    C->>BFF: POST /api/v1/solicitudes/{id}/rechazar  (o /cancelar)
    BFF->>BFF: Valida JWT
    BFF->>SS: POST /solicitud/v1/solicitudes/{id}/rechazar  (Bearer propagado)
    SS->>SS: Valida JWT → extrae userId
    SS->>DB: SELECT gw_solicitud WHERE id=?
    DB-->>SS: Solicitud

    alt /rechazar
        SS->>SS: Valida: userId == jugadorOponenteId
        SS->>SS: Valida: estado == PENDIENTE
        SS->>DB: UPDATE estado = RECHAZADA
    else /cancelar
        SS->>SS: Valida: userId == jugadorCreadorId
        SS->>SS: Valida: estado == PENDIENTE
        SS->>DB: UPDATE estado = CANCELADA
    end

    DB-->>SS: ok
    SS-->>BFF: GenericResponseDTO { SolicitudDTO (estado=RECHAZADA|CANCELADA) }
    BFF-->>C: GenericResponseDTO { SolicitudDTO }
```

**Errores posibles:**
- `403 Forbidden` — no tienes permiso para esta operación
- `404 Not Found` — solicitud no encontrada
- `409 Conflict` — la solicitud ya no está en estado PENDIENTE

---

## 26. Notificaciones en tiempo real (pendiente)

> **Estado:** Diseñado, pendiente de implementar como `notification-service` (puerto 8087). Ver README sección 8 para el diseño completo.

### Arquitectura con notification-service

```mermaid
graph LR
    C[Cliente / Frontend]

    subgraph "Público :8080"
        BFF[BFF Service]
    end

    subgraph "Internos"
        AUTH[auth-service :8085]
        JS[jugador-service :8082]
        IS[ingame-service :8083]
        RS[ranking-service :8084]
        SS[solicitud-service :8086]
        NS[notification-service :8087\nSSE / WebSocket]
    end

    DB[(MySQL\ngwent)]

    C -->|REST /api/**| BFF
    C -->|SSE GET /api/v1/notifications/stream| BFF
    BFF --> AUTH
    BFF --> JS
    BFF --> IS
    BFF --> RS
    BFF --> SS
    BFF -.->|proxy SSE| NS

    AUTH --> DB
    JS --> DB
    IS --> DB
    RS -.->|solo lectura| DB
    SS --> DB

    IS -->|POST match-result| JS
    SS -->|POST crear partida| IS
    IS -->|POST /notifications/v1/notify| NS
```

### Flujo propuesto: A juega una carta → B recibe notificación

```mermaid
sequenceDiagram
    autonumber
    participant A as Jugador A
    participant BFF as BFF :8080
    participant IS as ingame-service :8083
    participant NS as notification-service :8087
    participant B as Jugador B

    note over B,BFF: B mantiene conexión SSE abierta<br/>GET /api/v1/notifications/stream (JWT)

    A->>BFF: POST /api/v1/partidas/{id}/jugar-carta
    BFF->>IS: POST /ingame/v1/partidas/{id}/jugar-carta
    IS->>IS: Procesa jugada, cambia turno, persiste estado
    IS->>NS: POST /notifications/v1/notify<br/>{ tipo: "CARTA_JUGADA", partidaId: 42, destinatarioId: B }
    note over IS,NS: Best-effort — no interrumpe la jugada si NS no responde
    NS->>NS: Busca conexión SSE activa de B
    NS-->>B: SSE event: { tipo: "CARTA_JUGADA", partidaId: 42 }
    IS-->>BFF: PartidaDTO
    BFF-->>A: GenericResponseDTO { PartidaDTO }

    B->>BFF: GET /api/v1/partidas/42
    BFF-->>B: GenericResponseDTO { PartidaDTO actualizado }
```

### Eventos y destinatarios

```mermaid
graph TD
    IS[ingame-service]

    IS -->|MULLIGAN_COMPLETADO| AB1[Ambos jugadores]
    IS -->|CARTA_JUGADA| OP1[Oponente del que jugó]
    IS -->|TURNO_CAMBIADO| OP2[Jugador que recibe el turno]
    IS -->|JUGADOR_PASO| OP3[Oponente del que pasó]
    IS -->|LIDER_USADO| OP4[Oponente]
    IS -->|RONDA_RESUELTA| AB2[Ambos jugadores]
    IS -->|PARTIDA_TERMINADA| AB3[Ambos jugadores]
```
