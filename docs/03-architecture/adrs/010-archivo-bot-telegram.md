# ADR 010: Archivo del bot de Telegram (`apps/bot`)

- **Estado:** Aceptado (2026-11-29, decisión de Iker)
- **Sustituye en la práctica a:** la parte del bot de los ADRs 001–008 y de `docs/plan/repo-split.md`
- **Relacionados:** [ADR 009](009-android-nativo-mvp.md) (app nativa como producto publicado), [`packages/core/API.md`](../../../packages/core/API.md), [alert-semantics.md](../../../packages/contracts/alert-semantics.md)

## Contexto

El producto publicado es la app Android **Badator!** (ADR 009, v1.2.0 en
prueba cerrada de Google Play). El bot de Telegram (`apps/bot`) quedó sin
despliegue público: se ejecutó en un servidor de desarrollo y ya no está en
marcha. Mantenerlo cuesta verificación (107 de los tests offline eran del
bot), dos catálogos duplicados en el repo (H17/P12) y plumbing de CI y
workspace para un producto que no se publica.

## Decisión

**Archivar el bot**, no borrarlo de la historia:

- **Tag de resurrección:** `archive/bot-2026-11-29` (último `main` con el bot
  completo, commit `10f5924`). Todo el código del bot vive ahí, incluida la
  rama de trabajo si hubiera cambios sin fusionar.
- **Razón:** sin usuarios de Telegram ni despliegue, el bot no justifica su
  coste de mantenimiento. Los datos reales, la identidad de línea y las
  garantías de avisos siguen vigentes vía `packages/**` y la app Android.

## Qué se movió y adónde

| Antes (apps/bot) | Ahora | Nota |
|---|---|---|
| `data/dbus-catalog.json` | `packages/contracts/data/dbus-catalog.json` | Catálogo único de descubrimiento; cierra H17/P12 (se borra el `catalog.json` duplicado) |
| `data/dbus-stop-coordinates.json` | `packages/contracts/data/dbus-stop-coordinates.json` | Índice local de coordenadas OSM |
| `scripts/build-catalog.mjs` | `tools/catalog/build-catalog.mjs` | Rutas relativas corregidas |
| `scripts/build-stop-coordinates.mjs` | `tools/catalog/build-stop-coordinates.mjs` | Ídem |
| `scripts/refresh-catalog-weekly.sh` | `tools/catalog/refresh-catalog-weekly.sh` | Sin pnpm: `node tools/catalog/build-catalog.mjs` |
| `scripts/com.dbus.catalog-weekly.plist` | `tools/catalog/com.dbus.catalog-weekly.plist` | Plantilla launchd |
| `src/nearby.ts` → `haversineMeters` | `packages/core/src/geo.ts` | Cambio **aditivo** permitido por `API.md`; la paridad con Android vive ahora en `packages/core/tests/geo-parity.test.ts` |
| `tests/integration.test.ts` (parte live) | `packages/core/tests/integration.test.ts` | Contrato del cliente `@dbus/core` contra Dbus real, sin Telegram ni BD |

**No se movió** (muere con el bot; vive en el tag): handlers/comandos de
Telegram, `render.ts`, `db.ts` (PostgreSQL/SQLite), scheduler de avisos
Telegram, sesión multi-paso, `escapeMd` (sigue en core), tests de handlers/
alertas/favoritos.

## Qué exige esto de los consumidores

- **Android:** la tarea `merge<Variant>Catalog` lee ahora
  `packages/contracts/data/*.json` (mismo contenido, mismo
  `CatalogTest.kt`: 548/514/39/127).
- **CI:** `ci.yml` ya no compila/testea el bot; `android.yml` vigila
  `packages/contracts/data/**`; `integration.yml` ejecuta el test de
  contrato de `packages/core` (manual, igual que antes).
- **Verificación diaria:** el script del servidor
  (`ops/scripts/dbus-integration-daily.sh`) ejecuta
  `pnpm --filter @dbus/core exec vitest run tests/integration.test.ts` por
  proxy ES.
- **Workflow semanal del catálogo:** cron/lunchd apunta a
  `tools/catalog/refresh-catalog-weekly.sh`.

## Reglas del bot que sobreviven (aplican a Android y `packages/**`)

Las reglas 1 (datos reales únicamente, API de Dbus), 2 (llegadas siempre en
vivo: el catálogo es índice, nunca fuente de horarios), 5 (identidad de
línea: código público manda, id interno alias), 6 (dedup favoritos) y 7
(dedup/caducidad/preferencia GPS de avisos) del antiguo `AGENTS.md` se
aplican igual a la app Android y a los paquetes compartidos. Las reglas 3
(BOT_TOKEN), 4 (instancia única) y 9 (reinicio del bot) desaparecen con el
bot.

## Cómo resucitar el bot

1. `git checkout archive/bot-2026-11-29 -- apps/bot` (trae el árbol completo:
   src, tests, scripts, package.json, tsconfig, `.env.example`).
2. Restaurar el plumbing que se retiró con él, siguiendo el diff del tag:
   entradas de `package.json` raíz (`dev:bot`, `build`, `typecheck`, `test`,
   `lint`), `tsconfig.json`, `biome.json` (ignores + `@dbus/bot`), `.gitignore`
   (`apps/bot/.env`), CODEOWNERS, workflows `ci.yml`/`integration.yml`,
   `pnpm install` para regenerar el lockfile.
3. El catálogo ya no está en `apps/bot/data/`: o se restaura el path antiguo
   con un symlink de datos, o se actualiza `apps/bot/src/catalog.ts` para leer
   `packages/contracts/data/dbus-catalog.json` (preferible; el generador ya
   vive en `tools/catalog/`).
4. Rotar `BOT_TOKEN` en `@BotFather` antes de arrancar nada (el token anterior
   se considera comprometido al quedar fuera de uso) y volver a crear la
   base de datos (`DATABASE_URL` de PostgreSQL) o aceptar arrancar en frío.
5. Decidir si el cliente `@dbus/core` necesita de nuevo `maxIdleMs` para el
   refresco en segundo plano del bot (ya está en la superficie congelada).

## Consecuencias

- `pnpm verify` / `verify:offline` cubren solo `packages/**` (los tests del
  bot salen de la suite; la paridad de dominio sigue completa vía core +
  Android). Hoy ambas variantes ejecutan los mismos 54 tests, ninguno con red.
- Un solo catálogo en el repo, propiedad de `packages/contracts`.
- El token del bot debe revocarse en `@BotFather` (pendiente de Iker; el
  secreto local se borra tras la confirmación).
- **El plan KMP/iOS (`docs/08-engineering-plan/`) queda con un supuesto
  roto.** Su Sprint 8 apoyaba los avisos en segundo plano de iOS en
  `apps/bot` como servicio de vigilancia + APNs. Con el bot archivado, esa
  vía exige o resucitar el bot (arriba) o diseñar un backend mínimo nuevo.
  Se replantea en el roadmap; no se decide aquí.
