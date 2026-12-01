import { useState, type InputHTMLAttributes, type ReactNode } from "react";
import { Icono } from "./Icono";

interface Props extends InputHTMLAttributes<HTMLInputElement> {
  id: string;
  label: string;
  error?: string;
  ayuda?: string;
  extra?: ReactNode;
}

/** Campo de formulario con su label, ayuda y error (asociados por aria-describedby). */
export function Campo({ id, label, error, ayuda, extra, ...input }: Props) {
  const nota = error ?? ayuda;
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <div className={`input-wrap ${extra ? "con-extra" : ""}`}>
        <input id={id} name={id} aria-invalid={error ? true : undefined} aria-describedby={nota ? `${id}-nota` : undefined} {...input} />
        {extra}
      </div>
      {nota && (
        <span id={`${id}-nota`} className={error ? "err" : "hint"}>
          {error && <Icono nombre="alerta" tam={14} />}{nota}
        </span>
      )}
    </div>
  );
}

/** Contraseña con botón para mostrarla u ocultarla. */
export function CampoPassword(props: Omit<Props, "type" | "extra">) {
  const [ver, setVer] = useState(false);
  return (
    <Campo {...props} type={ver ? "text" : "password"} extra={
      <button type="button" className="input-btn" aria-pressed={ver} aria-label="Mostrar contraseña" onClick={() => setVer(v => !v)}>
        <Icono nombre={ver ? "ojoNo" : "ojo"} />
      </button>
    } />
  );
}

/** Props para campos que guardan identificadores: sin autocorrección ni mayúscula automática. */
export const SIN_CORRECCION = { autoCapitalize: "none", autoCorrect: "off", spellCheck: false } as const;

/** Tras validar al enviar, lleva el foco al primer campo con error (las claves son los ids de los campos). */
export function enfocarPrimerError(errores: Record<string, string>) {
  const primero = Object.keys(errores).find(k => k !== "form");
  if (primero) document.getElementById(primero)?.focus();
}
