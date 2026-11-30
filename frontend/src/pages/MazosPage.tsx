import { useMemo, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { cartasApi, mazosApi } from "../api/endpoints";
import { mensajeDe } from "../api/http";
import type { Mazo } from "../api/types";
import { Cargando, ErrorCarga } from "../components/Campo";
import { useToast } from "../components/Toast";
import { useCarga } from "../lib/hooks";
import { claseFaccion, MAX_MAZOS_POR_FACCION, MIN_UNIDADES, nombreFaccion } from "../lib/textos";

export function MazosPage() {
  const avisar = useToast();
  const { data, error, cargando, recargar } = useCarga(() => Promise.all([mazosApi.listar(), cartasApi.catalogo()]));
  const [borrando, setBorrando] = useState<number | null>(null);
  const [ocupado, setOcupado] = useState<number | null>(null);

  const [mazos, catalogo] = data ?? [[], []];
  const facciones = useMemo(() => [...new Set(catalogo.filter(c => c.tipo === "LIDER").map(c => c.faccion))].sort(), [catalogo]);

  if (cargando && !data) return <Cargando />;
  if (error) return <ErrorCarga mensaje={error} reintentar={recargar} />;

  async function accion(id: number, fn: () => Promise<unknown>, ok: string) {
    setOcupado(id);
    try {
      await fn();
      await recargar();
      avisar(ok);
    } catch (e) {
      avisar(mensajeDe(e), { error: true });
    } finally {
      setOcupado(null);
      setBorrando(null);
    }
  }

  return (
    <>
      <div className="head"><div><h1>Mazos</h1>
        <p>Hasta {MAX_MAZOS_POR_FACCION} mazos por facción. Para desafiar necesitás uno activo, con al menos {MIN_UNIDADES} unidades. Solo puede haber un mazo activo por facción.</p></div></div>
      <section className="facciones">
        {facciones.map(f => {
          const propios = mazos.filter(m => m.faccion === f);
          return (
            <div key={f} className={`faccion ${claseFaccion(f)}`}>
              <div className="faccion-name"><span className="swatch" />{nombreFaccion(f)}
                <span className="muted mono" style={{ fontWeight: 500 }}>{propios.length}/{MAX_MAZOS_POR_FACCION}</span></div>
              <div className="decks">
                {propios.map(m => (
                  <MazoTile key={m.id} mazo={m} ocupado={ocupado === m.id} borrando={borrando === m.id}
                    onActivar={() => accion(m.id, () => mazosApi.activar(m.id), `«${m.nombre}» es tu mazo activo de ${nombreFaccion(m.faccion)}.`)}
                    onBorrar={() => setBorrando(m.id)} onCancelarBorrar={() => setBorrando(null)}
                    onConfirmarBorrar={() => accion(m.id, () => mazosApi.borrar(m.id), `«${m.nombre}» borrado. Si ya se había jugado, quedó archivado.`)} />
                ))}
                {propios.length < MAX_MAZOS_POR_FACCION && <Link className="slot" to={`/mazos/nuevo?faccion=${f}`}>+ Nuevo mazo</Link>}
              </div>
            </div>
          );
        })}
      </section>
    </>
  );
}

interface TileProps {
  mazo: Mazo; ocupado: boolean; borrando: boolean;
  onActivar: () => void; onBorrar: () => void; onCancelarBorrar: () => void; onConfirmarBorrar: () => void;
}

function MazoTile({ mazo, ocupado, borrando, onActivar, onBorrar, onCancelarBorrar, onConfirmarBorrar }: TileProps) {
  const navigate = useNavigate();
  const u = mazo.totalUnidades, ok = u >= MIN_UNIDADES, activo = mazo.estado === "ACTIVO";
  const total = mazo.cartas.reduce((n, c) => n + c.cantidad, 0);
  return (
    <article className={`deck ${claseFaccion(mazo.faccion)} ${activo ? "activo" : ""}`}>
      <div className="row between"><h3>{mazo.nombre}</h3><span className={`pill ${activo ? "ok" : "off"}`}>{activo ? "Activo" : "Inactivo"}</span></div>
      <p className="muted small">{mazo.lider?.nombre ?? "Sin líder"} · {total} cartas</p>
      <div>
        <div className="row between small"><span>Unidades</span><span className="mono">{u}/{MIN_UNIDADES}</span></div>
        <div className="bar"><i style={{ width: `${Math.min(100, (u / MIN_UNIDADES) * 100)}%` }} /></div>
      </div>
      {borrando ? (
        <div className="confirm">
          <span>¿Borrar «{mazo.nombre}»? Si ya se usó en partidas, se archiva: deja de verse y de contar para el límite.</span>
          <div className="row">
            <button className="btn small danger solid" disabled={ocupado} onClick={onConfirmarBorrar}>Borrar</button>
            <button className="btn small" onClick={onCancelarBorrar}>Cancelar</button>
          </div>
        </div>
      ) : (
        <>
          <div className="row">
            <button className="btn small" onClick={() => navigate(`/mazos/${mazo.id}`)}>Editar</button>
            {!activo && <button className="btn small" disabled={!ok || ocupado} title={ok ? "" : `Faltan ${MIN_UNIDADES - u} unidades`} onClick={onActivar}>Activar</button>}
            <button className="btn small danger" onClick={onBorrar}>Borrar</button>
          </div>
          {!ok && <span className="muted small">Faltan {MIN_UNIDADES - u} unidades para activarlo.</span>}
        </>
      )}
    </article>
  );
}
