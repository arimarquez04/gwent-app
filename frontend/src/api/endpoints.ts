import { request } from "./http";
import type {
  CartaCatalogo, CartaJugador, CreateMazoRequest, JugarCartaRequest, Mazo, Partida, PlayerProfile,
  RankingEntry, RegisterRequest, Solicitud, TokenResponse, UpdateMazoRequest, UsarLiderRequest,
} from "./types";

// Un módulo por recurso del BFF. Las rutas son las de los *GatewayController de bff-service.

export const authApi = {
  login: (identifier: string, password: string) =>
    request<TokenResponse>("POST", "/api/v1/auth/login", { identifier, password }),
  register: (req: RegisterRequest) => request<TokenResponse>("POST", "/api/v1/auth/register", req),
  cambiarPassword: (currentPassword: string, newPassword: string) =>
    request<string>("PATCH", "/api/v1/auth/password", { currentPassword, newPassword }),
};

export const perfilApi = {
  yo: () => request<PlayerProfile>("GET", "/api/players/me"),
  actualizar: (cambios: { apodo?: string; avatarUrl?: string }) => request<PlayerProfile>("PATCH", "/api/players/me", cambios),
  publico: (id: string) => request<PlayerProfile>("GET", `/api/players/${id}`),
};

export const cartasApi = {
  catalogo: () => request<CartaCatalogo[]>("GET", "/api/v1/cards"),
  mias: () => request<CartaJugador[]>("GET", "/api/v1/players/me/cards"),
  desbloquear: (cardIds: number[]) => request<CartaJugador[]>("POST", "/api/v1/players/me/cards", { cardIds }),
};

export const mazosApi = {
  listar: () => request<Mazo[]>("GET", "/api/v1/players/me/mazos"),
  obtener: (id: number) => request<Mazo>("GET", `/api/v1/players/me/mazos/${id}`),
  crear: (req: CreateMazoRequest) => request<Mazo>("POST", "/api/v1/players/me/mazos", req),
  actualizar: (id: number, req: UpdateMazoRequest) => request<Mazo>("PUT", `/api/v1/players/me/mazos/${id}`, req),
  activar: (id: number) => request<Mazo>("PATCH", `/api/v1/players/me/mazos/${id}/activate`),
  borrar: (id: number) => request<void>("DELETE", `/api/v1/players/me/mazos/${id}`),
};

export const solicitudesApi = {
  recibidas: () => request<Solicitud[]>("GET", "/api/v1/solicitudes/recibidas"),
  enviadas: () => request<Solicitud[]>("GET", "/api/v1/solicitudes/enviadas"),
  crear: (oponenteId: string, mazoId: number) => request<Solicitud>("POST", "/api/v1/solicitudes", { oponenteId, mazoId }),
  aceptar: (id: number, mazoId: number) => request<Solicitud>("POST", `/api/v1/solicitudes/${id}/aceptar`, { mazoId }),
  rechazar: (id: number) => request<Solicitud>("POST", `/api/v1/solicitudes/${id}/rechazar`),
  cancelar: (id: number) => request<Solicitud>("POST", `/api/v1/solicitudes/${id}/cancelar`),
};

export const partidasApi = {
  /** 404 si el jugador no tiene una partida en curso */
  activa: () => request<Partida>("GET", "/api/v1/partidas/activa"),
  obtener: (id: number) => request<Partida>("GET", `/api/v1/partidas/${id}`),
  mulligan: (id: number, cartaPartidaIds: number[]) => request<Partida>("POST", `/api/v1/partidas/${id}/mulligan`, { cartaPartidaIds }),
  jugarCarta: (id: number, req: JugarCartaRequest) => request<Partida>("POST", `/api/v1/partidas/${id}/jugar-carta`, req),
  pasar: (id: number) => request<Partida>("POST", `/api/v1/partidas/${id}/pasar`),
  usarLider: (id: number, req?: UsarLiderRequest) => request<Partida>("POST", `/api/v1/partidas/${id}/usar-lider`, req),
  abandonar: (id: number) => request<Partida>("POST", `/api/v1/partidas/${id}/abandonar`),
};

export const rankingApi = {
  leaderboard: (top = 100) => request<RankingEntry[]>("GET", `/api/v1/ranking/leaderboard?top=${top}`),
  yo: () => request<RankingEntry>("GET", "/api/v1/ranking/me"),
};
