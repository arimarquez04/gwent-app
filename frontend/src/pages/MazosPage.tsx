import { useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { cartasApi, mazosApi } from "../api/endpoints";
import { mensajeDe } from "../api/http";
import type { Mazo } from "../api/types";
import { Confirmar } from "../components/Dialogo";
import { Cargando, ErrorCarga } from "../components/Estados";
import { Icono } from "../components/Icono";
import { useToast } from "../components/Toast";
import { useCarga, useTitulo } from "../lib/hooks";
import { claseFaccion, MAX_MAZOS_POR_FACCION, MIN_UNIDADES, nombreFaccion } from "../lib/textos";

export function MazosPage() {
  useTitulo("Mazos");
  const avisar = useToast();
  const { data, error, cargando, recargar } = useCarga(() => Promise.all([mazosApi.listar(), cartasApi.catalogo()]));
  const [aBorrar, setABorrar] = useState<Mazo | null>(null);
  const [ocupado, setOcupado] = useState<number | null>(null);

  const [mazos, catalogo] = data ?? [[], []];
  const facciones = useMemo(() => [...new Set(catalogo.filter(c => c.tipo === "LIDER").map(c => c.faccion))].sort(), [catalogo]);

  if (cargando && !data) return <Cargando texto="Cargando tus mazos…" />;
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
    }
  }

  function confirmarBorrado() {
    const m = aBorrar;
    setABorrar(null);
    if (m) void accion(m.id, () => mazosApi.borrar(m.id), `«${m.nombre}» borrado. Si ya se había jugado, quedó archivado.`);
  }

  const activos = mazos.filter(m => m.estado === "ACTIVO").length;

  return (
    <>
      <div className="head">
        <div>
          <h1>Mazos</h1>
          <p>Hasta {MAX_MAZOS_POR_FACCION} mazos por facción y uno activo por facción. Para activarlo necesita al menos {MIN_UNIDADES} unidades; con un mazo activo ya podés desafiar.</p>
        </div>
        <div className="progreso">
          <span className="label">Mazos activos</span>
          <b className="mono">{activos}<span className="muted"> / {facciones.length}</span></b>
        </div>
      </div>

      <div className="facciones">
        {facciones.map(f => {
          const propios = mazos.filter(m => m.faccion === f);
          return (
            <section key={f} className={`faccion ${claseFaccion(f)}`} aria-labelledby={`fac-${f}`}>
              <header className="faccion-head">
                <span className="swatch" />
                <h2 id={`fac-${f}`}>{nombreFaccion(f)}</h2>
                <span className="mono muted small">{propios.length}/{MAX_MAZOS_POR_FACCION}</span>
              </header>
              <div className="decks">
                {propios.map(m => (
                  <MazoTile key={m.id} mazo={m} ocupado={ocupado === m.id}
                    onActivar={() => accion(m.id, () => mazosApi.activar(m.id), `«${m.nombre}» es tu mazo activo de ${nombreFaccion(m.faccion)}.`)}
                    onBorrar={() => setABorrar(m)} />
                ))}
                {propios.length < MAX_MAZOS_POR_FACCION && (
                  <Link className="slot" to={`/mazos/nuevo?faccion=${f}`}>
                    <Icono nombre="mas" tam={22} /><span>Nuevo mazo<span className="visually-hidden"> de {nombreFaccion(f)}</span></span>
                  </Link>
                )}
              </div>
            </section>
          );
        })}
      </div>

      <Confirmar abierto={!!aBorrar} peligro titulo="¿Borrar el mazo?" confirmar="Borrar mazo"
        mensaje={<>Vas a borrar «{aBorrar?.nombre}». Si ya se usó en partidas, se archiva: deja de verse y de contar para el límite.</>}
        onConfirmar={confirmarBorrado} onCancelar={() => setABorrar(null)} />
    </>
  );
}

function MazoTile({ mazo, ocupado, onActivar, onBorrar }: { mazo: Mazo; ocupado: boolean; onActivar: () => void; onBorrar: () => void }) {
  const u = mazo.totalUnidades, ok = u >= MIN_UNIDADES, activo = mazo.estado === "ACTIVO";
  const total = mazo.cartas.reduce((n, c) => n + c.cantidad, 0);
  return (
    <article className={`deck ${activo ? "activo" : ""}`} aria-busy={ocupado || undefined}>
      <div className="deck-head">
        <h3>{mazo.nombre}</h3>
        <span className={`pill ${activo ? "ok" : "off"}`}>{activo && <Icono nombre="check" tam={14} />}{activo ? "Activo" : "Inactivo"}</span>
      </div>
      <p className="muted small">{mazo.lider?.nombre ?? "Sin líder"} · {total} cartas</p>
      <div className="deck-meter">
        <div className="row between small"><span>Unidades</span><span className="mono">{u}/{MIN_UNIDADES}</span></div>
        <div className={`bar ${ok ? "ok" : ""}`} aria-hidden="true"><i style={{ inlineSize: `${Math.min(100, (u / MIN_UNIDADES) * 100)}%` }} /></div>
        {!ok && <span className="aviso-texto small">Faltan {MIN_UNIDADES - u} unidades para activarlo.</span>}
      </div>
      <div className="row deck-acciones">
        <Link className="btn small" to={`/mazos/${mazo.id}`}>Editar<span className="visually-hidden"> «{mazo.nombre}»</span></Link>
        {!activo && <button type="button" className="btn small" disabled={!ok || ocupado} onClick={onActivar}>Activar</button>}
        <button type="button" className="btn small danger ghost" disabled={ocupado} onClick={onBorrar}>Borrar<span className="visually-hidden"> «{mazo.nombre}»</span></button>
      </div>
    </article>
  );
}
