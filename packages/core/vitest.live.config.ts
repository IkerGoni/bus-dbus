import { defineConfig } from 'vitest/config';

// Config para los tests que necesitan red real contra la API de Dbus (ADR
// 010). Los lanzan `integration.yml` y el script diario del servidor; la
// verificación offline usa el `vitest.config.ts` por defecto.
export default defineConfig({
  test: {
    environment: 'node',
    include: ['tests/integration.test.ts'],
  },
});
