import { useCallback, useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { partidasApi } from "../../api/endpoints";
import { ApiError, mensajeDe } from "../../api/http";
import type { CartaPartida, FilaCampo, JugarCartaRequest, Partida, UsarLiderRequest } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { Carta } from "../../components/Carta";
import { Confirmar } from "../../components/Dialogo";
import { Cargando, ErrorCarga, Vacio } from "../../components/Estados";
import { Icono } from "../../components/Icono";
import { useToast } from "../../components/Toast";
import { useApodos, useIntervalo, useTitulo } from "../../lib/hooks";
import { LIDER_AUTOMATICO, textoHabilidad } from "../../lib/textos";
import { BarraJugador, Final, Lado, Selector } from "./piezas";
import { filaDe, filasConClima, ORDEN_PROPIO, ORDEN_RIVAL, POLLING_MS, revivibles, textoEstado, type Jugada, type ModoLider } from "./reglas";

/** /partida: la partida en curso del jugador. /partida/:id: una partida concreta. */
export function PartidaPage() {
  useTitulo("Partida");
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
      <Vacio titulo="No tenés una partida en curso" accion={<>
        <Link className="btn primary" to="/desafios">Ir a desafíos</Link>
        <button type="button" className="btn" onClick={() => void cargar()}><Icono nombre="recargar" />Buscar de nuevo</button>
      </>}>
        Una partida empieza cuando alguien acepta un desafío tuyo o vos aceptás uno.
      </Vacio>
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
  useTitulo(terminada ? "Partida terminada" : miTurno ? "Tu turno" : enMulligan ? "Cambiá cartas" : `Turno de ${rival}`);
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
  const clima = filasConClima(p.climaEnCampo);
  const voy = p.yo.fuerzaTotal - p.oponente.fuerzaTotal;

  return (
    <>
      <div className="head">
        <div>
          <h1>Partida contra {rival}</h1>
          <p>Ronda {p.rondaActual} · la gana quien tenga más fuerza cuando los dos pasan. Perdés al quedarte sin vidas.</p>
        </div>
      </div>
      {terminada && <Final p={p} miId={claims?.userId ?? ""} rival={rival} />}
      <section className={`mesa ${miTurno ? "mi-turno" : ""}`} aria-label="Mesa de juego" aria-busy={ocupado || undefined}>
        <BarraJugador j={p.oponente} nombre={rival} rival turno={p.estado === "EN_CURSO" && !p.esMiTurno} />
        {!!p.oponente.cartasReveladas?.length && (
          <div className="reveladas"><span className="label claro">Cartas reveladas de su mano</span>
            <div className="fila-cards">{p.oponente.cartasReveladas.map(c => <Carta key={c.id} carta={c} mini />)}</div></div>
        )}
        <Lado j={p.oponente} titulo={`Campo de ${rival}`} orden={ORDEN_RIVAL} clima={clima} />

        <div className="centro">
          <div className="climas">
            {p.climaEnCampo.length
              ? p.climaEnCampo.map(c => <span key={c.id} className="clima-chip" title={textoHabilidad(c.habilidad)}>{c.nombre}</span>)
              : <span className="muted-felt small">Sin clima</span>}
          </div>
          <div className="marcador-box">
            <div className="ronda">Ronda {p.rondaActual}</div>
            <div className="marcador" role="img" aria-label={`Vos ${p.yo.fuerzaTotal}, ${rival} ${p.oponente.fuerzaTotal}`}>
              <span className={`n ${voy > 0 ? "lider" : ""}`}>{p.yo.fuerzaTotal}</span><span className="sep">–</span>
              <span className={`n ${voy < 0 ? "lider" : ""}`}>{p.oponente.fuerzaTotal}</span>
            </div>
          </div>
          <ol className="feed" aria-label="Rondas jugadas">
            {p.rondas.map(r => (
              <li key={r.numeroRonda}>R{r.numeroRonda}: {r.miPuntaje}–{r.puntajeOponente} · {r.empate ? "empate" : r.ganadorId === claims?.userId ? "ganaste" : "ganó " + rival}</li>
            ))}
          </ol>
        </div>

        <Lado j={p.yo} titulo="Tu campo" orden={ORDEN_PROPIO} clima={clima}
          filaElegible={filaElegible} onFila={elegirFila}
          objetivo={esObjetivoDecoy} onObjetivo={c => jugada && void enviar({ cartaPartidaId: jugada.carta.id, targetCartaId: c.id })} />
        <BarraJugador j={p.yo} nombre="Vos" turno={p.estado === "EN_CURSO" && p.esMiTurno}
          lider={lider && (
            <button type="button" className={`leader-chip ${p.yo.liderUsado ? "used" : ""} ${liderDisponible ? "disponible" : ""}`}
              disabled={!liderDisponible || ocupado} onClick={usarLider} title={`${lider.nombre} · ${textoHabilidad(lider.habilidad)}`}>
              <Icono nombre="estrella" tam={14} />
              Líder: {lider.nombre}{LIDER_AUTOMATICO.has(lider.habilidad) ? " (automático)" : p.yo.liderUsado ? " (usado)" : ""}
            </button>
          )} />

        <div className="mano" role="group" aria-label="Tu mano">
          {(p.yo.mano ?? []).map(c => (
            <Carta key={c.id} carta={c} onClick={() => tocarMano(c)}
              disabled={ocupado || !(enMulligan || miTurno)}
              seleccionada={jugada?.carta.id === c.id || descartes.includes(c.id) || mulligan.includes(c.id)}
              marcada={mulligan.includes(c.id) ? "Cambiar" : descartes.includes(c.id) ? "Descartar" : undefined} />
          ))}
          {!p.yo.mano?.length && <span className="muted-felt">No te quedan cartas en la mano.</span>}
        </div>

        <div className="acciones">
          <p className="hint" role="status">
            {ocupado ? "Enviando la jugada…" : textoEstado(p, { enMulligan, miTurno, jugada, modoLider, rival, descartes: descartes.length, mulligan: mulligan.length })}
          </p>
          {enMulligan && (
            <button type="button" className="btn primary" disabled={ocupado} onClick={() => ejecutar(() => partidasApi.mulligan(p.id, mulligan)).then(() => setMulligan([]))}>
              {mulligan.length ? `Cambiar ${mulligan.length} y empezar` : "Quedarme con esta mano"}
            </button>
          )}
          {modoLider === "descartar" && (
            <>
              <button type="button" className="btn primary" disabled={ocupado || descartes.length !== 2} onClick={() => liderAccion({ descartarIds: descartes })}>Descartar y robar</button>
              <button type="button" className="btn" onClick={() => { setModoLider(null); setDescartes([]); }}>Cancelar</button>
            </>
          )}
          {(jugada?.paso === "fila" || jugada?.paso === "objetivo" || jugada?.paso === "reviveFila") && (
            <button type="button" className="btn" onClick={() => setJugada(null)}>Cancelar jugada</button>
          )}
          {miTurno && !jugada && !modoLider && (
            <button type="button" className="btn primary" disabled={ocupado} onClick={() => ejecutar(() => partidasApi.pasar(p.id), "Pasaste la ronda.")}>Pasar ronda</button>
          )}
          {!terminada && <button type="button" className="btn danger" disabled={ocupado} onClick={() => setConfirmarAbandono(true)}><Icono nombre="bandera" tam={18} />Abandonar</button>}
        </div>
      </section>

      <Selector abierto={jugada?.paso === "revive"} titulo={jugada ? `${jugada.carta.nombre}: elegí a quién revivir` : ""}
        cartas={revivibles(p.yo.cementerio)} onElegir={elegirRevive} saltar="No revivir" onCancelar={() => setJugada(null)} />
      <Selector abierto={modoLider === "robar"} titulo="Elegí una carta del cementerio rival para llevarla a tu mano" cartas={p.oponente.cementerio}
        onElegir={c => c && void liderAccion({ targetCartaPartidaId: c.id })} onCancelar={() => setModoLider(null)} />
      <Selector abierto={modoLider === "restaurar"} titulo="Elegí una carta de tu cementerio para llevarla a tu mano" cartas={p.yo.cementerio}
        onElegir={c => c && void liderAccion({ targetCartaPartidaId: c.id })} onCancelar={() => setModoLider(null)} />
      <Confirmar abierto={confirmarAbandono} peligro titulo="¿Abandonar la partida?" confirmar="Abandonar"
        mensaje="La partida termina y cuenta como derrota para vos."
        onCancelar={() => setConfirmarAbandono(false)}
        onConfirmar={() => { setConfirmarAbandono(false); void ejecutar(() => partidasApi.abandonar(p.id)); }} />
    </>
  );
}
