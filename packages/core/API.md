# API pública congelada — `@dbus/core`

> **Estado:** Congelada. Superficie exacta exportada por [`packages/core/src/index.ts`](src/index.ts).

## Reglas de evolución e invariantes

1. **Solo cambios aditivos:** cualquier función, opción o campo nuevo debe añadirse sin romper ni modificar las firmas existentes, junto con su documentación en este `API.md` y tests offline sobre fixtures reales. Un cambio incompatible requiere acuerdo explícito entre lanes, marca `feat(core)!:` y actualización en `ESTADO.md`.
2. **Isomorfismo estricto (`packages/*/src/**`):** prohibido importar `node:*`, `telegraf`, `postgres`, `better-sqlite3`, `react`, `react-dom`, `idb`, `@dbus/bot` o `@dbus/mobile` (reforzado por Biome `noNodejsModules` y `noRestrictedImports` en [`biome.json`](../../biome.json)).
3. **Inyección de transporte y reloj:** la red (`fetch`) y el tiempo (`now`) se inyectan mediante `DbusClientOptions` u opciones de función para garantizar ejecución **100 % offline** en tests.
4. **Regla UX de descubrimiento (regla 8 de [`AGENTS.md`](../../AGENTS.md)):** el cliente expone `fetchPopularStops()` únicamente como método heredado/diagnóstico (usado en `/actualizar` del bot). **Prohibido** usarlo en pantallas o flujos de descubrimiento de usuario; usar `/buscar`, `/linea`, `/lineas`, `/ubicacion` y las funciones puras de `catalog.ts`.

---

## 1. Cliente Dbus (`client.ts`)

### `createDbusClient(options: DbusClientOptions): DbusClient`

Crea un cliente con caché en memoria con límite LRU-por-inserción, deduplicación de peticiones en vuelo y reintento único en fallo HTTP/red.

```ts
export interface DbusClientOptions {
  baseUrl: string;
  language?: Language; // default: 'es'
  fetch?: typeof fetch; // default: globalThis.fetch
  ttlMs?: number; // default: 15_000
  now?: () => number; // default: Date.now
  timeoutMs?: number; // default: 10_000
  retryDelayMs?: number; // default: 300
  maxCachedStops?: number; // default: 200
  logger?: Logger; // default: console
  maxIdleMs?: number; // filtra getCachedStopCodes() por uso reciente
}

export interface GetArrivalsOptions {
  lineId?: string;
  forceRefresh?: boolean;
}

export interface DbusClient {
  getStopTimes(
    stopCode: string,
    forceRefresh?: boolean
  ): Promise<DbusStopTimes | null>;
  getArrivals(
    stopCode: string,
    options?: GetArrivalsOptions
  ): Promise<Arrival[]>;
  getStopLines(stopCode: string): Promise<Line[]>;
  refreshStop(stopCode: string): Promise<DbusStopTimes | null>;
  /** @deprecated Legacy/diagnóstico únicamente (prohibido para descubrimiento UX). */
  fetchPopularStops(): Promise<DbusParada[]>;
  getStopName(code: string): string;
  getCachedStopCodes(): string[];
  invalidateStop(code: string): void;
  clearCache(): void;
  getCacheStats(): { stops: number; popularStops: number };
  getDataSource(): string;
  getLastSync(): number | null;
}
```

Notas de contrato:
- `getStopTimes` y `refreshStop` rechazan sin red (`null`) cualquier código no numérico (`/^\d+$/`).
- `refreshStop` fuerza la recarga ignorando TTL sin actualizar `lastUse` (`maxIdleMs`), evitando mantener paradas inactivas en el refresco en segundo plano.
- `getLastSync()` devuelve el `epoch ms` de la última respuesta válida parseada, o `null` si no hubo ninguna.

### `evictOldestEntries<T>(cache: Map<string, CacheEntry<T>>, maxEntries: number): number`

Evicta las entradas más antiguas por orden de inserción mientras `cache.size > maxEntries` y devuelve cuántas se eliminaron.

---

## 2. Parseo tolerante a nulos (`parse.ts`)

Normalizan respuestas JSON de `tiemposParada` tolerando campos `null`, ausentes o tipos heterogéneos sin lanzar excepciones:

- `parseStopTimes(value: unknown): DbusStopTimes | null`
- `normalizeLinea(value: unknown): DbusLinea`
- `normalizeItinerario(value: unknown): DbusItinerario`
- `normalizeParada(value: unknown): DbusParada | null`
- `normalizeTiempo(value: unknown): DbusTiempo | null`

---

## 3. Identidad de línea (`lines.ts`)

- `normalizeLine(lineId: string): string` — limpia espacios, pasa a mayúsculas, elimina prefijo `L` inicial y ceros a la izquierda tras prefijo alfabético opcional (`"L28"`, `"028"` → `"28"`; `"b09"` → `"B9"`).
- `matchesLine(arrival: { lineId: string; internalLineId: string }, lineId: string): boolean` — compara contra código público (`lineId`) o alias interno (`internalLineId`) normalizados.

---

## 4. Llegadas y matching (`arrival.ts`)

- `UNKNOWN_DESTINATION = 'Servicio programado'` — marcador heredado cuando no hay destino concreto al crear un aviso (en ese caso no se filtra por destino).
- `toArrival(tiempo: DbusTiempo, stopId: string, stopName: string, now?: number): Arrival` — calcula `minutes = Math.max(0, Math.round(tiempo.minutos))`, `arrivalTime = now + minutes * 60_000`, `realtime = tiempo.tipo === 1` (cualquier otro `tipo` se trata como horario programado).
- `mapTiemposParada(times: DbusStopTimes | null, options: { stopCode: string; stopName?: string; lineId?: string; now?: number }): Arrival[]` — normaliza, filtra opcionalmente por `lineId` y ordena por `arrivalTime` ascendente.
- `linesFromStopTimes(times: DbusStopTimes | null): Line[]` — extrae líneas únicas presentes en un `DbusStopTimes`, ordenadas numéricamente con locale `'es'`.
- `findMatchingArrival<T extends Arrival>(arrivals: T[], options: AlertMatchOptions): T | null` — selecciona la llegada más próxima dentro de `0 <= minutes <= minutesAhead` que coincida en línea y destino exacto normalizado, dando prioridad estricta a `realtime === true` (`tipo === 1`).
- `escapeMd(text: string): string` — escapa caracteres especiales (`\`, `_`, `*`, `` ` ``, `[`, `]`) para Markdown clásico de Telegram.

---

## 5. Catálogo de descubrimiento (`catalog.ts`)

Operan de forma pura sobre un `Catalog` (`@dbus/contracts`):

- `searchKey(value: string): string`
- `searchStops(catalog: Catalog, query: string, limit?: number): CatalogStop[]` (default `limit = 8`)
- `searchLines(catalog: Catalog, query: string, limit?: number): CatalogLine[]` (default `limit = 8`)
- `getStopByCode(catalog: Catalog, cod: string): CatalogStop | null`
- `getLineByCode(catalog: Catalog, lineId: string): CatalogLine | null` — prioriza código público (`cod`) sobre id interno (`id`).
- `getLinesForStop(catalog: Catalog, cod: string): { lineId: string; internalLineId: string; destination: string }[]`
- `toPublicLineId(catalog: Catalog, lineId: string, stopId?: string): string` — resuelve el alias interno al código público respetando primero las líneas reales que pasan por `stopId`.
- `getAllStopsForLine(catalog: Catalog, lineId: string): CatalogStop[]`
- `getItinerariesForLine(catalog: Catalog, lineId: string): CatalogItinerary[]`
- `getItineraryById(catalog: Catalog, id: string): CatalogItinerary | null`
- `getStopsForItinerary(catalog: Catalog, itineraryId: string): CatalogStop[]`
- `getCatalogMeta(catalog: Catalog): { generatedAt: string; source: string; lines: number; stops: number }`

---

## 6. Tipos exportados (`types.ts` y `client.ts`)

- `Language` (`'eu' | 'es' | 'en' | 'fr'`)
- `DbusLinea`, `DbusItinerario`, `DbusTiempo`, `DbusParada`, `DbusStopTimes`
- `CacheEntry<T>`, `Arrival`, `Line`, `AlertMatchOptions`, `Logger`
- `DbusClientOptions`, `GetArrivalsOptions`, `DbusClient`

---

## 7. Geometría (`geo.ts`)

Añadido en el archivo del bot (ADR 010): movido de `apps/bot/src/nearby.ts`.

- `haversineMeters(lat1: number, lon1: number, lat2: number, lon2: number): number` — distancia haversine en metros, sin dependencias ni redondeo (Android redondea al metro en su lado).

---

## Verificación offline

```bash
pnpm --filter @dbus/core test
```

Ejecuta `tests/core.test.ts`, `tests/idle.test.ts`, `tests/parity.test.ts`, `tests/tipo0.test.ts` y `tests/geo-parity.test.ts` (47 tests) contra fixtures locales y `fetch` inyectado, sin acceso a red. Además existe `tests/integration.test.ts`, que SÍ requiere red contra la API real de Dbus (ver ADR 010 y workflow `integration.yml`); se lanza con `pnpm --filter @dbus/core exec vitest run --config vitest.live.config.ts` y no forma parte de la verificación offline ni de CI automático.
