import { describe, expect, it } from 'vitest';
import { createDbusClient } from '../src/client.js';

// Test de integración contra la API real de Dbus (antes: apps/bot/tests/
// integration.test.ts, portado al archivar el bot — ADR 010). Sin Telegram
// ni base de datos: solo el contrato del cliente `@dbus/core`.
//
// Requiere red: NO entra en `pnpm run verify:offline`. Se ejecuta con
// `pnpm --filter @dbus/core exec vitest run tests/integration.test.ts`
// (local con red directa o proxy ES; el workflow `integration.yml` a mano).
//
// Parada pública real con servicio: 2 = Urbieta 12, San Sebastián.
// (1 = Boulevard 9 está suprimida por Dbus desde 2026-11-22.)
const STOP = '2';

const DBUS_BASE_URL = 'http://app.dbus.eus/SSIIMovilWSv2/ws/cons';

/**
 * Dbus caído NO es un skip: `getStopTimes` devuelve null y el test falla.
 * `SIN_SERVICIO` con HTTP 200 es un estado operativo real: en ese caso se
 * exige CERO llegadas (nunca inventadas), no silencio.
 */
async function liveTimes() {
  const client = createDbusClient({
    baseUrl: process.env.DBUS_BASE_URL ?? DBUS_BASE_URL,
    language: 'es',
    // Sin caché entre tests: cada llamada pide datos frescos.
    ttlMs: 1,
  });
  const times = await client.getStopTimes(STOP, true);
  expect(
    times,
    'Dbus sin respuesta: no silenciar el fallo de red'
  ).not.toBeNull();
  return times!;
}

describe('Dbus live data (contrato de @dbus/core)', () => {
  it('devuelve datos reales de una parada conocida', async () => {
    const times = await liveTimes();
    expect(times.estado).toBeTruthy();

    if (times.estado === 'DATOS') {
      expect(times.parada?.cod).toBe(STOP);
      expect(times.parada?.desc).toContain('Urbieta');
      expect(times.tiempos.length).toBeGreaterThan(0);
      const first = times.tiempos[0];
      expect(first.itinerario.linea.cod).toBeTruthy();
      expect(first.itinerario.destino).toBeTruthy();
      expect(first.minutos).toBeGreaterThanOrEqual(0);
      // tipo=1 GPS; cualquier otro valor es horario (Dbus da 2 y, desde el
      // 2026-11-22, 0). AGENTS.md: ningún test asume un conjunto cerrado.
      expect(Number.isInteger(first.tipo)).toBe(true);
    }
  });

  it('carga la semilla real de Dbus', async () => {
    const client = createDbusClient({
      baseUrl: process.env.DBUS_BASE_URL ?? DBUS_BASE_URL,
      language: 'es',
    });
    const stops = await client.fetchPopularStops();
    expect(stops.length).toBeGreaterThan(5);
    expect(stops.every((s) => /^\d+$/.test(s.cod))).toBe(true);
    expect(stops.every((s) => s.desc.length > 0)).toBe(true);
  });
});

describe('Llegadas normalizadas (live)', () => {
  it('devuelve llegadas normalizadas y ordenadas por proximidad', async () => {
    const client = createDbusClient({
      baseUrl: process.env.DBUS_BASE_URL ?? DBUS_BASE_URL,
      language: 'es',
      ttlMs: 1,
    });
    const times = await client.getStopTimes(STOP, true);
    expect(
      times,
      'Dbus sin respuesta: no silenciar el fallo de red'
    ).not.toBeNull();
    const arrivals = await client.getArrivals(STOP, { forceRefresh: true });
    if (times!.estado === 'DATOS') {
      expect(arrivals.length).toBeGreaterThan(0);
    } else {
      expect(arrivals).toEqual([]);
    }
    for (const arrival of arrivals) {
      expect(arrival.lineId).toBeTruthy();
      expect(arrival.minutes).toBeGreaterThanOrEqual(0);
      expect(arrival.arrivalTime).toBeGreaterThanOrEqual(Date.now() - 60_000);
      expect(typeof arrival.realtime).toBe('boolean');
      expect(arrival.stopId).toBe(STOP);
    }
    for (let i = 1; i < arrivals.length; i++) {
      expect(arrivals[i].arrivalTime).toBeGreaterThanOrEqual(
        arrivals[i - 1].arrivalTime
      );
    }
  });

  it('filtra llegadas por línea (acepta prefijo L)', async () => {
    const client = createDbusClient({
      baseUrl: process.env.DBUS_BASE_URL ?? DBUS_BASE_URL,
      language: 'es',
      ttlMs: 1,
    });
    const arrivals = await client.getArrivals(STOP, { forceRefresh: true });
    if (!arrivals.length) return; // SIN_SERVICIO: no hay línea que filtrar.
    const lineId = arrivals[0].lineId;
    const filtered = await client.getArrivals(STOP, {
      forceRefresh: true,
      lineId: `L${lineId}`,
    });
    expect(filtered.length).toBeGreaterThan(0);
    expect(filtered.every((a) => a.lineId === lineId)).toBe(true);
  });

  it('lista las líneas reales que sirven la parada', async () => {
    const client = createDbusClient({
      baseUrl: process.env.DBUS_BASE_URL ?? DBUS_BASE_URL,
      language: 'es',
      ttlMs: 1,
    });
    const times = await client.getStopTimes(STOP, true);
    expect(
      times,
      'Dbus sin respuesta: no silenciar el fallo de red'
    ).not.toBeNull();
    const lines = await client.getStopLines(STOP);
    if (times!.estado === 'DATOS') {
      expect(lines.length).toBeGreaterThan(0);
      expect(lines[0].lineId).toBeTruthy();
      expect(lines[0].destination).toBeTruthy();
    } else {
      expect(lines).toEqual([]);
    }
  });
});
