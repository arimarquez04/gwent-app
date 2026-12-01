import { useEffect, useState, type FormEvent } from "react";
import { authApi, perfilApi, rankingApi } from "../api/endpoints";
import { ApiError, mensajeDe } from "../api/http";
import type { PlayerProfile, RankingEntry } from "../api/types";
import { useAuth } from "../auth/AuthContext";
import { Avatar } from "../components/Avatar";
import { Campo, CampoPassword, enfocarPrimerError } from "../components/Campo";
import { Cargando, ErrorCarga } from "../components/Estados";
import { useToast } from "../components/Toast";
import { useCarga, useTitulo } from "../lib/hooks";
import { guardarTema, leerTema, type Tema } from "../lib/tema";

export function PerfilPage() {
  useTitulo("Perfil");
  const { claims } = useAuth();
  const { data: perfil, setData: setPerfil, error, cargando, recargar } = useCarga(() => perfilApi.yo());
  const [ranking, setRanking] = useState<RankingEntry | null>(null);

  useEffect(() => { rankingApi.yo().then(setRanking).catch(() => setRanking(null)); }, []);

  if (cargando && !perfil) return <Cargando texto="Cargando tu perfil…" />;
  if (error || !perfil) return <ErrorCarga mensaje={error ?? "Sin datos"} reintentar={recargar} />;

  const jugadas = perfil.victorias + perfil.derrotas + perfil.empates;
  const tasa = jugadas ? Math.round((perfil.victorias / jugadas) * 100) : 0;

  return (
    <>
      <div className="head"><div><h1>Tu perfil</h1><p>Así te ven los demás jugadores en los desafíos y en el ranking.</p></div></div>
      <section className="panel perfil-hero" aria-label="Resumen">
        <div className="ident">
          <Avatar nombre={perfil.apodo} url={perfil.avatarUrl} tam="lg" />
          <div>
            <h2>{perfil.apodo}</h2>
            <p className="muted"><span className="mono">{claims?.gameId}#{claims?.tag}</span> · nivel {perfil.nivel}</p>
          </div>
          {ranking && (
            <div className="puesto">
              <span className="label">Ranking</span>
              <b className="mono">#{ranking.posicion}</b>
            </div>
          )}
        </div>
        <dl className="stats">
          <div className="stat"><dt className="label">Victorias</dt><dd className="mono">{perfil.victorias}</dd></div>
          <div className="stat"><dt className="label">Derrotas</dt><dd className="mono">{perfil.derrotas}</dd></div>
          <div className="stat"><dt className="label">Empates</dt><dd className="mono">{perfil.empates}</dd></div>
          <div className="stat">
            <dt className="label">Tasa de victoria</dt><dd className="mono">{tasa}%</dd>
            <div className="bar ok" aria-hidden="true"><i style={{ inlineSize: `${tasa}%` }} /></div>
          </div>
        </dl>
      </section>
      <div className="grid-2">
        <DatosPublicos perfil={perfil} alGuardar={setPerfil} />
        <CambioPassword />
      </div>
      <Apariencia />
    </>
  );
}

function DatosPublicos({ perfil, alGuardar }: { perfil: PlayerProfile; alGuardar: (p: PlayerProfile) => void }) {
  const avisar = useToast();
  const [apodo, setApodo] = useState(perfil.apodo);
  const [avatar, setAvatar] = useState(perfil.avatarUrl ?? "");
  const [errores, setErrores] = useState<Record<string, string>>({});
  const [enviando, setEnviando] = useState(false);

  async function enviar(e: FormEvent) {
    e.preventDefault();
    const err: Record<string, string> = {};
    if (!apodo.trim()) err.apodo = "El apodo no puede quedar vacío.";
    if (avatar.trim() && !/^https?:\/\/\S+$/i.test(avatar.trim())) err.avatar = "Tiene que ser una dirección que empiece con http:// o https://.";
    setErrores(err);
    if (Object.keys(err).length) return enfocarPrimerError(err);
    setEnviando(true);
    try {
      alGuardar(await perfilApi.actualizar({ apodo: apodo.trim(), avatarUrl: avatar.trim() }));
      avisar("Perfil actualizado.");
    } catch (ex) {
      setErrores(ex instanceof ApiError && ex.status === 409 ? { apodo: "Ese apodo ya lo usa otro jugador." } : { form: mensajeDe(ex) });
    } finally {
      setEnviando(false);
    }
  }

  return (
    <form className="panel" onSubmit={enviar} noValidate aria-labelledby="titulo-datos">
      <h2 id="titulo-datos">Datos públicos</h2>
      <Campo id="apodo" label="Apodo" value={apodo} onChange={e => setApodo(e.target.value)} error={errores.apodo}
        ayuda="Único entre todos los jugadores." autoComplete="nickname" />
      <Campo id="avatar" label="URL del avatar" type="url" inputMode="url" value={avatar} onChange={e => setAvatar(e.target.value)}
        error={errores.avatar} ayuda="Opcional. Una imagen pública (https://…)." autoCapitalize="none" spellCheck={false} />
      {errores.form && <p className="form-err" role="alert">{errores.form}</p>}
      <div className="row"><button className="btn primary" type="submit" disabled={enviando}>{enviando ? "Guardando…" : "Guardar cambios"}</button></div>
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
    if (!f.actual) err["pw-actual"] = "Ingresá tu contraseña actual.";
    if (f.nueva.length < 8) err["pw-nueva"] = "Al menos 8 caracteres.";
    else if (f.nueva !== f.repetida) err["pw-repetida"] = "No coincide con la nueva contraseña.";
    setErrores(err);
    if (Object.keys(err).length) return enfocarPrimerError(err);
    setEnviando(true);
    try {
      await authApi.cambiarPassword(f.actual, f.nueva);
      setF({ actual: "", nueva: "", repetida: "" });
      avisar("Contraseña cambiada.");
    } catch (ex) {
      const err401 = ex instanceof ApiError && ex.status === 401;
      setErrores(err401 ? { "pw-actual": "La contraseña actual no es correcta." } : { form: mensajeDe(ex) });
      if (err401) document.getElementById("pw-actual")?.focus();
    } finally {
      setEnviando(false);
    }
  }

  return (
    <form className="panel" onSubmit={enviar} noValidate aria-labelledby="titulo-password">
      <h2 id="titulo-password">Contraseña</h2>
      <CampoPassword id="pw-actual" label="Contraseña actual" autoComplete="current-password" value={f.actual}
        onChange={e => setF({ ...f, actual: e.target.value })} error={errores["pw-actual"]} />
      <CampoPassword id="pw-nueva" label="Nueva contraseña" autoComplete="new-password" value={f.nueva}
        onChange={e => setF({ ...f, nueva: e.target.value })} error={errores["pw-nueva"]} ayuda="Al menos 8 caracteres." />
      <CampoPassword id="pw-repetida" label="Repetí la nueva contraseña" autoComplete="new-password" value={f.repetida}
        onChange={e => setF({ ...f, repetida: e.target.value })} error={errores["pw-repetida"]} />
      {errores.form && <p className="form-err" role="alert">{errores.form}</p>}
      <div className="row"><button className="btn primary" type="submit" disabled={enviando}>{enviando ? "Cambiando…" : "Cambiar contraseña"}</button></div>
    </form>
  );
}

/** Tema de la app: sistema, claro u oscuro. Solo afecta a este navegador. */
function Apariencia() {
  const [tema, setTema] = useState<Tema>(leerTema);
  const [sistemaOscuro, setSistemaOscuro] = useState(() => matchMedia("(prefers-color-scheme: dark)").matches);

  useEffect(() => {
    const mq = matchMedia("(prefers-color-scheme: dark)");
    const cambio = (e: MediaQueryListEvent) => setSistemaOscuro(e.matches);
    mq.addEventListener("change", cambio);
    return () => mq.removeEventListener("change", cambio);
  }, []);

  function elegir(t: Tema) {
    setTema(t);
    guardarTema(t);
  }

  const opciones: [Tema, string][] = [["system", `Sistema (ahora ${sistemaOscuro ? "oscuro" : "claro"})`], ["light", "Claro"], ["dark", "Oscuro"]];
  return (
    <section className="panel" aria-labelledby="titulo-apariencia">
      <h2 id="titulo-apariencia">Apariencia</h2>
      <fieldset className="segmentado">
        <legend className="visually-hidden">Tema de color</legend>
        {opciones.map(([valor, texto]) => (
          <label key={valor}>
            <input type="radio" name="tema" value={valor} checked={tema === valor} onChange={() => elegir(valor)} />
            <span>{texto}</span>
          </label>
        ))}
      </fieldset>
      <p className="muted small">Se guarda en este navegador.</p>
    </section>
  );
}
