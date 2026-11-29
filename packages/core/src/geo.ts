/**
 * Geometría compartida para búsquedas de cercanía.
 *
 * Movida de `apps/bot/src/nearby.ts` al archivar el bot de Telegram
 * (ADR 010): la paridad de `haversineMeters` con Android se prueba contra
 * este paquete (ver `tests/geo-parity.test.ts`).
 */

/** Distancia haversine en metros, sin dependencias. */
export function haversineMeters(
  lat1: number,
  lon1: number,
  lat2: number,
  lon2: number
): number {
  const rad = Math.PI / 180;
  const dLat = (lat2 - lat1) * rad;
  const dLon = (lon2 - lon1) * rad;
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(lat1 * rad) * Math.cos(lat2 * rad) * Math.sin(dLon / 2) ** 2;
  return 2 * 6_371_000 * Math.asin(Math.min(1, Math.sqrt(a)));
}
