import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      "/api": process.env.API_PROXY_TARGET ?? "http://localhost:8081",
    },
  },
  test: {
    environment: "jsdom",
    env: { TZ: "Asia/Ho_Chi_Minh" },
    setupFiles: "./src/test/setup.ts",
    restoreMocks: true,
    unstubGlobals: true,
  },
});
