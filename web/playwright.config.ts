import { defineConfig } from "@playwright/test";
export default defineConfig({
  testDir: "e2e",
  workers: 1,
  timeout: 60000,
  use: {
    baseURL: "http://127.0.0.1:19372",
    channel: "chrome",
    viewport: { width: 360, height: 800 },
  },
  webServer: [
    {
      command: "java -jar ../target/passup-1.0.jar",
      env: {
        MIMO_URL: "http://127.0.0.1:19373",
        MIMO_KEY: "local-test",
        SERVER_PORT: "19374",
        ADMIN_PASSWORD: "TestPass123",
        DB_URL: "jdbc:h2:mem:e2e;MODE=MySQL",
        SERVER_ADDRESS: "127.0.0.1",
      },
      url: "http://127.0.0.1:19374/api/health",
    },
    {
      command: "npm run dev -- --host 127.0.0.1 --mode e2e --port 19372 --strictPort",
      url: "http://127.0.0.1:19372",
    },
  ],
});
