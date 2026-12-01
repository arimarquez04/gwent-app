import { useMemo, useState } from "react";
import { cartasApi } from "../api/endpoints";
import { mensajeDe } from "../api/http";
import type { TipoCarta } from "../api/types";
import { Carta } from "../components/Carta";
import { Cargando, ErrorCarga, Vacio } from "../components/Estados";
import { Icono } from "../components/Icono";
import { useToast } from "../components/Toast";
import { useCarga, useTitulo } from "../lib/hooks";
import { claseFaccion, nombreFaccion, textoHabilidad } from "../lib/textos";

const TIPOS: [TipoCarta | "TODOS", string][] = [["TODOS", "Todos"], ["UNIDAD", "Unidades"], ["ESPECIAL", "Especiales"], ["CLIMA", "Clima"], ["LIDER", "Líderes"]];

export function ColeccionPage() {
  useTitulo("Colección");
  const avisar = useToast();
  const { data, error, cargando, recargar } = useCarga(() => Promise.all([cartasApi.catalogo(), cartasApi.mias()]));
  const [faccion, setFaccion] = useState("TODAS");
  const [tipo, setTipo] = useState<TipoCarta | "TODOS">("TODOS");
  const [busqueda, setBusqueda] = useState("");
  const [ocupado, setOcupado] = useState<number | null>(null);

  const [catalogo, mias] = data ?? [[], []];
  const copias = useMemo(() => Object.fromEntries(mias.map(cj => [cj.carta.id, cj.cantidad])) as Record<number, number>, [mias]);
  const facciones = useMemo(() => [...new Set(catalogo.map(c => c.faccion))].sort((a, b) => (a === "NEUTRAL" ? 1 : b === "NEUTRAL" ? -1 : a.localeCompare(b))), [catalogo]);

  if (cargando && !data) return <Cargando texto="Cargando la colección…" />;
  if (error) return <ErrorCarga mensaje={error} reintentar={recargar} />;

  const q = busqueda.trim().toLocaleLowerCase("es");
  const visibles = catalogo.filter(c =>
    (faccion === "TODAS" || c.faccion === faccion) && (tipo === "TODOS" || c.tipo === tipo) &&
    (!q || c.nombre.toLocaleLowerCase("es").includes(q) || textoHabilidad(c.habilidad).toLocaleLowerCase("es").includes(q)));
  const tengo = catalogo.filter(c => copias[c.id]).length;
  const hayFiltros = faccion !== "TODAS" || tipo !== "TODOS" || !!q;

  async function desbloquear(id: number, nombre: string) {
    setOcupado(id);
    try {
      await cartasApi.desbloquear([id]);
      await recargar();
      avisar(`${nombre}: desbloqueaste una copia.`);
    } catch (e) {
      avisar(mensajeDe(e), { error: true });
    } finally {
      setOcupado(null);
    }
  }

  function limpiar() {
    setFaccion("TODAS");
    setTipo("TODOS");
    setBusqueda("");
  }

  return (
    <>
      <div className="head">
        <div>
          <h1>Colección</h1>
          <p>Al empezar recibís las neutrales, las unidades que no son héroes de cada facción y un líder por facción: alcanza para armar un mazo de cualquiera. Los héroes, los demás líderes y las especiales se desbloquean acá.</p>
        </div>
        <div className="progreso">
          <span className="label">Desbloqueadas</span>
          <b className="mono">{tengo}<span className="muted"> / {catalogo.length}</span></b>
          <progress value={tengo} max={Math.max(1, catalogo.length)} aria-label="Cartas desbloqueadas" />
        </div>
      </div>

      <search className="panel filtros">
        <div className="field buscar">
          <label htmlFor="buscar-carta" className="visually-hidden">Buscar carta</label>
          <div className="input-wrap con-icono">
            <Icono nombre="buscar" />
            <input id="buscar-carta" type="search" placeholder="Buscar por nombre o habilidad" value={busqueda}
              autoComplete="off" spellCheck={false} onChange={e => setBusqueda(e.target.value)} />
          </div>
        </div>
        <div className="chips" role="group" aria-label="Facción">
          <button type="button" className="chip" aria-pressed={faccion === "TODAS"} onClick={() => setFaccion("TODAS")}>Todas</button>
          {facciones.map(f => (
            <button type="button" key={f} className={`chip ${claseFaccion(f)}`} aria-pressed={faccion === f} onClick={() => setFaccion(f)}>
              <span className="swatch" />{nombreFaccion(f)}
            </button>
          ))}
        </div>
        <div className="chips" role="group" aria-label="Tipo de carta">
          {TIPOS.map(([t, n]) => <button type="button" key={t} className="chip" aria-pressed={tipo === t} onClick={() => setTipo(t)}>{n}</button>)}
        </div>
      </search>

      <p className="muted small" role="status">{visibles.length === catalogo.length ? `${catalogo.length} cartas` : `${visibles.length} de ${catalogo.length} cartas`}</p>

      {visibles.length ? (
        <ul className="card-grid">
          {visibles.map(c => {
            const n = copias[c.id] ?? 0;
            const hab = textoHabilidad(c.habilidad);
            return (
              <li key={c.id} className={`coll-item ${n ? "" : "lock"}`}>
                <Carta carta={c} />
                <div className="coll-info">
                  <span className="copies mono">{n ? `${n} de ${c.maxCopias}` : "Bloqueada"}</span>
                  {hab && <p className="hab-text">{hab}</p>}
                  {n < c.maxCopias
                    ? <button type="button" className="btn small" disabled={ocupado === c.id} onClick={() => desbloquear(c.id, c.nombre)}>
                        {ocupado === c.id ? "Desbloqueando…" : n ? "+1 copia" : "Desbloquear"}
                      </button>
                    : <span className="pill ok"><Icono nombre="check" tam={14} />Completa</span>}
                </div>
              </li>
            );
          })}
        </ul>
      ) : (
        <Vacio titulo="No hay cartas con estos filtros" accion={hayFiltros && <button type="button" className="btn" onClick={limpiar}>Quitar filtros</button>}>
          Probá con otra facción, otro tipo u otra búsqueda.
        </Vacio>
      )}
    </>
  );
}
