import { useState, type ChangeEvent, type FormEvent, type ReactNode } from "react";
import { Link, useNavigate } from "react-router-dom";
import { mensajeDe } from "../api/http";
import { useAuth } from "../auth/AuthContext";
import { Campo } from "../components/Campo";
import { useToast } from "../components/Toast";

function AccesoLayout({ children }: { children: ReactNode }) {
  return (
    <div className="auth">
      <aside className="auth-side">
        <div className="brand"><span className="brand-mark claro" aria-hidden="true" />Mesa de Duelo</div>
        <p className="tagline">Tres filas, dos vidas, una mano para toda la partida.</p>
        <div className="facts">
          <p>Cada partida se juega al mejor de <b>3</b> rondas. Gana la ronda quien suma más fuerza en sus filas cuando los dos pasan.</p>
          <p>Armá hasta <b>3</b> mazos por facción y activá uno para desafiar a otros jugadores.</p>
        </div>
      </aside>
      <div className="auth-form">{children}</div>
    </div>
  );
}

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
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
    if (Object.keys(err).length) return;
    setEnviando(true);
    try {
      await login(identifier.trim(), password);
      navigate("/partida", { replace: true });
    } catch (ex) {
      setErrores({ form: mensajeDe(ex) });
    } finally {
      setEnviando(false);
    }
  }

  return (
    <AccesoLayout>
      <form onSubmit={enviar} noValidate>
        <h1>Iniciar sesión</h1>
        <Campo id="identifier" label="Usuario, email o gameId#tag" autoComplete="username" value={identifier}
          onChange={e => setIdentifier(e.target.value)} error={errores.identifier} />
        <Campo id="password" label="Contraseña" type="password" autoComplete="current-password" value={password}
          onChange={e => setPassword(e.target.value)} error={errores.password} />
        {errores.form && <p className="form-err" role="alert">{errores.form}</p>}
        <button className="btn primary" type="submit" disabled={enviando}>{enviando ? "Entrando…" : "Entrar"}</button>
        <p className="muted">¿No tenés cuenta? <Link to="/registro">Crear una</Link></p>
      </form>
    </AccesoLayout>
  );
}

export function RegistroPage() {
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
    if (Object.keys(err).length) return;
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
      <form onSubmit={enviar} noValidate>
        <h1>Crear cuenta</h1>
        <Campo id="username" label="Nombre de usuario" autoComplete="username" value={form.username} onChange={set("username")}
          error={errores.username} ayuda="Entre 3 y 20 caracteres." />
        <Campo id="email" label="Email" type="email" autoComplete="email" value={form.email} onChange={set("email")} error={errores.email} />
        <div className="grid-2 compacto">
          <Campo id="gameId" label="gameId" value={form.gameId} onChange={set("gameId")} error={errores.gameId} ayuda="Letras, números, _ o -" />
          <Campo id="tag" label="Tag" inputMode="numeric" value={form.tag} onChange={set("tag")} error={errores.tag} ayuda="4 dígitos" />
        </div>
        <Campo id="password" label="Contraseña" type="password" autoComplete="new-password" value={form.password}
          onChange={set("password")} error={errores.password} ayuda="Al menos 8 caracteres." />
        {errores.form && <p className="form-err" role="alert">{errores.form}</p>}
        <button className="btn primary" type="submit" disabled={enviando}>{enviando ? "Creando…" : "Crear cuenta"}</button>
        <p className="muted">¿Ya tenés cuenta? <Link to="/login">Iniciar sesión</Link></p>
      </form>
    </AccesoLayout>
  );
}
