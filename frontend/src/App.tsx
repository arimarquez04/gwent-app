import { useState, type ReactNode } from "react";
import { Navigate, Route, Routes, useLocation } from "react-router-dom";
import { useAuth } from "./auth/AuthContext";
import { Layout } from "./components/Layout";
import { LoginPage, RegistroPage } from "./pages/AccesoPages";
import { ColeccionPage } from "./pages/ColeccionPage";
import { DesafiosPage } from "./pages/DesafiosPage";
import { MazoEditorPage } from "./pages/MazoEditorPage";
import { MazosPage } from "./pages/MazosPage";
import { PartidaPage } from "./pages/partida/PartidaPage";
import { PerfilPage } from "./pages/PerfilPage";

/** Sin sesión, manda al login y recuerda a dónde se quería ir. */
function Protegida({ children }: { children: ReactNode }) {
  const { claims } = useAuth();
  const location = useLocation();
  if (!claims) return <Navigate to="/login" replace state={{ desde: location.pathname }} />;
  return children;
}

/**
 * Con sesión, el login y el registro no tienen sentido. Solo redirige si ya había sesión al entrar:
 * si la sesión empieza en la página, la página decide a dónde ir (el registro va a la colección).
 */
function SoloSinSesion({ children }: { children: ReactNode }) {
  const { claims } = useAuth();
  const [yaHabiaSesion] = useState(() => !!claims);
  return yaHabiaSesion ? <Navigate to="/partida" replace /> : children;
}

export function App() {
  return (
    <Routes>
      <Route path="/login" element={<SoloSinSesion><LoginPage /></SoloSinSesion>} />
      <Route path="/registro" element={<SoloSinSesion><RegistroPage /></SoloSinSesion>} />
      <Route element={<Protegida><Layout /></Protegida>}>
        <Route path="/partida" element={<PartidaPage />} />
        <Route path="/partida/:id" element={<PartidaPage />} />
        <Route path="/desafios" element={<DesafiosPage />} />
        <Route path="/mazos" element={<MazosPage />} />
        <Route path="/mazos/nuevo" element={<MazoEditorPage />} />
        <Route path="/mazos/:id" element={<MazoEditorPage />} />
        <Route path="/coleccion" element={<ColeccionPage />} />
        <Route path="/perfil" element={<PerfilPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/partida" replace />} />
    </Routes>
  );
}
