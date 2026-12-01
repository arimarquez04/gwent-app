import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

// En desarrollo, /api se reenvía al BFF: el navegador ve un único origen y no hace falta CORS.
// En producción, servir el build detrás del mismo dominio que el BFF o habilitar CORS en el BFF.
// 127.0.0.1 y no "localhost": el BFF escucha solo en IPv4 local (start.ps1 lo arranca con --server.address=127.0.0.1)
// y "localhost" puede resolverse primero a ::1. Para abrir Vite a la red local: start.ps1 -Lan (docs/plan-acceso-lan.md).
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      "/api": { target: process.env.BFF_URL ?? "http://127.0.0.1:8080", changeOrigin: true },
    },
  },
});
