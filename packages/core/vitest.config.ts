import { defineConfig } from 'vitest/config';

export default defineConfig({
  test: {
    environment: 'node',
    // El test de integración contra Dbus real requiere red (ADR 010): corre
    // a mano o desde `integration.yml` con `vitest.live.config.ts`, nunca en
    // la verificación offline ni en CI automático.
    exclude: [
      '**/node_modules/**',
      '**/dist/**',
      '**/cypress/**',
      '**/.{idea,git,cache,output,temp}/**',
      'tests/integration.test.ts',
    ],
  },
});
