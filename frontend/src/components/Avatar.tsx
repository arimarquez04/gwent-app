import { useState } from "react";

/** Avatar del jugador: la imagen de avatarUrl si es http(s) y carga; si no, la inicial del nombre. */
export function Avatar({ nombre, url, tam = "md" }: { nombre: string; url?: string | null; tam?: "sm" | "md" | "lg" }) {
  const [fallida, setFallida] = useState<string | null>(null);
  const usable = !!url && url !== fallida && /^https?:\/\//i.test(url);
  return (
    <span className={`avatar ${tam}`} aria-hidden="true">
      {usable
        ? <img src={url} alt="" referrerPolicy="no-referrer" loading="lazy" onError={() => setFallida(url)} />
        : (nombre.trim().charAt(0) || "?").toUpperCase()}
    </span>
  );
}
