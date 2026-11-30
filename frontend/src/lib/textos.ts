import type { Fila, FilaCampo } from "../api/types";

/** Mínimo de unidades para activar un mazo: gwent.mazos.min-unidades en ingame-service. El backend valida igual. */
export const MIN_UNIDADES = 22;
/** Máximo de mazos por facción (MazoService.MAX_MAZOS_POR_FACCION). */
export const MAX_MAZOS_POR_FACCION = 3;

/** "REINO_DEL_NORTE" → "Reino del norte". Las facciones vienen del backend; acá solo se formatean. */
export function nombreFaccion(f: string): string {
  if (!f) return "";
  const t = f.toLowerCase().replace(/_/g, " ");
  return t.charAt(0).toUpperCase() + t.slice(1);
}

const COLOR_FACCION: Record<string, number> = {
  REINO_DEL_NORTE: 1, NILFGAARD: 2, MONSTRUOS: 3, SCOIA_TAEL: 4, SKELLIGE: 5,
};
/** Clase CSS con el color de la facción (f-1 … f-5; f-0 para neutral o desconocida). */
export function claseFaccion(f: string): string {
  return `f-${COLOR_FACCION[f] ?? 0}`;
}

export const NOMBRE_FILA: Record<Fila, string> = {
  CUERPO_A_CUERPO: "Cuerpo a cuerpo",
  DISTANCIA: "Distancia",
  ASEDIO: "Asedio",
  AGIL: "Ágil",
};
export const ABREV_FILA: Record<Fila, string> = { CUERPO_A_CUERPO: "CC", DISTANCIA: "DI", ASEDIO: "AS", AGIL: "CC/DI" };
export const FILAS_CAMPO: FilaCampo[] = ["CUERPO_A_CUERPO", "DISTANCIA", "ASEDIO"];

/** Habilidades del enum HabilidadCarta de ingame-service. */
export const HABILIDAD: Record<string, string> = {
  NINGUNA: "",
  ESPIA: "Espía: va al campo rival y robás 2",
  MEDICO: "Médico: revive una unidad de tu cementerio",
  MUSTER: "Reunión: trae sus copias del mazo",
  DECOY: "Señuelo: devuelve una unidad tuya a la mano",
  CLIMA_LIMPIO: "Despeja todo el clima",
  SCORCH: "Quema las unidades más fuertes",
  SCORCH_FILA: "Quema la unidad rival más fuerte de su fila",
  BERSERKER: "Berserker: se transforma con Mardroeme",
  MARDROEME: "Transforma a los berserkers de la fila",
  ENLACE_APRETADO: "Vínculo: se multiplica con sus copias",
  VINCULO_ESTRECHO: "Vínculo: se multiplica con sus copias",
  REFUERZO_MORAL: "Moral: +1 al resto de la fila",
  CUERNO_DEL_COMANDANTE: "Duplica una fila",
  TORMENTA_SKELLIGE: "Clima en distancia y asedio",
  ESCUDO_IMPENETRABLE: "Escudo",
  LIDER_CLEAR_WEATHER: "Despeja todo el clima",
  LIDER_PICK_FOG: "Juega una niebla de tu mazo",
  LIDER_PICK_RAIN: "Juega una lluvia de tu mazo",
  LIDER_PICK_FROST: "Juega una escarcha de tu mazo",
  LIDER_STEAL_GRAVEYARD: "Robá una carta del cementerio rival",
  LIDER_RESTORE_GRAVEYARD: "Recuperá una carta de tu cementerio",
  LIDER_DISCARD_DRAW: "Descartá 2 cartas y robá 1",
  LIDER_SCORCH_CAC: "Quema en el cuerpo a cuerpo rival",
  LIDER_SCORCH_RANGED: "Quema en la distancia rival",
  LIDER_REVEAL_HAND: "Revela 3 cartas de la mano rival",
  LIDER_SHUFFLE_GRAVEYARDS: "Devuelve los cementerios a los mazos",
  LIDER_DOUBLE_CAC: "Duplica tu cuerpo a cuerpo",
  LIDER_DOUBLE_RANGED: "Duplica tu distancia",
  LIDER_DOUBLE_SIEGE: "Duplica tu asedio",
  LIDER_DOUBLE_SPIES: "Duplica a los espías",
  LIDER_HALF_WEATHER: "El clima te afecta a la mitad",
  LIDER_CANCEL_LEADER: "Anula los líderes (automático)",
  LIDER_DRAW_EXTRA: "Robás una carta extra (automático)",
};
export const textoHabilidad = (h: string) => HABILIDAD[h] ?? h;

/** Líderes que se activan solos: el backend responde 422 si se intenta usarlos. */
export const LIDER_AUTOMATICO = new Set(["LIDER_CANCEL_LEADER", "LIDER_DRAW_EXTRA", "NINGUNA"]);
