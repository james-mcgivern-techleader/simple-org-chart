/// <reference types="vitest/config" />

import { reactRouter } from "@react-router/dev/vite";
import { defineConfig } from "vite";

const backendProxy = {
  target: "http://localhost:8080",
  changeOrigin: false,
};

export default defineConfig({
  plugins: process.env.VITEST ? [] : [reactRouter()],
  server: {
    proxy: {
      "/api": backendProxy,
      "/oauth2": backendProxy,
      "/login": backendProxy,
      "/logout": backendProxy,
      "/app-config.js": backendProxy,
    },
  },
  test: {
    environment: "jsdom",
    setupFiles: ["./app/test/setup.ts"],
  },
});
