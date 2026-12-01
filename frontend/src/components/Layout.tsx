import { useEffect, useState, type ReactNode } from "react";
import { Link, NavLink, Outlet, useLocation } from "react-router-dom";
import { partidasApi, solicitudesApi } from "../api/endpoints";
import { useAuth } from "../auth/AuthContext";
import { Avatar } from "./Avatar";
import { Icono, Marca, type NombreIcono } from "./Icono";

/**
 * Estructura de la app con sesión: barra superior con las secciones (abajo, como barra de pestañas, en pantallas
 * angostas) y el contenido. Al navegar refresca los indicadores de partida en curso y desafíos recibidos.
 */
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

  const secciones: [string, string, NombreIcono, ReactNode][] = [
    ["/partida", "Partida", "partida", enCurso && <span className="dot"><span className="visually-hidden"> (en curso)</span></span>],
    ["/desafios", "Desafíos", "desafios", recibidos > 0 && <span className="badge">{recibidos}<span className="visually-hidden"> recibidos</span></span>],
    ["/mazos", "Mazos", "mazos", null],
    ["/coleccion", "Colección", "coleccion", null],
    ["/perfil", "Perfil", "perfil", null],
  ];
  const usuario = claims?.username ?? "";

  return (
    <>
      <a className="skip" href="#contenido">Saltar al contenido</a>
      <header className="top">
        <div className="wrap top-inner">
          <Link to="/partida" className="brand"><Marca />Mesa de Duelo</Link>
          <nav className="nav" aria-label="Secciones">
            <ul>
              {secciones.map(([to, texto, icono, extra]) => (
                <li key={to}>
                  <NavLink to={to}>
                    <span className="nav-icono"><Icono nombre={icono} />{extra}</span>
                    <span className="nav-texto">{texto}</span>
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
          <div className="user">
            <Link to="/perfil" className="user-link" aria-label={`Tu perfil: ${usuario}`}>
              <Avatar nombre={usuario} tam="sm" />
              <span className="who"><b>{usuario}</b><span className="mono muted">{claims?.gameId}#{claims?.tag}</span></span>
            </Link>
            <button type="button" className="btn ghost small" onClick={logout}>
              <Icono nombre="salir" tam={18} /><span className="txt-salir">Salir</span>
            </button>
          </div>
        </div>
      </header>
      <main id="contenido" tabIndex={-1} className="wrap main"><Outlet /></main>
    </>
  );
}
