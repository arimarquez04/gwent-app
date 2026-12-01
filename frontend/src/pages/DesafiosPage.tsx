import { useRef, useState, type FormEvent, type KeyboardEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { mazosApi, partidasApi, rankingApi, solicitudesApi } from "../api/endpoints";
import { mensajeDe } from "../api/http";
import type { Mazo, Solicitud } from "../api/types";
import { useAuth } from "../auth/AuthContext";
import { Avatar } from "../components/Avatar";
import { Dialogo } from "../components/Dialogo";
import { Cargando, ErrorCarga, Vacio } from "../components/Estados";
import { Icono } from "../components/Icono";
import { useToast } from "../components/Toast";
import { useApodos, useCarga, useTitulo } from "../lib/hooks";
import { nombreFaccion } from "../lib/textos";

function haceCuanto(iso: string): string {
  const min = Math.max(0, Math.round((Date.now() - new Date(iso).getTime()) / 60000));
  if (min < 1) return "recién";
  if (min < 60) return `hace ${min} min`;
  const h = Math.round(min / 60);
  return h < 24 ? `hace ${h} h` : `hace ${Math.round(h / 24)} d`;
}

type Tab = "recibidos" | "enviados";
const TABS: Tab[] = ["recibidos", "enviados"];

export function DesafiosPage() {
  useTitulo("Desafíos");
  const { claims } = useAuth();
  const navigate = useNavigate();
  const avisar = useToast();
  const { data, error, cargando, recargar } = useCarga(() => Promise.all([
    solicitudesApi.recibidas(), solicitudesApi.enviadas(), mazosApi.listar(),
    partidasApi.activa().then(p => p.id).catch(() => null),
  ]));
  const [tab, setTab] = useState<Tab>("recibidos");
  const [aceptando, setAceptando] = useState<{ solicitud: Solicitud; apodo: string } | null>(null);
  const [ocupado, setOcupado] = useState(false);
  const tabsRef = useRef<Record<Tab, HTMLButtonElement | null>>({ recibidos: null, enviados: null });

  const [recibidas, enviadas, mazos, partidaActiva] = data ?? [[], [], [], null];
  const apodos = useApodos([...recibidas.map(s => s.jugadorCreadorId), ...enviadas.map(s => s.jugadorOponenteId)]);

  if (cargando && !data) return <Cargando texto="Cargando desafíos…" />;
  if (error) return <ErrorCarga mensaje={error} reintentar={recargar} />;

  const activos = mazos.filter(m => m.estado === "ACTIVO");
  const lista = tab === "recibidos" ? recibidas : enviadas;
  const cuenta = { recibidos: recibidas.length, enviados: enviadas.length };

  async function accion(fn: () => Promise<Solicitud>, ok: string, irAPartida = false) {
    setOcupado(true);
    try {
      const s = await fn();
      avisar(ok);
      setAceptando(null);
      if (irAPartida && s.partidaId) navigate(`/partida/${s.partidaId}`);
      else await recargar();
    } catch (e) {
      setAceptando(null);
      avisar(mensajeDe(e), { error: true });
    } finally {
      setOcupado(false);
    }
  }

  // Tabs con el patrón WAI-ARIA: flechas, Inicio y Fin mueven el foco y la selección.
  function teclaTabs(e: KeyboardEvent) {
    const i = TABS.indexOf(tab);
    const destino = { ArrowRight: TABS[(i + 1) % TABS.length], ArrowLeft: TABS[(i - 1 + TABS.length) % TABS.length], Home: TABS[0], End: TABS[TABS.length - 1] }[e.key];
    if (!destino) return;
    e.preventDefault();
    setTab(destino);
    tabsRef.current[destino]?.focus();
  }

  return (
    <>
      <div className="head">
        <div>
          <h1>Desafíos</h1>
          <p>Desafiá a otro jugador con un mazo activo. La partida empieza cuando acepta, con el mazo activo que elija.</p>
        </div>
      </div>
      {partidaActiva && (
        <div className="aviso" role="status">
          <span>Tenés una partida en curso. Terminala o abandonala antes de aceptar otro desafío.</span>
          <Link className="btn small primary" to={`/partida/${partidaActiva}`}>Ir a la partida</Link>
        </div>
      )}
      <div className="grid-desafios">
        <section className="panel" aria-label="Desafíos recibidos y enviados">
          <div className="tabs" role="tablist" aria-label="Desafíos" onKeyDown={teclaTabs}>
            {TABS.map(t => (
              <button key={t} ref={el => { tabsRef.current[t] = el; }} type="button" role="tab" id={`tab-${t}`}
                aria-selected={tab === t} tabIndex={tab === t ? 0 : -1} onClick={() => setTab(t)}>
                {t === "recibidos" ? "Recibidos" : "Enviados"} <span className="count mono">{cuenta[t]}</span>
              </button>
            ))}
          </div>
          <div role="tabpanel" aria-labelledby={`tab-${tab}`}>
            {lista.length ? (
              <ul className="solicitudes">
                {lista.map(s => {
                  const rivalId = tab === "recibidos" ? s.jugadorCreadorId : s.jugadorOponenteId;
                  const apodo = apodos[rivalId] ?? "…";
                  const miMazo = mazos.find(m => m.id === s.mazoCreadorId);
                  return (
                    <li key={s.id} className="sol">
                      <Avatar nombre={apodo} />
                      <div className="sol-info">
                        <b>{apodo}</b>
                        <span className="muted small">
                          {tab === "recibidos" ? "Te desafió" : `Desafiado con «${miMazo?.nombre ?? "un mazo"}»`} · <time dateTime={s.createdAt}>{haceCuanto(s.createdAt)}</time>
                        </span>
                      </div>
                      {tab === "recibidos" ? (
                        <div className="row">
                          <button type="button" className="btn small primary" onClick={() => setAceptando({ solicitud: s, apodo })} disabled={!!partidaActiva || ocupado}>Aceptar</button>
                          <button type="button" className="btn small" disabled={ocupado} onClick={() => accion(() => solicitudesApi.rechazar(s.id), "Desafío rechazado.")}>Rechazar</button>
                        </div>
                      ) : (
                        <button type="button" className="btn small" disabled={ocupado} onClick={() => accion(() => solicitudesApi.cancelar(s.id), "Desafío cancelado.")}>Cancelar desafío</button>
                      )}
                    </li>
                  );
                })}
              </ul>
            ) : (
              <Vacio sinPanel titulo={tab === "recibidos" ? "Nadie te desafió todavía" : "No tenés desafíos enviados"}>
                {tab === "recibidos" ? "Cuando alguien te desafíe, lo vas a ver acá." : "Desafiá a alguien con el formulario."}
              </Vacio>
            )}
          </div>
        </section>
        <NuevoDesafio activos={activos} miId={claims?.userId ?? ""} alEnviar={() => { setTab("enviados"); void recargar(); }} />
      </div>

      <Dialogo abierto={!!aceptando} titulo={`Aceptar el desafío de ${aceptando?.apodo ?? ""}`} onCerrar={() => setAceptando(null)}>
        {aceptando && (
          <AceptarConMazo activos={activos} ocupado={ocupado} onCancelar={() => setAceptando(null)}
            onAceptar={mazoId => accion(() => solicitudesApi.aceptar(aceptando.solicitud.id, mazoId), `Partida contra ${aceptando.apodo} creada.`, true)} />
        )}
      </Dialogo>
    </>
  );
}

function AceptarConMazo({ activos, ocupado, onAceptar, onCancelar }: {
  activos: Mazo[]; ocupado: boolean; onAceptar: (mazoId: number) => void; onCancelar: () => void;
}) {
  const [mazoId, setMazoId] = useState(activos[0]?.id ?? 0);
  if (!activos.length) {
    return (
      <>
        <div className="dialogo-body"><p>Necesitás un mazo activo para aceptar.</p></div>
        <div className="dialogo-acciones">
          <button type="button" className="btn" data-autofocus onClick={onCancelar}>Cerrar</button>
          <Link className="btn primary" to="/mazos">Ir a mazos</Link>
        </div>
      </>
    );
  }
  return (
    <form onSubmit={e => { e.preventDefault(); onAceptar(mazoId); }}>
      <div className="dialogo-body">
        <p className="muted">Vas a jugar como jugador 1. El rival juega con el mazo con el que te desafió.</p>
        <div className="field">
          <label htmlFor="acc-mazo">Tu mazo</label>
          <select id="acc-mazo" data-autofocus value={mazoId} onChange={e => setMazoId(+e.target.value)}>
            {activos.map(m => <option key={m.id} value={m.id}>{m.nombre} · {nombreFaccion(m.faccion)}</option>)}
          </select>
        </div>
      </div>
      <div className="dialogo-acciones">
        <button type="button" className="btn" onClick={onCancelar}>Cancelar</button>
        <button type="submit" className="btn primary" disabled={ocupado}>{ocupado ? "Creando partida…" : "Empezar partida"}</button>
      </div>
    </form>
  );
}

function NuevoDesafio({ activos, miId, alEnviar }: { activos: Mazo[]; miId: string; alEnviar: () => void }) {
  const avisar = useToast();
  const { data: ranking, error } = useCarga(() => rankingApi.leaderboard(100));
  const [rival, setRival] = useState("");
  const [errorRival, setErrorRival] = useState<string>();
  const [mazoId, setMazoId] = useState(activos[0]?.id ?? 0);
  const [enviando, setEnviando] = useState(false);
  const rivales = (ranking ?? []).filter(r => r.jugadorId !== miId);

  async function enviar(e: FormEvent) {
    e.preventDefault();
    if (!rival) {
      setErrorRival("Elegí a quién desafiar.");
      document.getElementById("des-rival")?.focus();
      return;
    }
    setEnviando(true);
    try {
      await solicitudesApi.crear(rival, mazoId || activos[0].id);
      avisar("Desafío enviado.");
      setRival("");
      alEnviar();
    } catch (ex) {
      avisar(mensajeDe(ex), { error: true });
    } finally {
      setEnviando(false);
    }
  }

  return (
    <form className="panel" onSubmit={enviar} noValidate aria-labelledby="titulo-desafiar">
      <div className="panel-head">
        <span className="panel-icono"><Icono nombre="desafios" /></span>
        <h2 id="titulo-desafiar">Desafiar a un jugador</h2>
      </div>
      <div className="field">
        <label htmlFor="des-rival">Rival</label>
        <select id="des-rival" value={rival} onChange={e => { setRival(e.target.value); setErrorRival(undefined); }}
          aria-invalid={errorRival ? true : undefined} aria-describedby="des-rival-nota">
          <option value="">Elegí un jugador del ranking</option>
          {rivales.map(r => <option key={r.jugadorId} value={r.jugadorId}>#{r.posicion} {r.apodo} · {r.victorias}V {r.derrotas}D {r.empates}E</option>)}
        </select>
        <span id="des-rival-nota" className={errorRival || error ? "err" : "hint"}>
          {errorRival ?? (error ? `No se pudo cargar el ranking: ${error}` : "La lista sale del ranking global (hasta 100 jugadores).")}
        </span>
      </div>
      {activos.length ? (
        <>
          <div className="field">
            <label htmlFor="des-mazo">Tu mazo</label>
            <select id="des-mazo" value={mazoId} onChange={e => setMazoId(+e.target.value)}>
              {activos.map(m => <option key={m.id} value={m.id}>{m.nombre} · {nombreFaccion(m.faccion)}</option>)}
            </select>
          </div>
          <div className="row"><button className="btn primary" type="submit" disabled={enviando}>{enviando ? "Enviando…" : "Enviar desafío"}</button></div>
        </>
      ) : (
        <div className="aviso">
          <span>Activá un mazo para poder desafiar.</span>
          <Link className="btn small" to="/mazos">Ir a mazos</Link>
        </div>
      )}
    </form>
  );
}
