import { useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { mazosApi, partidasApi, rankingApi, solicitudesApi } from "../api/endpoints";
import { mensajeDe } from "../api/http";
import type { Mazo, Solicitud } from "../api/types";
import { useAuth } from "../auth/AuthContext";
import { Cargando, ErrorCarga } from "../components/Campo";
import { useToast } from "../components/Toast";
import { useApodos, useCarga } from "../lib/hooks";
import { nombreFaccion } from "../lib/textos";

function haceCuanto(iso: string): string {
  const min = Math.max(0, Math.round((Date.now() - new Date(iso).getTime()) / 60000));
  if (min < 1) return "recién";
  if (min < 60) return `hace ${min} min`;
  const h = Math.round(min / 60);
  return h < 24 ? `hace ${h} h` : `hace ${Math.round(h / 24)} d`;
}

export function DesafiosPage() {
  const { claims } = useAuth();
  const navigate = useNavigate();
  const avisar = useToast();
  const { data, error, cargando, recargar } = useCarga(() => Promise.all([
    solicitudesApi.recibidas(), solicitudesApi.enviadas(), mazosApi.listar(),
    partidasApi.activa().then(p => p.id).catch(() => null),
  ]));
  const [tab, setTab] = useState<"recibidos" | "enviados">("recibidos");
  const [aceptando, setAceptando] = useState<number | null>(null);
  const [ocupado, setOcupado] = useState(false);

  const [recibidas, enviadas, mazos, partidaActiva] = data ?? [[], [], [], null];
  const apodos = useApodos([...recibidas.map(s => s.jugadorCreadorId), ...enviadas.map(s => s.jugadorOponenteId)]);

  if (cargando && !data) return <Cargando />;
  if (error) return <ErrorCarga mensaje={error} reintentar={recargar} />;

  const activos = mazos.filter(m => m.estado === "ACTIVO");
  const lista = tab === "recibidos" ? recibidas : enviadas;

  async function accion(fn: () => Promise<Solicitud>, ok: string, irAPartida = false) {
    setOcupado(true);
    try {
      const s = await fn();
      avisar(ok);
      if (irAPartida && s.partidaId) navigate(`/partida/${s.partidaId}`);
      else { setAceptando(null); await recargar(); }
    } catch (e) {
      avisar(mensajeDe(e), { error: true });
    } finally {
      setOcupado(false);
    }
  }

  return (
    <>
      <div className="head"><div><h1>Desafíos</h1>
        <p>Desafiá a otro jugador con un mazo activo. La partida empieza cuando acepta, con el mazo activo que elija.</p></div></div>
      {partidaActiva && (
        <div className="aviso">Tenés una partida en curso. Terminala o abandonala antes de aceptar otro desafío.
          <Link className="btn small primary" to={`/partida/${partidaActiva}`}>Ir a la partida</Link></div>
      )}
      <div className="grid-desafios">
        <section className="panel">
          <div className="tabs" role="tablist">
            <button role="tab" aria-selected={tab === "recibidos"} onClick={() => setTab("recibidos")}>Recibidos <span className="mono muted">{recibidas.length}</span></button>
            <button role="tab" aria-selected={tab === "enviados"} onClick={() => setTab("enviados")}>Enviados <span className="mono muted">{enviadas.length}</span></button>
          </div>
          <div className="solicitudes">
            {lista.map(s => {
              const rivalId = tab === "recibidos" ? s.jugadorCreadorId : s.jugadorOponenteId;
              const apodo = apodos[rivalId] ?? "…";
              const miMazo = mazos.find(m => m.id === s.mazoCreadorId);
              return (
                <div key={s.id} className="sol">
                  <span className="avatar">{apodo.charAt(0).toUpperCase()}</span>
                  <div>
                    <b>{apodo}</b><br />
                    <span className="muted small">
                      {tab === "recibidos" ? "Te desafió" : `Desafiado con «${miMazo?.nombre ?? "un mazo"}»`} {haceCuanto(s.createdAt)}
                    </span>
                  </div>
                  {tab === "recibidos" ? (
                    <div className="row">
                      <button className="btn small primary" onClick={() => setAceptando(s.id)} disabled={!!partidaActiva}>Aceptar</button>
                      <button className="btn small" disabled={ocupado} onClick={() => accion(() => solicitudesApi.rechazar(s.id), "Desafío rechazado.")}>Rechazar</button>
                    </div>
                  ) : (
                    <button className="btn small" disabled={ocupado} onClick={() => accion(() => solicitudesApi.cancelar(s.id), "Desafío cancelado.")}>Cancelar</button>
                  )}
                  {aceptando === s.id && (
                    <AceptarConMazo activos={activos} ocupado={ocupado} onCancelar={() => setAceptando(null)}
                      onAceptar={mazoId => accion(() => solicitudesApi.aceptar(s.id, mazoId), `Partida contra ${apodo} creada.`, true)} />
                  )}
                </div>
              );
            })}
            {!lista.length && (
              <div className="empty">
                <h2>{tab === "recibidos" ? "Nadie te desafió todavía" : "No tenés desafíos enviados"}</h2>
                <p>{tab === "recibidos" ? "Cuando alguien te desafíe, lo vas a ver acá." : "Desafiá a alguien con el formulario."}</p>
              </div>
            )}
          </div>
        </section>
        <NuevoDesafio activos={activos} miId={claims?.userId ?? ""} alEnviar={() => { setTab("enviados"); void recargar(); }} />
      </div>
    </>
  );
}

function AceptarConMazo({ activos, ocupado, onAceptar, onCancelar }: {
  activos: Mazo[]; ocupado: boolean; onAceptar: (mazoId: number) => void; onCancelar: () => void;
}) {
  const [mazoId, setMazoId] = useState(activos[0]?.id ?? 0);
  if (!activos.length) {
    return <div className="acc confirm">Necesitás un mazo activo para aceptar. <Link to="/mazos">Ir a mazos</Link></div>;
  }
  return (
    <div className="acc confirm">
      <div className="field"><label htmlFor="acc-mazo">Con qué mazo aceptás</label>
        <select id="acc-mazo" value={mazoId} onChange={e => setMazoId(+e.target.value)}>
          {activos.map(m => <option key={m.id} value={m.id}>{m.nombre} · {nombreFaccion(m.faccion)}</option>)}
        </select></div>
      <div className="row">
        <button className="btn small primary" disabled={ocupado} onClick={() => onAceptar(mazoId)}>Empezar partida</button>
        <button className="btn small" onClick={onCancelar}>Cancelar</button>
      </div>
    </div>
  );
}

function NuevoDesafio({ activos, miId, alEnviar }: { activos: Mazo[]; miId: string; alEnviar: () => void }) {
  const avisar = useToast();
  const { data: ranking, error } = useCarga(() => rankingApi.leaderboard(100));
  const [rival, setRival] = useState("");
  const [mazoId, setMazoId] = useState(activos[0]?.id ?? 0);
  const [enviando, setEnviando] = useState(false);
  const rivales = (ranking ?? []).filter(r => r.jugadorId !== miId);

  async function enviar(e: FormEvent) {
    e.preventDefault();
    if (!rival) { avisar("Elegí a quién desafiar.", { error: true }); return; }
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
    <form className="panel" onSubmit={enviar} noValidate>
      <h2>Desafiar a un jugador</h2>
      <div className="field">
        <label htmlFor="des-rival">Rival</label>
        <select id="des-rival" value={rival} onChange={e => setRival(e.target.value)}>
          <option value="">Elegí un jugador del ranking</option>
          {rivales.map(r => <option key={r.jugadorId} value={r.jugadorId}>#{r.posicion} {r.apodo} · {r.victorias}V {r.derrotas}D {r.empates}E</option>)}
        </select>
        <span className="hint">{error ? `No se pudo cargar el ranking: ${error}` : "La lista sale del ranking global (hasta 100 jugadores)."}</span>
      </div>
      {activos.length ? (
        <>
          <div className="field"><label htmlFor="des-mazo">Tu mazo</label>
            <select id="des-mazo" value={mazoId} onChange={e => setMazoId(+e.target.value)}>
              {activos.map(m => <option key={m.id} value={m.id}>{m.nombre} · {nombreFaccion(m.faccion)}</option>)}
            </select></div>
          <div className="row"><button className="btn primary" type="submit" disabled={enviando}>Enviar desafío</button></div>
        </>
      ) : <p className="muted">Activá un mazo para poder desafiar. <Link to="/mazos">Ir a mazos</Link></p>}
    </form>
  );
}
