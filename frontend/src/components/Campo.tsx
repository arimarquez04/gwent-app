import type { InputHTMLAttributes } from "react";

interface Props extends InputHTMLAttributes<HTMLInputElement> {
  id: string;
  label: string;
  error?: string;
  ayuda?: string;
}

/** Campo de formulario con su label, ayuda y error. */
export function Campo({ id, label, error, ayuda, ...input }: Props) {
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <input id={id} name={id} aria-invalid={error ? true : undefined} aria-describedby={`${id}-nota`} {...input} />
      {(error || ayuda) && <span id={`${id}-nota`} className={error ? "err" : "hint"}>{error ?? ayuda}</span>}
    </div>
  );
}

export function Cargando({ texto = "Cargando…" }: { texto?: string }) {
  return <p className="muted" role="status">{texto}</p>;
}

export function ErrorCarga({ mensaje, reintentar }: { mensaje: string; reintentar?: () => void }) {
  return (
    <div className="panel empty" role="alert">
      <h2>No se pudo cargar</h2>
      <p>{mensaje}</p>
      {reintentar && <button className="btn" onClick={reintentar}>Reintentar</button>}
    </div>
  );
}
