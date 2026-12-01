import type { CartaPartida, FilaCampo, Partida, Tablero } from "../../api/types";

/** Cada cuánto se consulta la partida mientras no le toca actuar al jugador (el backend no tiene WebSockets). */
export const POLLING_MS = 2500;

const CAMPOS: Record<FilaCampo, { cartas: keyof Tablero; fuerza: keyof Tablero; slot: keyof Tablero }> = {
  CUERPO_A_CUERPO: { cartas: "cuerpoACuerpo", fuerza: "fuerzaCuerpoACuerpo", slot: "slotLateralCuerpoACuerpo" },
  DISTANCIA: { cartas: "distancia", fuerza: "fuerzaDistancia", slot: "slotLateralDistancia" },
  ASEDIO: { cartas: "asedio", fuerza: "fuerzaAsedio", slot: "slotLateralAsedio" },
};
export const ORDEN_RIVAL: FilaCampo[] = ["ASEDIO", "DISTANCIA", "CUERPO_A_CUERPO"];
export const ORDEN_PROPIO: FilaCampo[] = ["CUERPO_A_CUERPO", "DISTANCIA", "ASEDIO"];

export const filaDe = (t: Tablero, f: FilaCampo) => ({
  cartas: t[CAMPOS[f].cartas] as CartaPartida[],
  fuerza: t[CAMPOS[f].fuerza] as number,
  slot: t[CAMPOS[f].slot] as CartaPartida | null,
});

/** Filas con clima: cada carta de clima afecta su fila; la tormenta de Skellige, distancia y asedio. */
export function filasConClima(clima: CartaPartida[]): Set<FilaCampo> {
  const s = new Set<FilaCampo>();
  for (const c of clima) {
    if (c.habilidad === "TORMENTA_SKELLIGE") { s.add("DISTANCIA"); s.add("ASEDIO"); }
    else if (c.fila && c.fila !== "AGIL") s.add(c.fila);
  }
  return s;
}

export const revivibles = (cem: CartaPartida[]) => cem.filter(c => c.tipo === "UNIDAD" && !c.esHeroe);

/** Jugada en preparación: la carta elegida y lo que falta decidir antes de enviarla. */
export type Jugada =
  | { paso: "fila"; carta: CartaPartida; opciones: FilaCampo[] }
  | { paso: "objetivo"; carta: CartaPartida }
  | { paso: "revive"; carta: CartaPartida; fila: FilaCampo }
  | { paso: "reviveFila"; carta: CartaPartida; fila: FilaCampo; revive: CartaPartida };

export type ModoLider = null | "robar" | "restaurar" | "descartar";

/** Texto de ayuda según el momento de la partida: qué está pasando y qué puede hacer el jugador. */
export function textoEstado(p: Partida, s: {
  enMulligan: boolean; miTurno: boolean; jugada: Jugada | null; modoLider: ModoLider; rival: string; descartes: number; mulligan: number;
}): string {
  if (p.estado === "TERMINADA") return "La partida terminó.";
  if (s.enMulligan) return `Elegí hasta 2 cartas para cambiar (${s.mulligan}/2). Es la única vez que podés cambiar cartas.`;
  if (p.estado === "MULLIGAN") return `Esperando a que ${s.rival} termine de cambiar cartas…`;
  if (s.modoLider === "descartar") return `Elegí 2 cartas de tu mano para descartar (${s.descartes}/2).`;
  if (s.modoLider) return "Elegí una carta del cementerio.";
  if (s.jugada?.paso === "fila") return `¿En qué fila jugás ${s.jugada.carta.nombre}? Tocá una fila resaltada.`;
  if (s.jugada?.paso === "objetivo") return "Tocá la unidad tuya que el señuelo devuelve a la mano (no héroes).";
  if (s.jugada?.paso === "reviveFila") return `¿En qué fila revive ${s.jugada.revive.nombre}?`;
  if (s.jugada?.paso === "revive") return "Elegí a quién revivir o seguí sin revivir.";
  if (p.yo.paso) return `Pasaste. ${s.rival} sigue jugando hasta pasar; se actualiza solo.`;
  if (s.miTurno) return p.oponente.paso ? `${s.rival} pasó. Jugá cartas o pasá para cerrar la ronda.` : "Tu turno: tocá una carta de tu mano o pasá la ronda.";
  return `Turno de ${s.rival}. La mesa se actualiza sola.`;
}
