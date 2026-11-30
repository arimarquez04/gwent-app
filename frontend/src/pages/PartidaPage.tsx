import { useCallback, useEffect, useState, type ReactNode } from "react";
import { Link, useParams } from "react-router-dom";
import { partidasApi } from "../api/endpoints";
import { ApiError, mensajeDe } from "../api/http";
import type { CartaPartida, FilaCampo, JugadorPartida, JugarCartaRequest, Partida, Tablero, UsarLiderRequest } from "../api/types";
import { useAuth } from "../auth/AuthContext";
import { Carta } from "../components/Carta";
import { Cargando, ErrorCarga } from "../components/Campo";
import { useToast } from "../components/Toast";
import { useApodos, useIntervalo } from "../lib/hooks";
import { LIDER_AUTOMATICO, NOMBRE_FILA, textoHabilidad } from "../lib/textos";

/** Cada cuánto se consulta la partida mientras no le toca actuar al jugador (el backend no tiene WebSockets). */
const POLLING_MS = 2500;

const CAMPOS: Record<FilaCampo, { cartas: keyof Tablero; fuerza: keyof Tablero; slot: keyof Tablero }> = {
  CUERPO_A_CUERPO: { cartas: "cuerpoACuerpo", fuerza: "fuerzaCuerpoACuerpo", slot: "slotLateralCuerpoACuerpo" },
  DISTANCIA: { cartas: "distancia", fuerza: "fuerzaDistancia", slot: "slotLateralDistancia" },
  ASEDIO: { cartas: "asedio", fuerza: "fuerzaAsedio", slot: "slotLateralAsedio" },
};
const ORDEN_RIVAL: FilaCampo[] = ["ASEDIO", "DISTANCIA", "CUERPO_A_CUERPO"];
const ORDEN_PROPIO: FilaCampo[] = ["CUERPO_A_CUERPO", "DISTANCIA", "ASEDIO"];

const filaDe = (t: Tablero, f: FilaCampo) => ({
  cartas: t[CAMPOS[f].cartas] as CartaPartida[],
  fuerza: t[CAMPOS[f].fuerza] as number,
  slot: t[CAMPOS[f].slot] as CartaPartida | null,
});

/** Filas con clima: cada carta de clima afecta su fila; la tormenta de Skellige, distancia y asedio. */
function filasConClima(clima: CartaPartida[]): Set<FilaCampo> {
  const s = new Set<FilaCampo>();
  for (const c of clima) {
    if (c.habilidad === "TORMENTA_SKELLIGE") { s.add("DISTANCIA"); s.add("ASEDIO"); }
    else if (c.fila && c.fila !== "AGIL") s.add(c.fila);
  }
  return s;
}

const revivibles = (cem: CartaPartida[]) => cem.filter(c => c.tipo === "UNIDAD" && !c.esHeroe);

/** Jugada en preparación: la carta elegida y lo que falta decidir antes de enviarla. */
type Jugada =
  | { paso: "fila"; carta: CartaPartida; opciones: FilaCampo[] }
  | { paso: "objetivo"; carta: CartaPartida }
  | { paso: "revive"; carta: CartaPartida; fila: FilaCampo }
  | { paso: "reviveFila"; carta: CartaPartida; fila: FilaCampo; revive: CartaPartida };

type ModoLider = null | "robar" | "restaurar" | "descartar";

export function PartidaPage() {
  const { id } = useParams();
  const [partida, setPartida] = useState<Partida | null>(null);
  const [sinPartida, setSinPartida] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const cargar = useCallback(async () => {
    try {
      const p = id ? await partidasApi.obtener(Number(id)) : await partidasApi.activa();
      setPartida(p);
      setSinPartida(false);
      setError(null);
    } catch (e) {
      if (!id && e instanceof ApiError && e.status === 404) setSinPartida(true);
      else setError(mensajeDe(e));
    }
  }, [id]);

  useEffect(() => { setPartida(null); void cargar(); }, [cargar]);

  if (sinPartida) {
    return (
      <div className="panel empty">
        <h2>No tenés una partida en curso</h2>
        <p>Una partida empieza cuando alguien acepta un desafío tuyo o vos aceptás uno.</p>
        <div className="row"><Link className="btn primary" to="/desafios">Ir a desafíos</Link>
          <button className="btn" onClick={() => void cargar()}>Buscar de nuevo</button></div>
      </div>
    );
  }
  if (error && !partida) return <ErrorCarga mensaje={error} reintentar={() => void cargar()} />;
  if (!partida) return <Cargando texto="Cargando la partida…" />;
  return <Mesa partida={partida} setPartida={setPartida} refrescar={cargar} />;
}

function Mesa({ partida: p, setPartida, refrescar }: { partida: Partida; setPartida: (p: Partida) => void; refrescar: () => Promise<void> }) {
  const { claims } = useAuth();
  const avisar = useToast();
  const apodos = useApodos([p.oponente.jugadorId]);
  const rival = apodos[p.oponente.jugadorId] ?? "Rival";
  const [ocupado, setOcupado] = useState(false);
  const [mulligan, setMulligan] = useState<number[]>([]);
  const [jugada, setJugada] = useState<Jugada | null>(null);
  const [modoLider, setModoLider] = useState<ModoLider>(null);
  const [descartes, setDescartes] = useState<number[]>([]);
  const [confirmarAbandono, setConfirmarAbandono] = useState(false);

  const enMulligan = p.estado === "MULLIGAN" && !p.yo.mulliganCompleto;
  const miTurno = p.estado === "EN_CURSO" && p.esMiTurno && !p.yo.paso;
  const terminada = p.estado === "TERMINADA";
  useIntervalo(() => void refrescar(), POLLING_MS, !terminada && !enMulligan && !miTurno && !ocupado);

  // Si cambia el turno o el estado, se descarta cualquier jugada a medio armar.
  useEffect(() => { setJugada(null); setModoLider(null); setDescartes([]); }, [p.estado, p.esMiTurno, p.rondaActual]);

  async function ejecutar(fn: () => Promise<Partida>, ok?: string) {
    setOcupado(true);
    try {
      setPartida(await fn());
      if (ok) avisar(ok);
    } catch (e) {
      avisar(mensajeDe(e), { error: true });
      await refrescar();
    } finally {
      setOcupado(false);
      setJugada(null);
      setModoLider(null);
      setDescartes([]);
    }
  }

  const enviar = (req: JugarCartaRequest) => ejecutar(() => partidasApi.jugarCarta(p.id, req));
  const liderAccion = (req?: UsarLiderRequest) => ejecutar(() => partidasApi.usarLider(p.id, req), "Usaste la habilidad del líder.");

  /** Primer paso al tocar una carta de la mano: decide qué falta elegir o la juega directo. */
  function elegirCarta(c: CartaPartida) {
    setModoLider(null);
    if (jugada?.carta.id === c.id) { setJugada(null); return; }
    if (c.tipo === "CLIMA") return void enviar({ cartaPartidaId: c.id });
    if (c.tipo === "ESPECIAL") {
      if (c.habilidad === "DECOY") return setJugada({ paso: "objetivo", carta: c });
      if (c.habilidad === "CUERNO_DEL_COMANDANTE" || c.habilidad === "MARDROEME") {
        const libres = ORDEN_PROPIO.filter(f => !filaDe(p.yo.tablero, f).slot);
        if (!libres.length) { avisar("Ya ocupaste el espacio lateral de las tres filas.", { error: true }); return; }
        return setJugada({ paso: "fila", carta: c, opciones: libres });
      }
      return void enviar({ cartaPartidaId: c.id });
    }
    if (c.fila === "AGIL") return setJugada({ paso: "fila", carta: c, opciones: ["CUERPO_A_CUERPO", "DISTANCIA"] });
    continuarUnidad(c, c.fila as FilaCampo);
  }

  function continuarUnidad(c: CartaPartida, fila: FilaCampo) {
    if (c.habilidad === "MEDICO" && revivibles(p.yo.cementerio).length) return setJugada({ paso: "revive", carta: c, fila });
    void enviar({ cartaPartidaId: c.id, fila });
  }

  function elegirFila(fila: FilaCampo) {
    if (jugada?.paso === "fila") {
      if (jugada.carta.tipo === "ESPECIAL") void enviar({ cartaPartidaId: jugada.carta.id, fila });
      else continuarUnidad(jugada.carta, fila);
    } else if (jugada?.paso === "reviveFila") {
      void enviar({ cartaPartidaId: jugada.carta.id, fila: jugada.fila, reviveCartaId: jugada.revive.id, reviveFila: fila });
    }
  }

  function elegirRevive(r: CartaPartida | null) {
    if (jugada?.paso !== "revive") return;
    if (!r) return void enviar({ cartaPartidaId: jugada.carta.id, fila: jugada.fila });
    if (r.fila === "AGIL") return setJugada({ paso: "reviveFila", carta: jugada.carta, fila: jugada.fila, revive: r });
    void enviar({ cartaPartidaId: jugada.carta.id, fila: jugada.fila, reviveCartaId: r.id, reviveFila: r.fila as FilaCampo });
  }

  function usarLider() {
    const hab = p.yo.lider?.habilidad ?? "";
    setJugada(null);
    if (hab === "LIDER_STEAL_GRAVEYARD") {
      if (!p.oponente.cementerio.length) { avisar("El cementerio rival está vacío.", { error: true }); return; }
      return setModoLider("robar");
    }
    if (hab === "LIDER_RESTORE_GRAVEYARD") {
      if (!p.yo.cementerio.length) { avisar("Tu cementerio está vacío.", { error: true }); return; }
      return setModoLider("restaurar");
    }
    if (hab === "LIDER_DISCARD_DRAW") {
      if ((p.yo.mano?.length ?? 0) < 2) { avisar("Necesitás al menos 2 cartas en la mano.", { error: true }); return; }
      return setModoLider("descartar");
    }
    void liderAccion();
  }

  function tocarMano(c: CartaPartida) {
    if (enMulligan) {
      setMulligan(m => m.includes(c.id) ? m.filter(x => x !== c.id) : m.length < 2 ? [...m, c.id] : m);
    } else if (modoLider === "descartar") {
      setDescartes(d => d.includes(c.id) ? d.filter(x => x !== c.id) : d.length < 2 ? [...d, c.id] : d);
    } else if (miTurno) {
      elegirCarta(c);
    }
  }

  const filaElegible = (f: FilaCampo) =>
    (jugada?.paso === "fila" && jugada.opciones.includes(f)) ||
    (jugada?.paso === "reviveFila" && (f === "CUERPO_A_CUERPO" || f === "DISTANCIA"));
  const esObjetivoDecoy = (c: CartaPartida) => jugada?.paso === "objetivo" && c.tipo === "UNIDAD" && !c.esHeroe;

  const lider = p.yo.lider;
  const liderDisponible = miTurno && !!lider && !p.yo.liderUsado && !LIDER_AUTOMATICO.has(lider.habilidad);

  return (
    <>
      <div className="head"><div><h1>Partida contra {rival}</h1>
        <p>Ronda {p.rondaActual} · la gana quien tenga más fuerza cuando los dos pasan. Perdés al quedarte sin vidas.</p></div></div>
      {terminada && <Final p={p} miId={claims?.userId ?? ""} rival={rival} />}
      <section className="mesa" aria-label="Mesa de juego">
        <BarraJugador j={p.oponente} nombre={rival} rival turno={p.estado === "EN_CURSO" && !p.esMiTurno} />
        {!!p.oponente.cartasReveladas?.length && (
          <div className="reveladas"><span className="label claro">Cartas reveladas de su mano</span>
            <div className="fila-cards">{p.oponente.cartasReveladas.map(c => <Carta key={c.id} carta={c} mini />)}</div></div>
        )}
        <Lado j={p.oponente} orden={ORDEN_RIVAL} clima={filasConClima(p.climaEnCampo)} />
        <div className="centro">
          <div className="climas">
            {p.climaEnCampo.length ? p.climaEnCampo.map(c => <span key={c.id} className="clima-chip" title={textoHabilidad(c.habilidad)}>{c.nombre}</span>)
              : <span className="muted-felt small">Sin clima</span>}
          </div>
          <div>
            <div className="ronda">Ronda {p.rondaActual}</div>
            <div className="marcador" aria-label={`Vos ${p.yo.fuerzaTotal}, ${rival} ${p.oponente.fuerzaTotal}`}>
              <span className="n">{p.yo.fuerzaTotal}</span><span className="sep">–</span><span className="n">{p.oponente.fuerzaTotal}</span>
            </div>
          </div>
          <div className="feed">
            {p.rondas.map(r => (
              <span key={r.numeroRonda}>R{r.numeroRonda}: {r.miPuntaje}–{r.puntajeOponente} · {r.empate ? "empate" : r.ganadorId === claims?.userId ? "ganaste" : "ganó " + rival}</span>
            ))}
          </div>
        </div>
        <Lado j={p.yo} orden={ORDEN_PROPIO} clima={filasConClima(p.climaEnCampo)}
          filaElegible={filaElegible} onFila={elegirFila}
          objetivo={esObjetivoDecoy} onObjetivo={c => jugada && void enviar({ cartaPartidaId: jugada.carta.id, targetCartaId: c.id })} />
        <BarraJugador j={p.yo} nombre="Vos" turno={p.estado === "EN_CURSO" && p.esMiTurno}
          lider={lider && (
            <button className={`leader-chip ${p.yo.liderUsado ? "used" : ""}`} disabled={!liderDisponible || ocupado} onClick={usarLider}
              title={`${lider.nombre} · ${textoHabilidad(lider.habilidad)}`}>
              Líder: {lider.nombre}{LIDER_AUTOMATICO.has(lider.habilidad) ? " (automático)" : p.yo.liderUsado ? " (usado)" : ""}
            </button>
          )} />

        {jugada?.paso === "revive" && (
          <Selector titulo={`${jugada.carta.nombre}: elegí una unidad de tu cementerio para revivir`} cartas={revivibles(p.yo.cementerio)}
            onElegir={elegirRevive} saltar="No revivir" onCancelar={() => setJugada(null)} />
        )}
        {modoLider === "robar" && (
          <Selector titulo="Elegí una carta del cementerio rival para llevarla a tu mano" cartas={p.oponente.cementerio}
            onElegir={c => c && void liderAccion({ targetCartaPartidaId: c.id })} onCancelar={() => setModoLider(null)} />
        )}
        {modoLider === "restaurar" && (
          <Selector titulo="Elegí una carta de tu cementerio para llevarla a tu mano" cartas={p.yo.cementerio}
            onElegir={c => c && void liderAccion({ targetCartaPartidaId: c.id })} onCancelar={() => setModoLider(null)} />
        )}

        <div className="mano" aria-label="Tu mano">
          {(p.yo.mano ?? []).map(c => (
            <Carta key={c.id} carta={c} onClick={() => tocarMano(c)}
              disabled={ocupado || !(enMulligan || miTurno)}
              seleccionada={jugada?.carta.id === c.id || descartes.includes(c.id)}
              marcada={mulligan.includes(c.id) ? "Cambiar" : descartes.includes(c.id) ? "Descartar" : undefined} />
          ))}
          {!p.yo.mano?.length && <span className="muted-felt">No te quedan cartas en la mano.</span>}
        </div>

        <div className="acciones">
          <span className="hint" role="status">
            {textoEstado(p, { enMulligan, miTurno, jugada, modoLider, rival, descartes: descartes.length, mulligan: mulligan.length })}
          </span>
          {enMulligan && (
            <button className="btn primary" disabled={ocupado} onClick={() => ejecutar(() => partidasApi.mulligan(p.id, mulligan)).then(() => setMulligan([]))}>
              {mulligan.length ? `Cambiar ${mulligan.length} y empezar` : "Quedarme con esta mano"}
            </button>
          )}
          {modoLider === "descartar" && (
            <>
              <button className="btn primary" disabled={ocupado || descartes.length !== 2} onClick={() => liderAccion({ descartarIds: descartes })}>Descartar y robar</button>
              <button className="btn" onClick={() => { setModoLider(null); setDescartes([]); }}>Cancelar</button>
            </>
          )}
          {(jugada?.paso === "fila" || jugada?.paso === "objetivo" || jugada?.paso === "reviveFila") && (
            <button className="btn" onClick={() => setJugada(null)}>Cancelar</button>
          )}
          {miTurno && !jugada && !modoLider && (
            <button className="btn" disabled={ocupado} onClick={() => ejecutar(() => partidasApi.pasar(p.id), "Pasaste la ronda.")}>Pasar ronda</button>
          )}
          {!terminada && (confirmarAbandono ? (
            <div className="confirm">
              <span>¿Abandonar? La partida cuenta como derrota.</span>
              <div className="row">
                <button className="btn small danger solid" disabled={ocupado} onClick={() => ejecutar(() => partidasApi.abandonar(p.id)).then(() => setConfirmarAbandono(false))}>Abandonar</button>
                <button className="btn small" onClick={() => setConfirmarAbandono(false)}>Seguir jugando</button>
              </div>
            </div>
          ) : <button className="btn danger" onClick={() => setConfirmarAbandono(true)}>Abandonar</button>)}
        </div>
      </section>
    </>
  );
}

function textoEstado(p: Partida, s: { enMulligan: boolean; miTurno: boolean; jugada: Jugada | null; modoLider: ModoLider; rival: string; descartes: number; mulligan: number }): string {
  if (p.estado === "TERMINADA") return "La partida terminó.";
  if (s.enMulligan) return `Elegí hasta 2 cartas para cambiar (${s.mulligan}/2). Es la única vez que podés cambiar cartas.`;
  if (p.estado === "MULLIGAN") return `Esperando a que ${s.rival} termine de cambiar cartas…`;
  if (s.modoLider === "descartar") return `Elegí 2 cartas de tu mano para descartar (${s.descartes}/2).`;
  if (s.modoLider) return "Elegí una carta del cementerio.";
  if (s.jugada?.paso === "fila") return `¿En qué fila jugás ${s.jugada.carta.nombre}? Tocá una fila resaltada.`;
  if (s.jugada?.paso === "objetivo") return "Tocá la unidad tuya que el señuelo devuelve a la mano (no héroes).";
  if (s.jugada?.paso === "reviveFila") return `¿En qué fila revive ${s.jugada.revive.nombre}?`;
  if (s.jugada?.paso === "revive") return "Elegí a quién revivir o seguí sin revivir.";
  if (p.yo.paso) return `Pasaste. ${s.rival} sigue jugando hasta pasar; se actualiza solo.`;
  if (s.miTurno) return p.oponente.paso ? `${s.rival} pasó. Jugá cartas o pasá para cerrar la ronda.` : "Tu turno: tocá una carta de tu mano o pasá la ronda.";
  return `Turno de ${s.rival}. La mesa se actualiza sola.`;
}

function BarraJugador({ j, nombre, rival, turno, lider }: { j: JugadorPartida; nombre: string; rival?: boolean; turno: boolean; lider?: ReactNode }) {
  return (
    <div className="pbar">
      <div className="who">
        <span className="avatar">{nombre.charAt(0).toUpperCase()}</span>
        <b>{nombre}</b>
        <span className="lives" aria-label={`${j.vidas} vidas`}>{[0, 1].map(i => <i key={i} className={i < j.vidas ? "on" : ""} />)}</span>
      </div>
      <div className="pinfo">
        <span>Mano <b className="mono">{j.manoCount}</b></span>
        <span>Mazo <b className="mono">{j.mazoCount}</b></span>
        <span>Cementerio <b className="mono">{j.cementerio.length}</b></span>
      </div>
      {lider ?? (rival && j.lider && (
        <span className={`leader-chip ${j.liderUsado ? "used" : ""}`} title={textoHabilidad(j.lider.habilidad)}>Líder: {j.lider.nombre}</span>
      ))}
      <span className={`state-pill ${turno ? "turn" : ""}`}>{j.paso ? "Pasó" : turno ? "Juega" : "Espera"}</span>
    </div>
  );
}

function Lado({ j, orden, clima, filaElegible, onFila, objetivo, onObjetivo }: {
  j: JugadorPartida; orden: FilaCampo[]; clima: Set<FilaCampo>;
  filaElegible?: (f: FilaCampo) => boolean; onFila?: (f: FilaCampo) => void;
  objetivo?: (c: CartaPartida) => boolean; onObjetivo?: (c: CartaPartida) => void;
}) {
  return (
    <div className="filas">
      {orden.map(f => {
        const { cartas, fuerza, slot } = filaDe(j.tablero, f);
        const elegible = filaElegible?.(f) ?? false;
        return (
          <div key={f} className={`fila ${clima.has(f) ? "clima" : ""} ${elegible ? "elegible" : ""}`}
            onClick={elegible ? () => onFila?.(f) : undefined}
            role={elegible ? "button" : undefined} tabIndex={elegible ? 0 : undefined}
            onKeyDown={elegible ? e => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); onFila?.(f); } } : undefined}
            aria-label={elegible ? `Jugar en ${NOMBRE_FILA[f]}` : undefined}>
            <div className="fila-name">{NOMBRE_FILA[f]}
              <span className={`horn ${slot ? "on" : ""}`} title={slot ? textoHabilidad(slot.habilidad) : "Espacio lateral libre"}>{slot ? slot.nombre : "Lateral"}</span>
            </div>
            <div className="fila-total" title="Fuerza de la fila">{fuerza}</div>
            <div className="fila-cards">
              {cartas.map(c => {
                const esObj = objetivo?.(c) ?? false;
                return <Carta key={c.id} carta={c} mini objetivo={esObj} onClick={esObj ? () => onObjetivo?.(c) : undefined} />;
              })}
            </div>
          </div>
        );
      })}
    </div>
  );
}

function Selector({ titulo, cartas, onElegir, onCancelar, saltar }: {
  titulo: string; cartas: CartaPartida[]; onElegir: (c: CartaPartida | null) => void; onCancelar: () => void; saltar?: string;
}) {
  return (
    <div className="selector" role="dialog" aria-label={titulo}>
      <b>{titulo}</b>
      <div className="fila-cards">{cartas.map(c => <Carta key={c.id} carta={c} mini objetivo onClick={() => onElegir(c)} />)}</div>
      <div className="row">
        {saltar && <button className="btn" onClick={() => onElegir(null)}>{saltar}</button>}
        <button className="btn" onClick={onCancelar}>Cancelar</button>
      </div>
    </div>
  );
}

function Final({ p, miId, rival }: { p: Partida; miId: string; rival: string }) {
  const gane = !p.empate && p.ganadorId === miId;
  const titulo = p.empate ? "Empate" : gane ? "Ganaste" : "Perdiste";
  const detalle = p.abandonadaPor
    ? (p.abandonadaPor === miId ? "Abandonaste la partida." : `${rival} abandonó la partida.`)
    : p.empate ? "Los dos se quedaron sin vidas en la misma ronda." : gane ? `Le ganaste a ${rival}.` : `${rival} ganó la partida.`;
  return (
    <section className="fin" aria-live="polite">
      <div><h2>{titulo}</h2><p className="muted">{detalle} El resultado se suma a tu perfil y al ranking.</p></div>
      {!!p.rondas.length && (
        <table>
          <thead><tr><th>Ronda</th><th>Vos</th><th>{rival}</th><th>Resultado</th></tr></thead>
          <tbody>{p.rondas.map(r => (
            <tr key={r.numeroRonda}><td>{r.numeroRonda}</td><td>{r.miPuntaje}</td><td>{r.puntajeOponente}</td>
              <td>{r.empate ? "Empate" : r.ganadorId === miId ? "Ganaste" : "Perdiste"}</td></tr>
          ))}</tbody>
        </table>
      )}
      <div className="row"><Link className="btn primary" to="/desafios">Nuevo desafío</Link><Link className="btn" to="/perfil">Ver perfil</Link></div>
    </section>
  );
}
