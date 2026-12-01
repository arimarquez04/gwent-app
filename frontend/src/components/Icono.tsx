import type { ReactNode } from "react";

// Íconos de trazo propios (24×24). Siempre decorativos: el nombre accesible lo da el texto o el aria-label del control.
const TRAZOS = {
  partida: <><rect x="3" y="5" width="18" height="14" rx="2.5" /><path d="M3 12h18" /><circle cx="12" cy="12" r="2.5" /></>,
  desafios: <><path d="M4 4l10 10M20 4 10 14" /><path d="M6.5 15.5 4 18l2 2 2.5-2.5M17.5 15.5 20 18l-2 2-2.5-2.5" /><path d="M8 13l3 3M16 13l-3 3" /></>,
  mazos: <><rect x="7" y="3" width="12" height="16" rx="2" /><path d="M4 7v11a3 3 0 0 0 3 3h9" /></>,
  coleccion: <><rect x="3" y="3" width="7.5" height="10" rx="1.5" /><rect x="13.5" y="3" width="7.5" height="10" rx="1.5" /><rect x="3" y="15.5" width="7.5" height="5.5" rx="1.5" /><rect x="13.5" y="15.5" width="7.5" height="5.5" rx="1.5" /></>,
  perfil: <><circle cx="12" cy="8" r="4" /><path d="M4 21c1.4-4 4.5-6 8-6s6.6 2 8 6" /></>,
  salir: <><path d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3" /><path d="m10 8-4 4 4 4" /><path d="M6 12h10" /></>,
  buscar: <><circle cx="11" cy="11" r="6.5" /><path d="m16 16 4.5 4.5" /></>,
  ojo: <><path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12z" /><circle cx="12" cy="12" r="3" /></>,
  ojoNo: <><path d="m3 3 18 18" /><path d="M10.6 5.1Q11.3 5 12 5c6.5 0 10 7 10 7a17 17 0 0 1-3.2 4.1M6.6 6.6C3.7 8.4 2 12 2 12s3.5 7 10 7a9.7 9.7 0 0 0 5.4-1.6" /><path d="M9.9 9.9a3 3 0 0 0 4.2 4.2" /></>,
  cerrar: <path d="M6 6l12 12M18 6 6 18" />,
  mas: <path d="M12 5v14M5 12h14" />,
  menos: <path d="M5 12h14" />,
  volver: <><path d="m10 6-6 6 6 6" /><path d="M4 12h16" /></>,
  check: <path d="m5 12 4.5 4.5L19 7" />,
  alerta: <><path d="M12 3.5 2.5 20h19L12 3.5z" /><path d="M12 10v4.5M12 17.2v.1" /></>,
  recargar: <><path d="M20 11a8 8 0 1 0-2.3 5.7" /><path d="M20 4v7h-7" /></>,
  bandera: <><path d="M5 21V4" /><path d="M5 4h11l-2 4 2 4H5" /></>,
  estrella: <path d="m12 3 2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1-4.4-4.3 6.1-.9L12 3z" />,
} satisfies Record<string, ReactNode>;

export type NombreIcono = keyof typeof TRAZOS;

export function Icono({ nombre, tam = 20 }: { nombre: NombreIcono; tam?: number }) {
  return (
    <svg className="icono" aria-hidden="true" focusable="false" viewBox="0 0 24 24" width={tam} height={tam}
      fill="none" stroke="currentColor" strokeWidth={1.8} strokeLinecap="round" strokeLinejoin="round">
      {TRAZOS[nombre]}
    </svg>
  );
}

/** Logo: dos cartas sobre el paño. Mismo dibujo que public/favicon.svg. */
export function Marca({ tam = 28 }: { tam?: number }) {
  return (
    <svg className="marca" aria-hidden="true" focusable="false" viewBox="0 0 32 32" width={tam} height={tam}>
      <rect width="32" height="32" rx="8" fill="var(--felt)" />
      <rect x="7" y="8" width="12" height="17" rx="2.5" fill="var(--on-felt-muted)" transform="rotate(-10 13 16.5)" />
      <rect x="13" y="7" width="12" height="17" rx="2.5" fill="var(--brass)" stroke="var(--felt)" strokeWidth="1.5" transform="rotate(8 19 15.5)" />
    </svg>
  );
}
