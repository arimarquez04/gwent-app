import { useEffect, useMemo, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { cartasApi, mazosApi } from "../api/endpoints";
import { mensajeDe } from "../api/http";
import type { CartaJugador, Mazo, TipoCarta } from "../api/types";
import { Carta } from "../components/Carta";
import { Cargando, ErrorCarga, Vacio } from "../components/Estados";
import { Icono } from "../components/Icono";
import { useToast } from "../components/Toast";
import { useCarga, useTitulo } from "../lib/hooks";
import { claseFaccion, MIN_UNIDADES, nombreFaccion, textoHabilidad } from "../lib/textos";

/** Crear (/mazos/nuevo?faccion=X) o editar (/mazos/:id) un mazo. */
export function MazoEditorPage() {
  const { id } = useParams();
  const [params] = useSearchParams();
  const editando = id ? Number(id) : null;
  useTitulo(editando ? "Editar mazo" : "Nuevo mazo");
  const { data, error, cargando, recargar } = useCarga(
    () => Promise.all([cartasApi.mias(), editando ? mazosApi.obtener(editando) : Promise.resolve(null)]), [editando]);

  if (cargando && !data) return <Cargando texto="Cargando el mazo…" />;
  if (error || !data) return <ErrorCarga mensaje={error ?? "Sin datos"} reintentar={recargar} />;
  const [mias, mazo] = data;
  const faccion = mazo?.faccion ?? params.get("faccion") ?? "";
  if (!faccion) return <ErrorCarga mensaje="Falta la facción del mazo." />;
  return <Editor mias={mias} mazo={mazo} faccion={faccion} />;
}

const FILTROS: [TipoCarta | "TODOS", string][] = [["TODOS", "Todas"], ["UNIDAD", "Unidades"], ["ESPECIAL", "Especiales"], ["CLIMA", "Clima"]];

function Editor({ mias, mazo, faccion }: { mias: CartaJugador[]; mazo: Mazo | null; faccion: string }) {
  const navigate = useNavigate();
  const avisar = useToast();
  const [nombre, setNombre] = useState(mazo?.nombre ?? "");
  const [lider, setLider] = useState<number | null>(mazo?.lider?.id ?? null);
  const [cartas, setCartas] = useState<Record<number, number>>(
    () => Object.fromEntries((mazo?.cartas ?? []).map(c => [c.cartaCatalogoId, c.cantidad])));
  const [filtro, setFiltro] = useState<TipoCarta | "TODOS">("TODOS");
  const [errorNombre, setErrorNombre] = useState<string>();
  const [enviando, setEnviando] = useState(false);

  useEffect(() => { window.scrollTo(0, 0); }, []);

  const tengo = useMemo(() => Object.fromEntries(mias.map(cj => [cj.carta.id, cj.cantidad])) as Record<number, number>, [mias]);
  const disponibles = mias.map(cj => cj.carta)
    .filter(c => (c.faccion === faccion || c.faccion === "NEUTRAL") && c.tipo !== "LIDER")
    .sort((a, b) => (a.tipo === "UNIDAD" ? 0 : 1) - (b.tipo === "UNIDAD" ? 0 : 1) || (b.fuerza ?? 0) - (a.fuerza ?? 0));
  const visibles = disponibles.filter(c => filtro === "TODOS" || c.tipo === filtro);
  const lideres = mias.map(cj => cj.carta).filter(c => c.tipo === "LIDER" && c.faccion === faccion);
  const porId = Object.fromEntries(mias.map(cj => [cj.carta.id, cj.carta]));

  const unidades = Object.entries(cartas).reduce((n, [cid, k]) => n + (porId[+cid]?.tipo === "UNIDAD" ? k : 0), 0);
  const total = Object.values(cartas).reduce((a, b) => a + b, 0);
  const ok = unidades >= MIN_UNIDADES;
  const problemas = [
    !nombre.trim() && "Poné un nombre al mazo.",
    !ok && `Faltan ${MIN_UNIDADES - unidades} unidades para poder activarlo (podés guardarlo igual).`,
    !lider && "Sin líder: se puede jugar, pero sin habilidad de líder.",
  ].filter(Boolean) as string[];

  const cambiar = (cid: number, delta: number) => setCartas(prev => {
    const n = Math.max(0, Math.min(tengo[cid] ?? 0, (prev[cid] ?? 0) + delta));
    const next = { ...prev, [cid]: n };
    if (!n) delete next[cid];
    return next;
  });

  async function guardar(activar: boolean) {
    if (!nombre.trim()) {
      setErrorNombre("Poné un nombre al mazo.");
      document.getElementById("ed-nombre")?.focus();
      return;
    }
    const cardEntries = Object.entries(cartas).map(([cid, cantidad]) => ({ cartaCatalogoId: +cid, cantidad }));
    setEnviando(true);
    try {
      let guardado = mazo
        ? await mazosApi.actualizar(mazo.id, { nombre: nombre.trim(), liderId: lider ?? -1, cardEntries })
        : await mazosApi.crear({ nombre: nombre.trim(), faccion, liderId: lider, cardEntries });
      if (activar) guardado = await mazosApi.activar(guardado.id);
      if (mazo?.estado === "ACTIVO" && guardado.estado === "INACTIVO") {
        avisar(`Guardado. El mazo quedó inactivo: tiene ${guardado.totalUnidades} unidades y el mínimo es ${MIN_UNIDADES}.`);
      } else {
        avisar(activar ? `«${guardado.nombre}» guardado y activado.` : `«${guardado.nombre}» guardado.`);
      }
      navigate("/mazos");
    } catch (e) {
      avisar(mensajeDe(e), { error: true });
    } finally {
      setEnviando(false);
    }
  }

  const orden = Object.entries(cartas).sort((a, b) => (porId[+b[0]]?.fuerza ?? 0) - (porId[+a[0]]?.fuerza ?? 0));

  return (
    <>
      <div className="head">
        <div>
          <Link to="/mazos" className="volver"><Icono nombre="volver" tam={18} />Mazos</Link>
          <h1>{mazo ? "Editar mazo" : "Nuevo mazo"}</h1>
          <p>Solo aparecen las cartas de tu colección, de la facción del mazo y neutrales. No podés poner más copias de las que tenés.</p>
        </div>
      </div>
      <div className="editor">
        <section className="panel" aria-labelledby="titulo-disponibles">
          <div className="grid-2 compacto">
            <div className="field">
              <label htmlFor="ed-nombre">Nombre</label>
              <input id="ed-nombre" value={nombre} maxLength={60} placeholder="Por ejemplo: Muralla del norte"
                aria-invalid={errorNombre ? true : undefined} aria-describedby={errorNombre ? "ed-nombre-nota" : undefined}
                onChange={e => { setNombre(e.target.value); setErrorNombre(undefined); }} />
              {errorNombre && <span id="ed-nombre-nota" className="err"><Icono nombre="alerta" tam={14} />{errorNombre}</span>}
            </div>
            <div className="field">
              <span className="label-campo">Facción</span>
              <span className={`faccion-valor ${claseFaccion(faccion)}`}><span className="swatch" />{nombreFaccion(faccion)}</span>
            </div>
          </div>
          <div className="field">
            <label htmlFor="ed-lider">Líder</label>
            <select id="ed-lider" value={lider ?? ""} onChange={e => setLider(e.target.value ? +e.target.value : null)}
              aria-describedby={!lideres.length ? "ed-lider-nota" : undefined}>
              <option value="">Sin líder</option>
              {lideres.map(l => <option key={l.id} value={l.id}>{l.nombre} · {textoHabilidad(l.habilidad)}</option>)}
            </select>
            {!lideres.length && <span id="ed-lider-nota" className="hint">No tenés líderes de esta facción.</span>}
          </div>

          <div className="row between">
            <h2 id="titulo-disponibles">Cartas disponibles</h2>
            <div className="chips" role="group" aria-label="Tipo de carta">
              {FILTROS.map(([t, n]) => <button type="button" key={t} className="chip" aria-pressed={filtro === t} onClick={() => setFiltro(t)}>{n}</button>)}
            </div>
          </div>
          {visibles.length ? (
            <ul className="pick">
              {visibles.map(c => {
                const n = cartas[c.id] ?? 0;
                const max = tengo[c.id] ?? 0;
                return (
                  <li key={c.id} className={`pick-item ${n ? "en-mazo" : ""}`}>
                    <Carta carta={c} mini />
                    <div className="pick-info">
                      <b>{c.nombre}</b>
                      <span className="muted small">{textoHabilidad(c.habilidad) || "Sin habilidad"}</span>
                      <div className="stepper">
                        <button type="button" onClick={() => cambiar(c.id, -1)} disabled={!n} aria-label={`Quitar una copia de ${c.nombre}`}><Icono nombre="menos" tam={16} /></button>
                        <output className="mono" aria-label={`${n} de ${max} copias de ${c.nombre} en el mazo`}>{n}<span className="muted">/{max}</span></output>
                        <button type="button" onClick={() => cambiar(c.id, 1)} disabled={n >= max} aria-label={`Agregar una copia de ${c.nombre}`}><Icono nombre="mas" tam={16} /></button>
                      </div>
                    </div>
                  </li>
                );
              })}
            </ul>
          ) : disponibles.length
            ? <Vacio sinPanel titulo="No hay cartas de este tipo">Elegí otro filtro.</Vacio>
            : <Vacio sinPanel titulo="No tenés cartas de esta facción" accion={<Link className="btn" to="/coleccion">Ir a la colección</Link>}>Desbloqueá algunas en la colección.</Vacio>}
        </section>

        <aside className="panel summary" aria-labelledby="titulo-resumen">
          <h2 id="titulo-resumen">{nombre.trim() || "Mazo sin nombre"}</h2>
          <div>
            <div className="row between"><span className="label">Unidades</span><span className="mono">{unidades} / {MIN_UNIDADES}</span></div>
            <div className={`meter ${ok ? "ok" : ""}`} aria-hidden="true"><i style={{ inlineSize: `${Math.min(100, (unidades / MIN_UNIDADES) * 100)}%` }} /></div>
          </div>
          <p className="muted small">{total} cartas en total · {total - unidades} especiales y de clima</p>
          {problemas.length
            ? <ul className="problems">{problemas.map(p => <li key={p}>{p}</li>)}</ul>
            : <span className="pill ok inicio"><Icono nombre="check" tam={14} />Listo para activar</span>}
          <div className="deck-list">
            {orden.map(([cid, n]) => (
              <div key={cid}><span>{porId[+cid]?.nombre ?? `Carta ${cid}`}</span><span className="mono">×{n}</span></div>
            ))}
            {!total && <p className="muted small">Agregá cartas desde la lista.</p>}
          </div>
          <div className="row">
            <button type="button" className="btn primary" disabled={enviando} onClick={() => guardar(false)}>{enviando ? "Guardando…" : "Guardar"}</button>
            {mazo?.estado !== "ACTIVO" && <button type="button" className="btn" disabled={enviando || !ok} onClick={() => guardar(true)}>Guardar y activar</button>}
          </div>
        </aside>
      </div>
    </>
  );
}
