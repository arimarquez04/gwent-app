import type { ErrorDTO } from "./types";

/** Error de la API con el status HTTP y el mensaje del ErrorDTO del backend. */
export class ApiError extends Error {
  readonly status: number;
  readonly path?: string;
  constructor(status: number, message: string, path?: string) {
    super(message);
    this.status = status;
    this.path = path;
  }
}

const TOKEN_KEY = "mesa-de-duelo.token";

function leerToken(): string | null {
  try {
    return localStorage.getItem(TOKEN_KEY);
  } catch {
    return null;
  }
}

let token: string | null = leerToken();
let alExpirar: (() => void) | null = null;

export function getToken(): string | null {
  return token;
}

export function setToken(nuevo: string | null): void {
  token = nuevo;
  try {
    if (nuevo) localStorage.setItem(TOKEN_KEY, nuevo);
    else localStorage.removeItem(TOKEN_KEY);
  } catch {
    // Sin almacenamiento (ventana privada, sitio bloqueado): la sesión dura lo que la pestaña.
  }
}

/** Se llama cuando el BFF responde 401 a una request con token: la sesión venció. */
export function onSesionVencida(fn: () => void): void {
  alExpirar = fn;
}

const MENSAJES_POR_STATUS: Record<number, string> = {
  400: "Revisá los datos: hay algo que el servidor no aceptó.",
  401: "Tu sesión no es válida. Volvé a iniciar sesión.",
  403: "No tenés permiso para hacer eso.",
  404: "No encontramos lo que buscabas.",
  409: "No se puede hacer en este momento.",
  422: "El servidor no aceptó la acción.",
  502: "Un servicio interno no respondió. Probá de nuevo en un momento.",
  503: "El servicio no está disponible. Probá de nuevo en un momento.",
};

/**
 * Llama al BFF. Devuelve el campo `data` del GenericResponseDTO, o undefined en un 204.
 * Lanza ApiError con el mensaje del ErrorDTO si la respuesta no es 2xx.
 */
export async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { Accept: "application/json" };
  if (body !== undefined) headers["Content-Type"] = "application/json";
  const enviado = token;
  if (enviado) headers.Authorization = `Bearer ${enviado}`;

  let res: Response;
  try {
    res = await fetch(path, { method, headers, body: body !== undefined ? JSON.stringify(body) : undefined });
  } catch {
    throw new ApiError(0, "No hay conexión con el servidor. Revisá que el BFF esté levantado.");
  }

  if (res.status === 204) return undefined as T;

  const texto = await res.text();
  let json: unknown = null;
  if (texto) {
    try {
      json = JSON.parse(texto);
    } catch {
      json = null;
    }
  }

  if (!res.ok) {
    const err = (json ?? {}) as ErrorDTO & { data?: ErrorDTO };
    const mensaje = err.message ?? err.data?.message ?? MENSAJES_POR_STATUS[res.status] ?? `Error ${res.status}`;
    if (res.status === 401 && enviado) alExpirar?.();
    throw new ApiError(res.status, mensaje, err.path);
  }

  const envoltorio = json as { data?: T } | null;
  return (envoltorio && "data" in envoltorio ? envoltorio.data : (json as T)) as T;
}

export function mensajeDe(e: unknown): string {
  if (e instanceof ApiError) return e.message;
  if (e instanceof Error) return e.message;
  return "Ocurrió un error inesperado.";
}
