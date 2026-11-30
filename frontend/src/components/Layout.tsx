import { useEffect, useState, type ReactNode } from "react";
import { NavLink, Outlet, useLocation } from "react-router-dom";
import { partidasApi, solicitudesApi } from "../api/endpoints";
import { useAuth } from "../auth/AuthContext";

/** Barra superior con las secciones; refresca los indicadores (partida en curso, desafíos) al navegar. */
export function Layout() {
  const { claims, logout } = useAuth();
  const location = useLocation();
  const [enCurso, setEnCurso] = useState(false);
  const [recibidos, setRecibidos] = useState(0);

  useEffect(() => {
    let vivo = true;
    partidasApi.activa().then(() => vivo && setEnCurso(true)).catch(() => vivo && setEnCurso(false));
    solicitudesApi.recibidas().then(s => vivo && setRecibidos(s.length)).catch(() => {});
    return () => { vivo = false; };
  }, [location.pathname]);

  const secciones: [string, string, ReactNode][] = [
    ["/partida", "Partida", enCurso ? <span className="dot" title="Partida en curso" /> : null],
    ["/desafios", "Desafíos", recibidos ? <span className="badge">{recibidos}</span> : null],
    ["/mazos", "Mazos", null],
    ["/coleccion", "Colección", null],
    ["/perfil", "Perfil", null],
  ];

  return (
    <>
      <header className="top">
        <div className="wrap">
          <div className="brand"><span className="brand-mark" aria-hidden="true" />Mesa de Duelo</div>
          <nav className="nav" aria-label="Secciones">
            {secciones.map(([to, texto, extra]) => (
              <NavLink key={to} to={to}>{texto}{extra}</NavLink>
            ))}
          </nav>
          <div className="user">
            <span className="avatar">{(claims?.username ?? "?").charAt(0).toUpperCase()}</span>
            <span className="who-text"><b>{claims?.username}</b> <span className="muted mono">{claims?.gameId}#{claims?.tag}</span></span>
            <button className="btn small" onClick={logout}>Salir</button>
          </div>
        </div>
      </header>
      <main className="wrap"><Outlet /></main>
    </>
  );
}
