/**
 * Tema de color. "system" sigue al sistema operativo; "light"/"dark" lo fijan.
 * Se aplica en <meta name="color-scheme">, que styles.css traduce a la propiedad color-scheme;
 * todos los colores usan light-dark(). index.html aplica el valor guardado antes de pintar.
 */
export type Tema = "system" | "light" | "dark";

const CLAVE = "mesa-de-duelo.tema";

export function leerTema(): Tema {
  try {
    const t = localStorage.getItem(CLAVE);
    return t === "light" || t === "dark" ? t : "system";
  } catch {
    return "system";
  }
}

function pintar(t: Tema) {
  document.querySelector('meta[name="color-scheme"]')?.setAttribute("content", t === "system" ? "light dark" : t);
}

export function guardarTema(t: Tema) {
  try {
    if (t === "system") localStorage.removeItem(CLAVE);
    else localStorage.setItem(CLAVE, t);
  } catch {
    // Sin almacenamiento: el tema vale para esta pestaña.
  }
  pintar(t);
}

/** Si otra pestaña cambia el tema, esta lo sigue. */
export function seguirOtrasPestanas() {
  window.addEventListener("storage", e => { if (e.key === CLAVE) pintar(leerTema()); });
}
