#!/usr/bin/env node
/**
 * Genera `packages/contracts/data/dbus-catalog.json` desde la API JSON real de Dbus.
 *
 * El catálogo es solo un ÍNDICE DE DESCUBRIMIENTO (buscar paradas por nombre,
 * líneas por código, destinos). Las llegadas SIEMPRE se consultan en vivo.
 *
 * Rango de líneas: la API NO expone un endpoint de listado de líneas. Se
 * comprobó (2026-11-22) que `/lineas`, `/listaLineas`, `/getLineas`,
 * `/paradasLinea`, `/itinerarios`, `/empresas` y variantes devuelven 404; y que
 * `/lineasParada` existe pero responden 400 de Tomcat para toda combinación de
 * parámetros probada (GET/POST, codParada/idParada/id...). Tampoco hay WSDL.
 * Por tanto el rango se DESCUBRE sondeando `/itinerariosLinea?idLinea=N`:
 * se recorren TODOS los ids de 1 a HARD_CAP (1000) en bloques, sin parar en
 * huecos de 30 vacíos (un bloque temporal sin datos recortaba el catálogo).
 * Los ids 121..300 están vacíos hoy, pero el día que Dbus añada líneas el
 * escaneo las encontrará sin tocar el código. HARD_CAP es configurable con
 * DBUS_MAX_LINE_ID; el rango real se guarda en `coverage`.
 *
 * Uso: node tools/catalog/build-catalog.mjs
 *      node tools/catalog/build-catalog.mjs --refresh-line-colors
 *      DBUS_BASE_URL=... node tools/catalog/build-catalog.mjs
 */
import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const BASE =
  process.env.DBUS_BASE_URL || 'http://app.dbus.eus/SSIIMovilWSv2/ws/cons';
const CONCURRENCY = 6;
const FIRST_LINE_ID = 1;
const BLOCK = 10;
// Techo del sondeo: se recorre entero para no recortar ante huecos temporales.
const HARD_CAP = Number.parseInt(process.env.DBUS_MAX_LINE_ID ?? '1000', 10);
if (!Number.isInteger(HARD_CAP) || HARD_CAP < 120 || HARD_CAP > 5000) {
  throw new Error('[catalog] DBUS_MAX_LINE_ID debe estar entre 120 y 5000');
}

const dir = path.dirname(fileURLToPath(import.meta.url));
const outFile = path.resolve(
  dir,
  '../../packages/contracts/data/dbus-catalog.json'
);
const LINE_COLOR_SOURCE =
  'https://dbus.eus/dbus-en-mugitzea/lineas-y-horarios/';

async function getBrandingPage(url) {
  let error;
  for (let attempt = 1; attempt <= 3; attempt++) {
    try {
      const response = await fetch(url, {
        signal: AbortSignal.timeout(15_000),
      });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      return await response.text();
    } catch (cause) {
      error = cause;
    }
  }
  throw new Error(`[catalog] ${url}: ${String(error)}`);
}

async function getJson(pathname) {
  const url = `${BASE}${pathname}`;
  let lastError;
  for (let attempt = 1; attempt <= 3; attempt++) {
    try {
      const response = await fetch(url, {
        headers: { Accept: 'application/json' },
        signal: AbortSignal.timeout(10_000),
      });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      return await response.json();
    } catch (error) {
      lastError = error;
    }
  }
  // Un id sin respuesta no se salta en silencio: eso dejaría un catálogo
  // incompleto que parecería válido.
  throw new Error(`[catalog] ${pathname}: ${String(lastError)}`);
}

async function mapLimit(items, limit, fn) {
  const results = [];
  let cursor = 0;
  const workers = Array.from(
    { length: Math.min(limit, items.length) },
    async () => {
      while (cursor < items.length) {
        const index = cursor++;
        results[index] = await fn(items[index]);
      }
    }
  );
  await Promise.all(workers);
  return results;
}

/** Colores de marca de los recorridos publicados por Dbus, sin geometría ni horarios. */
async function withLineColors(lines) {
  const list = await getBrandingPage(LINE_COLOR_SOURCE);
  const pages = new Map(
    Array.from(
      list.matchAll(/<a href="(https:\/\/dbus\.eus\/[^"]+)">\s*(B?\d+)\s*\|/g),
      ([, url, code]) => [code.replace(/^0+/, ''), url]
    )
  );
  return mapLimit(lines, CONCURRENCY, async (line) => {
    const url = pages.get(line.cod);
    if (!url)
      throw new Error(`[catalog] sin ficha de color para la línea ${line.cod}`);
    const page = await getBrandingPage(url);
    const colorCounts = new Map();
    const polylines =
      /var WPGM_PathLineData_\d+\s*=\s*\[([^\]]*)\];\s*var WPGM_PathLine_\d+\s*=\s*new google\.maps\.Polyline\(\{[^}]*strokeColor:\s*"#([0-9a-f]{6})"/gi;
    for (const [, points, hex] of page.matchAll(polylines)) {
      if (!points.includes('LatLng(')) continue;
      const color = hex.toUpperCase();
      colorCounts.set(color, (colorCounts.get(color) ?? 0) + 1);
    }
    const ordered = [...colorCounts].sort((left, right) => right[1] - left[1]);
    const [color, count] = ordered[0] ?? [];
    if (!color || ordered[1]?.[1] === count) {
      throw new Error(
        `[catalog] color de marca no inequívoco para la línea ${line.cod}`
      );
    }
    return { ...line, colorArgb: 0xff000000 | Number.parseInt(color, 16) };
  });
}

/** Descubre el rango de ids y devuelve todas las respuestas de línea. */
async function discoverLines() {
  const responses = new Map();
  let lastWithData = 0;
  let scanned = FIRST_LINE_ID - 1;

  while (scanned < HARD_CAP) {
    const block = Array.from(
      { length: Math.min(BLOCK, HARD_CAP - scanned) },
      (_, i) => String(scanned + i + 1)
    );
    const batch = await mapLimit(block, CONCURRENCY, (id) =>
      getJson(`/itinerariosLinea?idLinea=${id}`)
    );
    block.forEach((id, i) => {
      responses.set(id, batch[i]);
      const raw = batch[i];
      if (
        raw?.estado === 'DATOS' &&
        Array.isArray(raw.lista) &&
        raw.lista.length > 0
      ) {
        lastWithData = Math.max(lastWithData, Number(id));
      }
    });
    scanned += BLOCK;
  }

  return { responses: [...responses.values()], scanned, lastWithData };
}

if (process.argv.includes('--refresh-line-colors')) {
  const previous = JSON.parse(await fs.readFile(outFile, 'utf8'));
  const lines = await withLineColors(previous.lines);
  await fs.writeFile(
    outFile,
    `${JSON.stringify({ ...previous, lines }, null, 2)}\n`
  );
  console.log(
    `[catalog] ${lines.length} colores oficiales actualizados → ${outFile}`
  );
  process.exit(0);
}

const discovered = await discoverLines();
const lineResponses = discovered.responses;

const lines = [];
const itineraries = [];
for (const raw of lineResponses) {
  if (!raw || raw.estado !== 'DATOS' || !Array.isArray(raw.lista)) continue;
  const id = String(raw.linea?.id ?? '');
  const cod = String(raw.linea?.cod ?? '');
  if (!id || !cod) continue;
  lines.push({ id, cod });
  for (const itinerario of raw.lista) {
    itineraries.push({
      id: String(itinerario.id),
      lineId: id,
      lineCod: cod,
      destination: String(itinerario.destino || ''),
    });
  }
}

const stopResponses = await mapLimit(itineraries, CONCURRENCY, (itinerario) =>
  getJson(`/paradasItinerario?idItinerario=${itinerario.id}`)
);

const stopsByCod = new Map();
for (let i = 0; i < itineraries.length; i++) {
  const itinerario = itineraries[i];
  const raw = stopResponses[i];
  itinerario.stops = [];
  if (!raw || !Array.isArray(raw.lista)) continue;
  for (const item of raw.lista) {
    const cod = String(item?.cod ?? '');
    const desc = String(item?.desc ?? '').trim();
    if (!cod || !desc) continue;
    itinerario.stops.push(cod);
    const existing = stopsByCod.get(cod);
    if (existing) {
      if (!existing.lines.includes(itinerario.lineCod)) {
        existing.lines.push(itinerario.lineCod);
      }
      if (!existing.destinations.includes(itinerario.destination)) {
        existing.destinations.push(itinerario.destination);
      }
    } else {
      stopsByCod.set(cod, {
        cod,
        desc,
        lines: [itinerario.lineCod],
        destinations: [itinerario.destination],
      });
    }
  }
}

for (const line of lines) {
  line.destinations = itineraries
    .filter((itinerario) => itinerario.lineId === line.id)
    .map((itinerario) => itinerario.destination)
    .filter(Boolean);
  line.stops = [
    ...new Set(
      itineraries
        .filter((itinerario) => itinerario.lineId === line.id)
        .flatMap((itinerario) => itinerario.stops)
    ),
  ];
}

const catalog = {
  generatedAt: new Date().toISOString(),
  source: BASE,
  attribution: 'Datos de paradas: Dbus Donostia (API pública SSIIMovilWSv2)',
  coverage: {
    lineIdsScanned: discovered.scanned,
    lastLineIdWithData: discovered.lastWithData,
    emptyTail: discovered.scanned - discovered.lastWithData,
  },
  lines: await withLineColors(lines),
  itineraries,
  stops: [...stopsByCod.values()].sort((a, b) =>
    a.cod.localeCompare(b.cod, 'es', { numeric: true })
  ),
};

// Una API degradada que devuelve "NO ITINERARIOS" para todo no debe
// sobrescribir un índice bueno con un catálogo vacío.
if (lines.length === 0 || stopsByCod.size === 0) {
  throw new Error(
    '[catalog] sin líneas o paradas en la respuesta; se conserva el índice anterior'
  );
}

await fs.mkdir(path.dirname(outFile), { recursive: true });
await fs.writeFile(outFile, `${JSON.stringify(catalog, null, 2)}\n`);
console.log(
  `[catalog] ${lines.length} líneas · ${itineraries.length} itinerarios · ${stopsByCod.size} paradas · ids 1..${discovered.scanned} → ${outFile}`
);
