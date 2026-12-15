import { defineConfig } from "vite";
import vue from "@vitejs/plugin-vue";
export default defineConfig(({ mode }) => ({
  plugins: [vue()],
  server: {
    proxy: {
      "/api": {
        ws: true,
        target:
          mode === "e2e" ? "http://127.0.0.1:19374" : "http://127.0.0.1:19371",
      },
    },
  },
}));
