# ranking-service

Microservicio de tabla de posiciones global. Lee `gw_jugador` en modo **solo lectura** y calcula el ranking de jugadores ordenado por victorias.

**Puerto:** 8084 · **Path base:** `/ranking/v1`

---

## Endpoints

| Método | Path | Descripción |
|---|---|---|
| `GET` | `/ranking/v1/leaderboard?top=N` | Top N jugadores (default 10, max 100) |
| `GET` | `/ranking/v1/players/me` | Posición y stats del jugador autenticado |

---

## Arquitectura interna

```
BFF :8080  →  ranking-service :8084  →  MySQL gw_jugador (read-only)
```

- Mapea `gw_jugador` como entidad `@Immutable` (Hibernate no genera INSERT/UPDATE/DELETE).
- `ddl-auto: validate` — nunca modifica el esquema.
- No llama a ningún otro microservicio.

---

## Criterio de ordenación

```
1° victorias DESC   (primario)
2° nivel DESC       (desempate)
3° createdAt ASC    (quién llegó primero)
```

---

## Entidad de solo lectura

| Tabla | Campos leídos |
|---|---|
| `gw_jugador` | `user_id`, `apodo`, `avatar_url`, `nivel`, `victories`, `defeats`, `ties`, `created_at` |

---

## DTO de respuesta (`RankingEntryDTO`)

| Campo | Tipo | Descripción |
|---|---|---|
| `posicion` | int | Puesto 1-based calculado en el servicio |
| `jugadorId` | UUID | ID del jugador |
| `apodo` | String | Nombre de pantalla |
| `avatarUrl` | String (nullable) | URL del avatar |
| `nivel` | int | Nivel actual |
| `victorias` | int | Total victorias |
| `derrotas` | int | Total derrotas |
| `empates` | int | Total empates |
| `totalPartidas` | int | `victorias + derrotas + empates` |
| `tasaVictorias` | double | `victorias / totalPartidas` redondeado a 3 decimales; `0.0` si sin partidas |

---

## Sistema de logs

| Nivel | Contenido |
|---|---|
| `INFO` | Leaderboard solicitado (top solicitado, top efectivo, jugadores devueltos) |
| `INFO` | Rango de un jugador (apodo, posición, total jugadores, stats completos) |
| `DEBUG` | Detalle de cada entrada del leaderboard (posición, apodo, V/D/E, tasa) |
| `WARN` | Jugador no encontrado en `gw_jugador` |

### Ejemplo de salida

```
INFO  Leaderboard solicitado: top=10 (clamp→10) → 10 jugadores devueltos
DEBUG   #1 Ariel — V:25 D:3 E:2 tasa:0.833
DEBUG   #2 Jugador2 — V:18 D:7 E:1 tasa:0.692
...
INFO  Rango de Ariel: posicion=1 de 47 jugadores — V:25 D:3 E:2 tasa:0.833
```

### Configuración

```yaml
logging:
  level:
    com.arimar.gwent.rankingservice: DEBUG   # desarrollo
    # com.arimar.gwent.rankingservice: INFO  # producción
```
