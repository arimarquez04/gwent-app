// Espejo de los DTOs del BFF (bff-service/src/main/java/com/arimar/gwent/bff/dto).
// Las fechas llegan como string ISO y los UUID como string.

export type Faccion = string; // REINO_DEL_NORTE, NILFGAARD, MONSTRUOS, SCOIA_TAEL, SKELLIGE, NEUTRAL...
export type TipoCarta = "UNIDAD" | "CLIMA" | "ESPECIAL" | "LIDER";
export type Fila = "CUERPO_A_CUERPO" | "DISTANCIA" | "ASEDIO" | "AGIL";
export type FilaCampo = Exclude<Fila, "AGIL">;

export interface ErrorDTO {
  serviceOrigin?: string;
  status?: number;
  path?: string;
  message?: string;
  type?: string;
}

export interface TokenResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
}

export interface RegisterRequest {
  username: string;
  password: string;
  email: string;
  gameId: string;
  tag: string;
}

export interface PlayerProfile {
  userId: string;
  apodo: string;
  avatarUrl: string | null;
  nivel: number;
  victorias: number;
  derrotas: number;
  empates: number;
  createdAt: string;
}

export interface CartaCatalogo {
  id: number;
  nombre: string;
  faccion: Faccion;
  tipo: TipoCarta;
  fila: Fila | null;
  fuerza: number | null;
  habilidad: string;
  esHeroe: boolean;
  maxCopias: number;
  imagenUrl: string | null;
}

export interface CartaJugador {
  id: number;
  cantidad: number;
  unlockedAt: string;
  carta: CartaCatalogo;
}

export interface MazoCarta {
  cartaCatalogoId: number;
  cantidad: number;
  carta: CartaCatalogo;
}

export interface Mazo {
  id: number;
  nombre: string;
  faccion: Faccion;
  estado: "ACTIVO" | "INACTIVO";
  lider: CartaCatalogo | null;
  cartas: MazoCarta[];
  totalUnidades: number;
  createdAt: string;
  modifiedAt: string | null;
}

export interface MazoCartaEntrada {
  cartaCatalogoId: number;
  cantidad: number;
}

export interface CreateMazoRequest {
  nombre: string;
  faccion: Faccion;
  liderId: number | null;
  cardEntries: MazoCartaEntrada[];
}

export interface UpdateMazoRequest {
  nombre?: string;
  /** null = no cambia; -1 = quita el líder */
  liderId?: number | null;
  /** null = no cambia; si viene, reemplaza todas las cartas */
  cardEntries?: MazoCartaEntrada[] | null;
}

export interface CartaPartida {
  id: number;
  cartaCatalogoId: number;
  nombre: string;
  faccion: Faccion;
  tipo: TipoCarta;
  fila: Fila | null;
  fuerza: number | null;
  fuerzaTransformada: number | null;
  habilidad: string;
  esHeroe: boolean;
  transformado: boolean;
  esSlotLateral: boolean;
  imagenUrl: string | null;
}

export interface Tablero {
  cuerpoACuerpo: CartaPartida[];
  distancia: CartaPartida[];
  asedio: CartaPartida[];
  fuerzaCuerpoACuerpo: number;
  fuerzaDistancia: number;
  fuerzaAsedio: number;
  slotLateralCuerpoACuerpo: CartaPartida | null;
  slotLateralDistancia: CartaPartida | null;
  slotLateralAsedio: CartaPartida | null;
}

export interface JugadorPartida {
  jugadorId: string;
  vidas: number;
  paso: boolean;
  mulliganCompleto: boolean;
  /** null para el oponente: su mano no se muestra */
  mano: CartaPartida[] | null;
  manoCount: number;
  mazoCount: number;
  tablero: Tablero;
  cementerio: CartaPartida[];
  fuerzaTotal: number;
  lider: CartaPartida | null;
  liderUsado: boolean;
  cartasReveladas: CartaPartida[] | null;
}

export interface Ronda {
  numeroRonda: number;
  miPuntaje: number;
  puntajeOponente: number;
  ganadorId: string | null;
  empate: boolean;
}

export type EstadoPartida = "MULLIGAN" | "EN_CURSO" | "TERMINADA";

export interface Partida {
  id: number;
  estado: EstadoPartida;
  rondaActual: number;
  esMiTurno: boolean;
  yo: JugadorPartida;
  oponente: JugadorPartida;
  rondas: Ronda[];
  climaEnCampo: CartaPartida[];
  ganadorId: string | null;
  abandonadaPor: string | null;
  empate: boolean;
  createdAt: string;
  finishedAt: string | null;
}

export interface JugarCartaRequest {
  cartaPartidaId: number;
  fila?: FilaCampo | null;
  reviveCartaId?: number | null;
  reviveFila?: FilaCampo | null;
  targetCartaId?: number | null;
}

export interface UsarLiderRequest {
  targetCartaPartidaId?: number | null;
  descartarIds?: number[] | null;
}

export interface Solicitud {
  id: number;
  jugadorCreadorId: string;
  jugadorOponenteId: string;
  mazoCreadorId: number;
  mazoOponenteId: number | null;
  estado: "PENDIENTE" | "ACEPTADA" | "RECHAZADA" | "CANCELADA";
  partidaId: number | null;
  createdAt: string;
  modifiedAt: string | null;
}

export interface RankingEntry {
  posicion: number;
  jugadorId: string;
  apodo: string;
  avatarUrl: string | null;
  nivel: number;
  victorias: number;
  derrotas: number;
  empates: number;
  totalPartidas: number;
  tasaVictorias: number;
}
