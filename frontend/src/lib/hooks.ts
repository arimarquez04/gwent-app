import { useCallback, useEffect, useRef, useState } from "react";
import { mensajeDe } from "../api/http";
import { perfilApi } from "../api/endpoints";

/** Carga asíncrona con estado de carga y error, y una función para recargar. */
export function useCarga<T>(cargar: () => Promise<T>, deps: unknown[] = []) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [cargando, setCargando] = useState(true);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const fn = useCallback(cargar, deps);

  const recargar = useCallback(async () => {
    setCargando(true);
    try {
      setData(await fn());
      setError(null);
    } catch (e) {
      setError(mensajeDe(e));
    } finally {
      setCargando(false);
    }
  }, [fn]);

  useEffect(() => { void recargar(); }, [recargar]);
  return { data, setData, error, cargando, recargar };
}

const cacheApodos = new Map<string, string>();

/** Apodos de jugadores por id (GET /api/players/{id}), con caché en memoria. */
export function useApodos(ids: string[]): Record<string, string> {
  const [apodos, setApodos] = useState<Record<string, string>>(() =>
    Object.fromEntries(ids.filter(id => cacheApodos.has(id)).map(id => [id, cacheApodos.get(id)!])));
  const clave = [...new Set(ids)].sort().join(",");

  useEffect(() => {
    let vivo = true;
    const faltan = clave ? clave.split(",").filter(id => !cacheApodos.has(id)) : [];
    Promise.all(faltan.map(id => perfilApi.publico(id)
      .then(p => cacheApodos.set(id, p.apodo))
      .catch(() => cacheApodos.set(id, "Jugador"))))
      .then(() => {
        if (vivo && clave) setApodos(Object.fromEntries(clave.split(",").map(id => [id, cacheApodos.get(id) ?? "Jugador"])));
      });
    return () => { vivo = false; };
  }, [clave]);

  return apodos;
}

/**
 * Ejecuta fn cada `ms` mientras `activo` sea true. Con la pestaña oculta no consulta;
 * al volver a verla consulta enseguida, así la información no queda vieja.
 */
export function useIntervalo(fn: () => void, ms: number, activo: boolean) {
  const ref = useRef(fn);
  useEffect(() => { ref.current = fn; });
  useEffect(() => {
    if (!activo) return;
    const visible = () => document.visibilityState === "visible";
    const id = window.setInterval(() => { if (visible()) ref.current(); }, ms);
    const alVolver = () => { if (visible()) ref.current(); };
    document.addEventListener("visibilitychange", alVolver);
    return () => {
      window.clearInterval(id);
      document.removeEventListener("visibilitychange", alVolver);
    };
  }, [ms, activo]);
}

/** Título de la pestaña por sección, para el historial y los lectores de pantalla. */
export function useTitulo(titulo: string) {
  useEffect(() => { document.title = titulo ? `${titulo} · Mesa de Duelo` : "Mesa de Duelo"; }, [titulo]);
}
