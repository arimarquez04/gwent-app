import type { CartaCatalogo, CartaPartida } from "../api/types";
import { ABREV_FILA, claseFaccion, textoHabilidad } from "../lib/textos";

type CartaVista = CartaCatalogo | CartaPartida;

interface Props {
  carta: CartaVista;
  mini?: boolean;
  seleccionada?: boolean;
  marcada?: string;          // texto de una marca (por ejemplo "Cambiar")
  objetivo?: boolean;        // resaltada como objetivo elegible
  onClick?: () => void;
  disabled?: boolean;
  titulo?: string;
}

const esPartida = (c: CartaVista): c is CartaPartida => "esSlotLateral" in c;

/** Fuerza que se muestra: la transformada si la carta está transformada. */
export function fuerzaVisible(c: CartaVista): number | null {
  if (esPartida(c) && c.transformado && c.fuerzaTransformada != null) return c.fuerzaTransformada;
  return c.fuerza;
}

export function Carta({ carta, mini, seleccionada, marcada, objetivo, onClick, disabled, titulo }: Props) {
  const simbolo = carta.tipo === "CLIMA" ? "CLIMA" : carta.tipo === "ESPECIAL" ? "ESP" : carta.tipo === "LIDER" ? "LÍDER" : null;
  const heroe = carta.esHeroe && carta.tipo !== "LIDER";
  const transformada = esPartida(carta) && carta.transformado;
  const clases = ["card", claseFaccion(carta.faccion), mini && "mini", heroe && "heroe", seleccionada && "sel", objetivo && "objetivo", marcada && "mul"]
    .filter(Boolean).join(" ");
  const contenido = (
    <>
      {simbolo ? <span className="icon-sym">{simbolo}</span>
        : <span className={`fz ${transformada ? "up" : ""}`}>{fuerzaVisible(carta)}</span>}
      <span className="nm">{carta.nombre}</span>
      <span className="meta">
        {carta.fila && <span className="tag">{ABREV_FILA[carta.fila]}</span>}
        {heroe && <span>Héroe</span>}
      </span>
      {marcada && <span className="mark">{marcada}</span>}
    </>
  );
  const title = titulo ?? [carta.nombre, textoHabilidad(carta.habilidad)].filter(Boolean).join(" · ");
  if (onClick) {
    return <button type="button" className={clases} onClick={onClick} disabled={disabled} title={title} aria-pressed={seleccionada}>{contenido}</button>;
  }
  return <div className={clases} title={title}>{contenido}</div>;
}
