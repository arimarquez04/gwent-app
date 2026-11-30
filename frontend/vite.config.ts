import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

// En desarrollo, /api se reenvía al BFF: el navegador ve un único origen y no hace falta CORS.
// En producción, servir el build detrás del mismo dominio que el BFF o habilitar CORS en el BFF.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      "/api": { target: process.env.BFF_URL ?? "http://localhost:8080", changeOrigin: true },
    },
  },
});
