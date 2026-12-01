import type { ReactNode } from "react";
import { Icono } from "./Icono";

/** Carga en curso: spinner sobre <progress> indeterminado, que los lectores de pantalla anuncian como ocupado. */
export function Cargando({ texto = "Cargando…" }: { texto?: string }) {
  return (
    <div className="estado">
      <progress className="spinner" aria-label={texto} />
      <p className="muted" role="status">{texto}</p>
    </div>
  );
}

export function ErrorCarga({ mensaje, reintentar }: { mensaje: string; reintentar?: () => void }) {
  return (
    <div className="panel vacio" role="alert">
      <span className="vacio-icono error"><Icono nombre="alerta" tam={26} /></span>
      <h2>No se pudo cargar</h2>
      <p>{mensaje}</p>
      {reintentar && <button type="button" className="btn" onClick={reintentar}><Icono nombre="recargar" />Reintentar</button>}
    </div>
  );
}

/** Estado vacío de una lista o sección, con una acción opcional. */
export function Vacio({ titulo, children, accion, sinPanel }: { titulo: string; children?: ReactNode; accion?: ReactNode; sinPanel?: boolean }) {
  return (
    <div className={`vacio ${sinPanel ? "" : "panel"}`}>
      <h2>{titulo}</h2>
      {children && <p>{children}</p>}
      {accion && <div className="row centro-row">{accion}</div>}
    </div>
  );
}
