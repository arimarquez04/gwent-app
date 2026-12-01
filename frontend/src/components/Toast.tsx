import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from "react";
import { Icono } from "./Icono";

type Aviso = { id: number; texto: string; error: boolean };
type Avisar = (texto: string, opciones?: { error?: boolean }) => void;

const ToastContext = createContext<Avisar>(() => {});
const MAX_VISIBLES = 3;

/**
 * Avisos breves sobre el resultado de una acción. Siempre en la misma región, se pueden cerrar,
 * y no se van solos mientras el puntero o el foco están encima. Se anuncian con ariaNotify o,
 * donde no existe, con regiones aria-live que ya están en la página.
 */
export function ToastProvider({ children }: { children: ReactNode }) {
  const [avisos, setAvisos] = useState<Aviso[]>([]);
  const [anuncio, setAnuncio] = useState({ normal: "", alto: "" });
  const sig = useRef(0);

  const quitar = useCallback((id: number) => setAvisos(a => a.filter(x => x.id !== id)), []);

  const avisar = useCallback<Avisar>((texto, opciones) => {
    const error = !!opciones?.error;
    const id = ++sig.current;
    setAvisos(a => [...a.slice(-(MAX_VISIBLES - 1)), { id, texto, error }]);
    const doc = document as Document & { ariaNotify?: (m: string, o?: { priority?: "normal" | "high" }) => void };
    if (doc.ariaNotify) doc.ariaNotify(texto, { priority: error ? "high" : "normal" });
    else setAnuncio(error ? { normal: "", alto: texto } : { normal: texto, alto: "" });
  }, []);

  return (
    <ToastContext.Provider value={avisar}>
      {children}
      <section className="toasts" aria-label="Notificaciones">
        {avisos.map(a => <Toast key={a.id} aviso={a} quitar={quitar} />)}
      </section>
      <div className="visually-hidden">
        <p aria-live="polite">{anuncio.normal}</p>
        <p aria-live="assertive">{anuncio.alto}</p>
      </div>
    </ToastContext.Provider>
  );
}

function Toast({ aviso, quitar }: { aviso: Aviso; quitar: (id: number) => void }) {
  const ref = useRef<HTMLDivElement>(null);
  const [pausa, setPausa] = useState(false);

  useEffect(() => {
    if (pausa) return;
    const t = window.setTimeout(() => quitar(aviso.id), aviso.error ? 8000 : 4500);
    return () => window.clearTimeout(t);
  }, [pausa, aviso, quitar]);

  function cerrar() {
    // Si el foco estaba en este aviso, pasa al siguiente o al contenido principal.
    if (ref.current?.contains(document.activeElement)) {
      const otro = ref.current.parentElement?.querySelector<HTMLElement>(`.toast:not([data-id="${aviso.id}"]) button`);
      (otro ?? document.getElementById("contenido"))?.focus();
    }
    quitar(aviso.id);
  }

  return (
    <div ref={ref} data-id={aviso.id} className={`toast ${aviso.error ? "bad" : ""}`}
      onPointerEnter={() => setPausa(true)} onPointerLeave={() => setPausa(false)}
      onFocus={() => setPausa(true)} onBlur={() => setPausa(false)}>
      <Icono nombre={aviso.error ? "alerta" : "check"} />
      <p>{aviso.texto}</p>
      <button type="button" className="icon-btn" aria-label="Cerrar aviso" onClick={cerrar}><Icono nombre="cerrar" tam={18} /></button>
    </div>
  );
}

export const useToast = () => useContext(ToastContext);
