# Mesa de Duelo (frontend)

Cliente web del backend Gwent MS. React 19 + Vite + TypeScript, sin librerías de UI. Habla solo con el BFF (`/api/**`).

## Cómo correrlo

Requisitos: Node 20 o superior, y los servicios del backend levantados (BFF en el 8080, más auth, jugador, ingame, solicitud y ranking).

```bash
npm install
npm run dev        # http://localhost:5173
```

En desarrollo, Vite reenvía `/api` al BFF (`vite.config.ts`), así que no hace falta CORS. Si el BFF no está en `localhost:8080`:

```bash
BFF_URL=http://otra-maquina:8080 npm run dev
```

Otros scripts: `npm run typecheck`, `npm run build` (typecheck + build a `dist/`), `npm run preview`.

## Qué cubre

| Sección | Qué hace | Endpoints del BFF |
|---|---|---|
| Acceso | Registro y login; el token se guarda en `localStorage` | `/api/v1/auth/register`, `/api/v1/auth/login` |
| Perfil | Apodo, avatar, estadísticas, puesto en el ranking, cambio de contraseña | `/api/players/me`, `/api/v1/ranking/me`, `/api/v1/auth/password` |
| Colección | Catálogo con filtros y desbloqueo de copias | `/api/v1/cards`, `/api/v1/players/me/cards` |
| Mazos | Hasta 3 por facción, editor con límite de copias y mínimo de unidades, activar y borrar | `/api/v1/players/me/mazos/**` |
| Desafíos | Recibidos y enviados; desafiar a un jugador del ranking; aceptar eligiendo un mazo activo | `/api/v1/solicitudes/**`, `/api/v1/ranking/leaderboard` |
| Partida | Mulligan, jugar cartas (filas, señuelo, médico, cuerno y Mardroeme), líder, pasar, abandonar | `/api/v1/partidas/**` |

## Decisiones

- **Polling en la partida:** el backend no tiene WebSockets, así que la mesa consulta la partida cada 2,5 s mientras no le toca actuar al jugador (`POLLING_MS` en `src/pages/PartidaPage.tsx`).
- **Partida en curso:** `/partida` usa `GET /api/v1/partidas/activa`; `/partida/:id` abre una partida concreta.
- **Elegir rival:** no hay búsqueda de jugadores por `gameId#tag`, así que el rival se elige del ranking global (hasta 100 jugadores).
- **Apodos:** las solicitudes solo traen ids; los apodos se piden a `/api/players/{id}` y se cachean en memoria.
- **Reglas duplicadas a propósito:** `MIN_UNIDADES` y `MAX_MAZOS_POR_FACCION` (`src/lib/textos.ts`) solo sirven para avisar antes de enviar; el backend valida igual. Si cambia `gwent.mazos.min-unidades`, actualizar la constante.
- **Sesión vencida:** un 401 con token cierra la sesión y vuelve al login.

## Producción

Servir `dist/` desde el mismo origen que el BFF (por ejemplo, detrás del mismo proxy) o habilitar CORS en `bff-service` para el origen del frontend. Hoy el BFF no tiene CORS configurado.

## Estructura

```
src/
  api/          http.ts (fetch + errores), endpoints.ts (un objeto por recurso), types.ts (espejo de los DTOs del BFF)
  auth/         AuthContext: token, claims del JWT, login/registro/logout
  components/   Layout, Carta, Campo (+ CampoPassword), Dialogo (+ Confirmar), Toast, Estados (carga/vacío/error), Avatar, Icono
  lib/          hooks (carga, apodos, intervalo, título), textos (facciones, filas, habilidades), tema (claro/oscuro/sistema)
  pages/        una página por sección; partida/ separa la mesa (PartidaPage), sus piezas y las reglas de UI
  styles.css    design system: tokens con light-dark(), escala de espaciado/tipografía, componentes y la mesa
```

## Diseño

- **Tema:** sigue al sistema; en Perfil → Apariencia se puede fijar claro u oscuro (se guarda en este navegador). Los colores son tokens con `light-dark()` en `:root`; el tema se aplica con `<meta name="color-scheme">` (un script en `index.html` lo pone antes de pintar).
- **Diálogos:** `<dialog>` nativo con `showModal()` (foco, Esc y página inerte los da el navegador). Confirmaciones destructivas: componente `Confirmar`, con el foco en Cancelar.
- **Navegación:** en pantallas de menos de 760 px el mismo `<nav>` pasa a barra de pestañas fija abajo.
- **Polling:** con la pestaña oculta la partida no consulta al servidor; al volver consulta enseguida.
