import { useEffect, useState, type FormEvent } from "react";
import { perfilApi, rankingApi, authApi } from "../api/endpoints";
import { ApiError, mensajeDe } from "../api/http";
import type { PlayerProfile, RankingEntry } from "../api/types";
import { useAuth } from "../auth/AuthContext";
import { Campo, Cargando, ErrorCarga } from "../components/Campo";
import { useToast } from "../components/Toast";
import { useCarga } from "../lib/hooks";

export function PerfilPage() {
  const { claims } = useAuth();
  const { data: perfil, setData: setPerfil, error, cargando, recargar } = useCarga(() => perfilApi.yo());
  const [ranking, setRanking] = useState<RankingEntry | null>(null);

  useEffect(() => { rankingApi.yo().then(setRanking).catch(() => setRanking(null)); }, []);

  if (cargando && !perfil) return <Cargando />;
  if (error || !perfil) return <ErrorCarga mensaje={error ?? "Sin datos"} reintentar={recargar} />;

  const jugadas = perfil.victorias + perfil.derrotas + perfil.empates;
  const tasa = jugadas ? Math.round((perfil.victorias / jugadas) * 100) : 0;

  return (
    <>
      <div className="head"><div><h1>Tu perfil</h1><p>Así te ven los demás jugadores en los desafíos y en el ranking.</p></div></div>
      <section className="panel">
        <div className="ident">
          <span className="avatar grande">{perfil.apodo.charAt(0).toUpperCase()}</span>
          <div>
            <h2>{perfil.apodo}</h2>
            <p className="muted"><span className="mono">{claims?.gameId}#{claims?.tag}</span> · nivel {perfil.nivel}
              {ranking && <> · puesto <b className="mono">{ranking.posicion}</b> del ranking</>}</p>
          </div>
        </div>
        <div className="stats">
          <div className="stat"><span className="label">Victorias</span><b>{perfil.victorias}</b></div>
          <div className="stat"><span className="label">Derrotas</span><b>{perfil.derrotas}</b></div>
          <div className="stat"><span className="label">Empates</span><b>{perfil.empates}</b></div>
          <div className="stat"><span className="label">Tasa de victoria</span><b>{tasa}%</b></div>
        </div>
      </section>
      <div className="grid-2">
        <DatosPublicos perfil={perfil} alGuardar={setPerfil} />
        <CambioPassword />
      </div>
    </>
  );
}

function DatosPublicos({ perfil, alGuardar }: { perfil: PlayerProfile; alGuardar: (p: PlayerProfile) => void }) {
  const avisar = useToast();
  const [apodo, setApodo] = useState(perfil.apodo);
  const [avatar, setAvatar] = useState(perfil.avatarUrl ?? "");
  const [error, setError] = useState<string>();
  const [enviando, setEnviando] = useState(false);

  async function enviar(e: FormEvent) {
    e.preventDefault();
    if (!apodo.trim()) { setError("El apodo no puede quedar vacío."); return; }
    setEnviando(true);
    try {
      alGuardar(await perfilApi.actualizar({ apodo: apodo.trim(), avatarUrl: avatar.trim() }));
      setError(undefined);
      avisar("Perfil actualizado.");
    } catch (ex) {
      setError(ex instanceof ApiError && ex.status === 409 ? "Ese apodo ya lo usa otro jugador." : mensajeDe(ex));
    } finally {
      setEnviando(false);
    }
  }

  return (
    <form className="panel" onSubmit={enviar} noValidate>
      <h2>Datos públicos</h2>
      <Campo id="apodo" label="Apodo" value={apodo} onChange={e => setApodo(e.target.value)} error={error}
        ayuda="Único entre todos los jugadores." />
      <Campo id="avatar" label="URL del avatar" value={avatar} onChange={e => setAvatar(e.target.value)} ayuda="Opcional." />
      <div className="row"><button className="btn primary" type="submit" disabled={enviando}>Guardar cambios</button></div>
    </form>
  );
}

function CambioPassword() {
  const avisar = useToast();
  const [f, setF] = useState({ actual: "", nueva: "", repetida: "" });
  const [errores, setErrores] = useState<Record<string, string>>({});
  const [enviando, setEnviando] = useState(false);

  async function enviar(e: FormEvent) {
    e.preventDefault();
    const err: Record<string, string> = {};
    if (!f.actual) err.actual = "Ingresá tu contraseña actual.";
    if (f.nueva.length < 8) err.nueva = "Al menos 8 caracteres.";
    else if (f.nueva !== f.repetida) err.repetida = "No coincide con la nueva contraseña.";
    setErrores(err);
    if (Object.keys(err).length) return;
    setEnviando(true);
    try {
      await authApi.cambiarPassword(f.actual, f.nueva);
      setF({ actual: "", nueva: "", repetida: "" });
      avisar("Contraseña cambiada.");
    } catch (ex) {
      setErrores(ex instanceof ApiError && ex.status === 401 ? { actual: "La contraseña actual no es correcta." } : { form: mensajeDe(ex) });
    } finally {
      setEnviando(false);
    }
  }

  return (
    <form className="panel" onSubmit={enviar} noValidate>
      <h2>Contraseña</h2>
      <Campo id="pw-actual" label="Contraseña actual" type="password" autoComplete="current-password" value={f.actual}
        onChange={e => setF({ ...f, actual: e.target.value })} error={errores.actual} />
      <Campo id="pw-nueva" label="Nueva contraseña" type="password" autoComplete="new-password" value={f.nueva}
        onChange={e => setF({ ...f, nueva: e.target.value })} error={errores.nueva} ayuda="Al menos 8 caracteres." />
      <Campo id="pw-repetida" label="Repetí la nueva contraseña" type="password" autoComplete="new-password" value={f.repetida}
        onChange={e => setF({ ...f, repetida: e.target.value })} error={errores.repetida} />
      {errores.form && <p className="form-err" role="alert">{errores.form}</p>}
      <div className="row"><button className="btn primary" type="submit" disabled={enviando}>Cambiar contraseña</button></div>
    </form>
  );
}
