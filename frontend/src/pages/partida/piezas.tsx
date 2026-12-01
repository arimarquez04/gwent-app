import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import type { CartaPartida, FilaCampo, JugadorPartida, Partida } from "../../api/types";
import { Avatar } from "../../components/Avatar";
import { Carta } from "../../components/Carta";
import { Dialogo } from "../../components/Dialogo";
import { Icono } from "../../components/Icono";
import { NOMBRE_FILA, textoHabilidad } from "../../lib/textos";
import { filaDe } from "./reglas";

export function BarraJugador({ j, nombre, rival, turno, lider }: { j: JugadorPartida; nombre: string; rival?: boolean; turno: boolean; lider?: ReactNode }) {
  const estado = j.paso ? "Pasó" : turno ? "Juega" : "Espera";
  return (
    <div className={`pbar ${turno ? "en-turno" : ""}`}>
      <div className="who">
        <Avatar nombre={nombre} tam="sm" />
        <b>{nombre}</b>
        <span className="lives" role="img" aria-label={`${j.vidas} ${j.vidas === 1 ? "vida" : "vidas"}`}>
          {[0, 1].map(i => <i key={i} className={i < j.vidas ? "on" : ""} />)}
        </span>
      </div>
      <dl className="pinfo">
        <div><dt>Mano</dt><dd className="mono">{j.manoCount}</dd></div>
        <div><dt>Mazo</dt><dd className="mono">{j.mazoCount}</dd></div>
        <div><dt>Cementerio</dt><dd className="mono">{j.cementerio.length}</dd></div>
      </dl>
      {lider ?? (rival && j.lider && (
        <span className={`leader-chip ${j.liderUsado ? "used" : ""}`} title={textoHabilidad(j.lider.habilidad)}>
          <Icono nombre="estrella" tam={14} />Líder: {j.lider.nombre}{j.liderUsado && <span className="visually-hidden"> (usado)</span>}
        </span>
      ))}
      <span className={`state-pill ${turno ? "turn" : ""} ${j.paso ? "paso" : ""}`}>{estado}</span>
    </div>
  );
}

export function Lado({ j, orden, clima, titulo, filaElegible, onFila, objetivo, onObjetivo }: {
  j: JugadorPartida; orden: FilaCampo[]; clima: Set<FilaCampo>; titulo: string;
  filaElegible?: (f: FilaCampo) => boolean; onFila?: (f: FilaCampo) => void;
  objetivo?: (c: CartaPartida) => boolean; onObjetivo?: (c: CartaPartida) => void;
}) {
  return (
    <div className="filas" role="group" aria-label={titulo}>
      {orden.map(f => {
        const { cartas, fuerza, slot } = filaDe(j.tablero, f);
        const elegible = filaElegible?.(f) ?? false;
        return (
          <div key={f} className={`fila ${clima.has(f) ? "clima" : ""} ${elegible ? "elegible" : ""}`}>
            <div className="fila-name">
              <span>{NOMBRE_FILA[f]}{clima.has(f) && <span className="clima-tag"> · clima</span>}</span>
              <span className={`horn ${slot ? "on" : ""}`} title={slot ? textoHabilidad(slot.habilidad) : "Espacio lateral libre"}>{slot ? slot.nombre : "Lateral libre"}</span>
            </div>
            <div className="fila-total" aria-label={`Fuerza de ${NOMBRE_FILA[f]}: ${fuerza}`}>{fuerza}</div>
            <div className="fila-cards">
              {cartas.map(c => {
                const esObj = objetivo?.(c) ?? false;
                return <Carta key={c.id} carta={c} mini objetivo={esObj} onClick={esObj ? () => onObjetivo?.(c) : undefined} />;
              })}
              {!cartas.length && <span className="fila-vacia" aria-hidden="true" />}
            </div>
            {/* Botón real sobre toda la fila mientras se elige dónde jugar: tecla y foco nativos. */}
            {elegible && <button type="button" className="fila-hit" onClick={() => onFila?.(f)}>Jugar en {NOMBRE_FILA[f]}</button>}
          </div>
        );
      })}
    </div>
  );
}

/** Elegir una carta (cementerio propio o rival) en un diálogo modal; Esc o Cancelar lo cierran. */
export function Selector({ abierto, titulo, cartas, onElegir, onCancelar, saltar }: {
  abierto: boolean; titulo: string; cartas: CartaPartida[]; onElegir: (c: CartaPartida | null) => void; onCancelar: () => void; saltar?: string;
}) {
  return (
    <Dialogo abierto={abierto} titulo={titulo} onCerrar={onCancelar} ancho="lg">
      <div className="dialogo-body">
        <ul className="selector-cartas">
          {cartas.map((c, i) => (
            <li key={c.id}><Carta carta={c} onClick={() => onElegir(c)} autoFoco={i === 0} /></li>
          ))}
        </ul>
      </div>
      <div className="dialogo-acciones">
        <button type="button" className="btn" onClick={onCancelar}>Cancelar</button>
        {saltar && <button type="button" className="btn primary" onClick={() => onElegir(null)}>{saltar}</button>}
      </div>
    </Dialogo>
  );
}

export function Final({ p, miId, rival }: { p: Partida; miId: string; rival: string }) {
  const gane = !p.empate && p.ganadorId === miId;
  const titulo = p.empate ? "Empate" : gane ? "Ganaste" : "Perdiste";
  const detalle = p.abandonadaPor
    ? (p.abandonadaPor === miId ? "Abandonaste la partida." : `${rival} abandonó la partida.`)
    : p.empate ? "Los dos se quedaron sin vidas en la misma ronda." : gane ? `Le ganaste a ${rival}.` : `${rival} ganó la partida.`;
  return (
    <section className={`fin ${p.empate ? "empate" : gane ? "gane" : "perdi"}`} aria-labelledby="titulo-fin">
      <div className="fin-head">
        <span className="fin-icono"><Icono nombre={gane ? "estrella" : "bandera"} tam={26} /></span>
        <div>
          <h2 id="titulo-fin">{titulo}</h2>
          <p className="muted">{detalle} El resultado se suma a tu perfil y al ranking.</p>
        </div>
      </div>
      {!!p.rondas.length && (
        <div className="tabla-scroll">
          <table>
            <caption className="visually-hidden">Puntaje por ronda</caption>
            <thead><tr><th scope="col">Ronda</th><th scope="col">Vos</th><th scope="col">{rival}</th><th scope="col">Resultado</th></tr></thead>
            <tbody>{p.rondas.map(r => (
              <tr key={r.numeroRonda}><th scope="row">{r.numeroRonda}</th><td>{r.miPuntaje}</td><td>{r.puntajeOponente}</td>
                <td>{r.empate ? "Empate" : r.ganadorId === miId ? "Ganaste" : "Perdiste"}</td></tr>
            ))}</tbody>
          </table>
        </div>
      )}
      <div className="row"><Link className="btn primary" to="/desafios">Nuevo desafío</Link><Link className="btn" to="/perfil">Ver perfil</Link></div>
    </section>
  );
}
