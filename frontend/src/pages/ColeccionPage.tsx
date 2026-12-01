import { useMemo, useState } from "react";
import { cartasApi } from "../api/endpoints";
import { mensajeDe } from "../api/http";
import type { TipoCarta } from "../api/types";
import { Carta } from "../components/Carta";
import { Cargando, ErrorCarga } from "../components/Campo";
import { useToast } from "../components/Toast";
import { useCarga } from "../lib/hooks";
import { claseFaccion, nombreFaccion, textoHabilidad } from "../lib/textos";

const TIPOS: [TipoCarta | "TODOS", string][] = [["TODOS", "Todos los tipos"], ["UNIDAD", "Unidades"], ["ESPECIAL", "Especiales"], ["CLIMA", "Clima"], ["LIDER", "Líderes"]];

export function ColeccionPage() {
  const avisar = useToast();
  const { data, error, cargando, recargar } = useCarga(() => Promise.all([cartasApi.catalogo(), cartasApi.mias()]));
  const [faccion, setFaccion] = useState("TODAS");
  const [tipo, setTipo] = useState<TipoCarta | "TODOS">("TODOS");
  const [ocupado, setOcupado] = useState<number | null>(null);

  const [catalogo, mias] = data ?? [[], []];
  const copias = useMemo(() => Object.fromEntries(mias.map(cj => [cj.carta.id, cj.cantidad])) as Record<number, number>, [mias]);
  const facciones = useMemo(() => [...new Set(catalogo.map(c => c.faccion))].sort((a, b) => (a === "NEUTRAL" ? 1 : b === "NEUTRAL" ? -1 : a.localeCompare(b))), [catalogo]);

  if (cargando && !data) return <Cargando />;
  if (error) return <ErrorCarga mensaje={error} reintentar={recargar} />;

  const visibles = catalogo.filter(c => (faccion === "TODAS" || c.faccion === faccion) && (tipo === "TODOS" || c.tipo === tipo));
  const tengo = catalogo.filter(c => copias[c.id]).length;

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

  return (
    <>
      <div className="head"><div><h1>Colección</h1>
        <p>Tenés {tengo} de {catalogo.length} cartas. Al empezar recibís las neutrales, las unidades que no son héroes de cada facción y un líder por facción: alcanza para armar un mazo de cualquiera. Los héroes, los demás líderes y las especiales se desbloquean acá.</p></div></div>
      <section className="panel">
        <div className="chips" role="group" aria-label="Facción">
          <button className="chip" aria-pressed={faccion === "TODAS"} onClick={() => setFaccion("TODAS")}>Todas</button>
          {facciones.map(f => (
            <button key={f} className={`chip ${claseFaccion(f)}`} aria-pressed={faccion === f} onClick={() => setFaccion(f)}>
              <span className="swatch" />{nombreFaccion(f)}
            </button>
          ))}
        </div>
        <div className="chips" role="group" aria-label="Tipo">
          {TIPOS.map(([t, n]) => <button key={t} className="chip" aria-pressed={tipo === t} onClick={() => setTipo(t)}>{n}</button>)}
        </div>
      </section>
      {visibles.length ? (
        <div className="card-grid">
          {visibles.map(c => {
            const n = copias[c.id] ?? 0;
            return (
              <div key={c.id} className={`coll-item ${n ? "" : "lock"}`}>
                <Carta carta={c} />
                <span className="muted" style={{ fontSize: ".78rem" }}>{textoHabilidad(c.habilidad)}</span>
                <span className="copies">{n ? `${n} de ${c.maxCopias} ${c.maxCopias === 1 ? "copia" : "copias"}` : "Sin desbloquear"}</span>
                {n < c.maxCopias
                  ? <button className="btn small" disabled={ocupado === c.id} onClick={() => desbloquear(c.id, c.nombre)}>{n ? "+1 copia" : "Desbloquear"}</button>
                  : <span className="pill off">Completa</span>}
              </div>
            );
          })}
        </div>
      ) : <div className="empty"><h2>No hay cartas con estos filtros</h2></div>}
    </>
  );
}
