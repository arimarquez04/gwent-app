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
  const montado = useRef(true);

  useEffect(() => {
    montado.current = true;
    const faltan = clave ? clave.split(",").filter(id => !cacheApodos.has(id)) : [];
    Promise.all(faltan.map(id => perfilApi.publico(id)
      .then(p => cacheApodos.set(id, p.apodo))
      .catch(() => cacheApodos.set(id, "Jugador"))))
      .then(() => {
        if (montado.current && clave) setApodos(Object.fromEntries(clave.split(",").map(id => [id, cacheApodos.get(id) ?? "Jugador"])));
      });
    return () => { montado.current = false; };
  }, [clave]);

  return apodos;
}

/** Ejecuta fn cada `ms` mientras `activo` sea true. */
export function useIntervalo(fn: () => void, ms: number, activo: boolean) {
  const ref = useRef(fn);
  ref.current = fn;
  useEffect(() => {
    if (!activo) return;
    const id = window.setInterval(() => ref.current(), ms);
    return () => window.clearInterval(id);
  }, [ms, activo]);
}
