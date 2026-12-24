import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: 'test',
  testMatch: '*.spec.js',
  // A run of the generator takes most of a core and up to 2 GB, so the tests take turns.
  workers: 1,
  timeout: 300_000,
  forbidOnly: Boolean(process.env.CI),
  reporter: 'list',
  use: {
    baseURL: 'http://localhost:4173',
    // An environment that brings its own Chromium names it here.
    launchOptions: { executablePath: process.env.CHROMIUM_PATH || undefined },
  },
  webServer: { command: 'node test/server.js', url: 'http://localhost:4173', reuseExistingServer: false },
});
