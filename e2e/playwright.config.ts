import { defineConfig } from "@playwright/test";

export default defineConfig({
  testDir: "tests",
  timeout: 90_000,
  expect: { timeout: 20_000 },
  workers: 1, // one test stops the worker the others need
  forbidOnly: !!process.env.CI,
  use: {
    baseURL: process.env.APP_URL ?? "http://localhost:8080",
    screenshot: "only-on-failure",
    launchOptions: { executablePath: process.env.CHROMIUM_PATH },
  },
});
