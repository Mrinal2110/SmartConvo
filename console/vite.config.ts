import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

// In development the console talks to a local admin API (uvicorn smartcloud.admin_app:app --port 8081)
// through this proxy, the same single-origin shape Firebase Hosting gives it in production.
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: { "/v1/admin": "http://127.0.0.1:8081" },
  },
  build: {
    sourcemap: false,
    target: "es2022",
    chunkSizeWarningLimit: 900,
  },
});
