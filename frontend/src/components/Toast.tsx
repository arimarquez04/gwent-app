import { createContext, useCallback, useContext, useRef, useState, type ReactNode } from "react";

type Aviso = { texto: string; error: boolean };
type Avisar = (texto: string, opciones?: { error?: boolean }) => void;

const ToastContext = createContext<Avisar>(() => {});

export function ToastProvider({ children }: { children: ReactNode }) {
  const [aviso, setAviso] = useState<Aviso | null>(null);
  const timer = useRef<number | undefined>(undefined);

  const avisar = useCallback<Avisar>((texto, opciones) => {
    setAviso({ texto, error: !!opciones?.error });
    window.clearTimeout(timer.current);
    timer.current = window.setTimeout(() => setAviso(null), opciones?.error ? 5000 : 3200);
  }, []);

  return (
    <ToastContext.Provider value={avisar}>
      {children}
      {aviso && (
        <div className={`toast ${aviso.error ? "bad" : ""}`} role={aviso.error ? "alert" : "status"}>
          {aviso.texto}
        </div>
      )}
    </ToastContext.Provider>
  );
}

export const useToast = () => useContext(ToastContext);
