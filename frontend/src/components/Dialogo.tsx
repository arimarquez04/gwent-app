import { useEffect, useId, useRef, type ReactNode } from "react";
import { Icono } from "./Icono";

interface Props {
  abierto: boolean;
  titulo: string;
  onCerrar: () => void;
  children: ReactNode;
  ancho?: "sm" | "lg";
}

/**
 * Diálogo modal nativo (<dialog> + showModal): el navegador vuelve inerte la página, contiene el foco,
 * cierra con Esc y devuelve el foco al control que lo abrió. El foco inicial va al elemento con data-autofocus.
 */
export function Dialogo({ abierto, titulo, onCerrar, children, ancho = "sm" }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();

  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (abierto && !d.open) {
      d.showModal();
      d.querySelector<HTMLElement>("[data-autofocus]")?.focus();
    } else if (!abierto && d.open) {
      d.close();
    }
  }, [abierto]);

  return (
    <dialog ref={ref} className={`dialogo ${ancho}`} aria-labelledby={id} onClose={() => abierto && onCerrar()}>
      {abierto && (
        <>
          <header className="dialogo-head">
            <h1 id={id}>{titulo}</h1>
            <button type="button" className="icon-btn" aria-label="Cerrar" onClick={onCerrar}><Icono nombre="cerrar" /></button>
          </header>
          {children}
        </>
      )}
    </dialog>
  );
}

/** Confirmación de una acción. El foco arranca en Cancelar, la opción segura. */
export function Confirmar({ abierto, titulo, mensaje, confirmar, peligro, onConfirmar, onCancelar }: {
  abierto: boolean; titulo: string; mensaje: ReactNode; confirmar: string; peligro?: boolean;
  onConfirmar: () => void; onCancelar: () => void;
}) {
  return (
    <Dialogo abierto={abierto} titulo={titulo} onCerrar={onCancelar}>
      <div className="dialogo-body"><p>{mensaje}</p></div>
      <div className="dialogo-acciones">
        <button type="button" className="btn" data-autofocus onClick={onCancelar}>Cancelar</button>
        <button type="button" className={`btn ${peligro ? "danger solid" : "primary"}`} onClick={onConfirmar}>{confirmar}</button>
      </div>
    </Dialogo>
  );
}
