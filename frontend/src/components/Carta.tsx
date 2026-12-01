import type { CartaCatalogo, CartaPartida } from "../api/types";
import { ABREV_FILA, claseFaccion, NOMBRE_FILA, textoHabilidad } from "../lib/textos";

type CartaVista = CartaCatalogo | CartaPartida;

interface Props {
  carta: CartaVista;
  mini?: boolean;
  seleccionada?: boolean;
  marcada?: string;          // texto de una marca (por ejemplo "Cambiar")
  objetivo?: boolean;        // resaltada como objetivo elegible
  onClick?: () => void;
  disabled?: boolean;
  autoFoco?: boolean;        // recibe el foco al abrir el diálogo que la contiene
}

const esPartida = (c: CartaVista): c is CartaPartida => "esSlotLateral" in c;

/** Fuerza que se muestra: la transformada si la carta está transformada. */
export function fuerzaVisible(c: CartaVista): number | null {
  if (esPartida(c) && c.transformado && c.fuerzaTransformada != null) return c.fuerzaTransformada;
  return c.fuerza;
}

const SIMBOLO: Partial<Record<string, string>> = { CLIMA: "Clima", ESPECIAL: "Esp.", LIDER: "Líder" };

/** Etiqueta corta de la habilidad para el frente de la carta: "Espía: va al campo…" → "Espía". */
function habilidadCorta(h: string): string {
  const t = textoHabilidad(h);
  return t.includes(":") ? t.split(":")[0] : "";
}

export function Carta({ carta, mini, seleccionada, marcada, objetivo, onClick, disabled, autoFoco }: Props) {
  const simbolo = SIMBOLO[carta.tipo];
  const heroe = carta.esHeroe && carta.tipo !== "LIDER";
  const transformada = esPartida(carta) && carta.transformado;
  const fuerza = fuerzaVisible(carta);
  const corta = habilidadCorta(carta.habilidad);
  const clases = ["card", claseFaccion(carta.faccion), mini && "mini", heroe && "heroe", seleccionada && "sel", objetivo && "objetivo", marcada && "marcada"]
    .filter(Boolean).join(" ");

  const descripcion = [
    carta.nombre,
    simbolo ? simbolo : `fuerza ${fuerza}`,
    carta.fila && NOMBRE_FILA[carta.fila],
    heroe && "héroe",
    textoHabilidad(carta.habilidad),
    marcada,
  ].filter(Boolean).join(", ");

  const contenido = (
    <>
      <span className="card-top">
        {simbolo ? <span className="card-sym">{simbolo}</span>
          : <span className={`fz ${transformada ? "up" : ""}`}>{fuerza}</span>}
        {carta.fila && <span className="tag">{ABREV_FILA[carta.fila]}</span>}
      </span>
      <span className="nm">{carta.nombre}</span>
      <span className="meta">
        {heroe && <span className="heroe-tag">Héroe</span>}
        {corta && <span>{corta}</span>}
      </span>
      {marcada && <span className="mark">{marcada}</span>}
    </>
  );

  if (onClick) {
    return (
      <button type="button" className={clases} onClick={onClick} disabled={disabled} title={descripcion}
        aria-label={descripcion} aria-pressed={seleccionada ?? undefined} data-autofocus={autoFoco || undefined}>
        {contenido}
      </button>
    );
  }
  return <div className={clases} title={descripcion}>{contenido}</div>;
}
