import { useState, type ChangeEvent, type FormEvent, type ReactNode } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { mensajeDe } from "../api/http";
import { useAuth } from "../auth/AuthContext";
import { Campo, CampoPassword, enfocarPrimerError, SIN_CORRECCION } from "../components/Campo";
import { Icono, Marca } from "../components/Icono";
import { useToast } from "../components/Toast";
import { useTitulo } from "../lib/hooks";

function AccesoLayout({ children }: { children: ReactNode }) {
  return (
    <div className="auth">
      <aside className="auth-side">
        <div className="brand claro"><Marca tam={32} />Mesa de Duelo</div>
        <div className="auth-pitch">
          <p className="tagline">Tres filas, dos vidas, una mano para toda la partida.</p>
          <ul className="facts">
            <li><b>3</b><span>rondas como máximo. Gana la ronda quien suma más fuerza cuando los dos pasan.</span></li>
            <li><b>2</b><span>vidas por jugador. Perdés la partida al quedarte sin ninguna.</span></li>
            <li><b>3</b><span>mazos por facción. Activá uno para desafiar a otros jugadores.</span></li>
          </ul>
        </div>
        <div className="auth-cartas" aria-hidden="true"><span /><span /><span /></div>
      </aside>
      <main className="auth-form" id="contenido" tabIndex={-1}>{children}</main>
    </div>
  );
}

export function LoginPage() {
  useTitulo("Iniciar sesión");
  const { login } = useAuth();
  const navigate = useNavigate();
  const desde = (useLocation().state as { desde?: string } | null)?.desde;
  const [identifier, setIdentifier] = useState("");
  const [password, setPassword] = useState("");
  const [errores, setErrores] = useState<Record<string, string>>({});
  const [enviando, setEnviando] = useState(false);

  async function enviar(e: FormEvent) {
    e.preventDefault();
    const err: Record<string, string> = {};
    if (!identifier.trim()) err.identifier = "Ingresá tu usuario, email o gameId#tag.";
    if (!password) err.password = "Ingresá tu contraseña.";
    setErrores(err);
    if (Object.keys(err).length) return enfocarPrimerError(err);
    setEnviando(true);
    try {
      await login(identifier.trim(), password);
      navigate(desde ?? "/partida", { replace: true }); // vuelve a donde quería ir antes del login
    } catch (ex) {
      setErrores({ form: mensajeDe(ex) });
    } finally {
      setEnviando(false);
    }
  }

  return (
    <AccesoLayout>
      <form className="auth-card" onSubmit={enviar} noValidate aria-labelledby="titulo-login">
        <div className="auth-head">
          <h1 id="titulo-login">Iniciar sesión</h1>
          <p className="muted">Entrá con tu usuario, tu email o tu gameId#tag.</p>
        </div>
        <Campo id="identifier" label="Usuario, email o gameId#tag" autoComplete="username" value={identifier} {...SIN_CORRECCION}
          enterKeyHint="next" onChange={e => setIdentifier(e.target.value)} error={errores.identifier} />
        <CampoPassword id="password" label="Contraseña" autoComplete="current-password" value={password}
          enterKeyHint="go" onChange={e => setPassword(e.target.value)} error={errores.password} />
        {errores.form && <p className="form-err" role="alert"><Icono nombre="alerta" tam={18} />{errores.form}</p>}
        <button className="btn primary grande" type="submit" disabled={enviando}>{enviando ? "Entrando…" : "Entrar"}</button>
        <p className="muted centrado">¿No tenés cuenta? <Link to="/registro">Crear una</Link></p>
      </form>
    </AccesoLayout>
  );
}

export function RegistroPage() {
  useTitulo("Crear cuenta");
  const { register } = useAuth();
  const navigate = useNavigate();
  const avisar = useToast();
  const [form, setForm] = useState({ username: "", email: "", gameId: "", tag: "", password: "" });
  const [errores, setErrores] = useState<Record<string, string>>({});
  const [enviando, setEnviando] = useState(false);
  const set = (k: keyof typeof form) => (e: ChangeEvent<HTMLInputElement>) => setForm({ ...form, [k]: e.target.value });

  async function enviar(e: FormEvent) {
    e.preventDefault();
    // Mismas reglas que RegisterRequest (gwent-contracts)
    const err: Record<string, string> = {};
    const u = form.username.trim();
    if (u.length < 3 || u.length > 20) err.username = "Tiene que tener entre 3 y 20 caracteres.";
    if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(form.email.trim())) err.email = "Ingresá un email válido.";
    if (!/^[a-zA-Z0-9_-]{3,15}$/.test(form.gameId.trim())) err.gameId = "3 a 15 caracteres: letras, números, _ o -.";
    if (!/^\d{4}$/.test(form.tag.trim())) err.tag = "Tienen que ser exactamente 4 dígitos.";
    if (form.password.length < 8) err.password = "Al menos 8 caracteres.";
    setErrores(err);
    if (Object.keys(err).length) return enfocarPrimerError(err);
    setEnviando(true);
    try {
      await register({ username: u, email: form.email.trim(), gameId: form.gameId.trim(), tag: form.tag.trim(), password: form.password });
      avisar("Cuenta creada. Ya tenés tu colección inicial.");
      navigate("/coleccion", { replace: true });
    } catch (ex) {
      setErrores({ form: mensajeDe(ex) });
    } finally {
      setEnviando(false);
    }
  }

  return (
    <AccesoLayout>
      <form className="auth-card" onSubmit={enviar} noValidate aria-labelledby="titulo-registro">
        <div className="auth-head">
          <h1 id="titulo-registro">Crear cuenta</h1>
          <p className="muted">Tu gameId#tag es como te encuentran los demás jugadores.</p>
        </div>
        <Campo id="username" label="Nombre de usuario" autoComplete="username" value={form.username} onChange={set("username")}
          {...SIN_CORRECCION} maxLength={20} error={errores.username} ayuda="Entre 3 y 20 caracteres." />
        <Campo id="email" label="Email" type="email" autoComplete="email" value={form.email} onChange={set("email")}
          {...SIN_CORRECCION} error={errores.email} />
        <div className="grid-2 compacto">
          <Campo id="gameId" label="gameId" value={form.gameId} onChange={set("gameId")} {...SIN_CORRECCION} maxLength={15}
            error={errores.gameId} ayuda="Letras, números, _ o -" />
          <Campo id="tag" label="Tag" inputMode="numeric" value={form.tag} onChange={set("tag")} maxLength={4} autoComplete="off"
            error={errores.tag} ayuda="4 dígitos" />
        </div>
        <CampoPassword id="password" label="Contraseña" autoComplete="new-password" value={form.password}
          onChange={set("password")} error={errores.password} ayuda="Al menos 8 caracteres." />
        {errores.form && <p className="form-err" role="alert"><Icono nombre="alerta" tam={18} />{errores.form}</p>}
        <button className="btn primary grande" type="submit" disabled={enviando}>{enviando ? "Creando…" : "Crear cuenta"}</button>
        <p className="muted centrado">¿Ya tenés cuenta? <Link to="/login">Iniciar sesión</Link></p>
      </form>
    </AccesoLayout>
  );
}
