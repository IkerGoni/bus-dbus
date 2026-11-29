# Estado — bus-dbus

Actualizado: 2026-11-29 · Última sesión: consolidación del monorepo y actualización de hitos M1 (testers `alpha`, modo alarma validado y revocación de `BOT_TOKEN`)

## Objetivo actual

**`Badator!`** (**Android**, Kotlin + Jetpack Compose) es el único producto activo del repositorio. La versión **`v1.2.0` (`versionCode 3`)** está en la prueba cerrada (`alpha`) de Google Play (**2/14 días con >12 testers activos**) con el modo de aviso **Alarma** (ya probado en condiciones reales y plenamente funcional) y el rediseño visual v4. Las pistas `beta` y `production` están vacías; GitHub Releases sigue en `v1.1.0`.

El monorepo queda consolidado en `apps/android/` + `packages/` (`@dbus/core`, `@dbus/contracts`) + `tools/`. Hoja de ruta vigente en [`docs/08-engineering-plan/ROADMAP.md`](docs/08-engineering-plan/ROADMAP.md).

Histórico de sesiones anteriores: `git log` y
[`docs/auditoria/2026-11-estado-publicacion.md`](docs/auditoria/2026-11-estado-publicacion.md).

## Hecho en esta sesión

- **Fase 1 — Bot de Telegram archivado ([ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md)):**
  - Tag `archive/bot-2026-11-29` creado sobre el último commit con bot (`10f5924`).
  - Catálogo único consolidado en `packages/contracts/data/` (`dbus-catalog.json` + `dbus-stop-coordinates.json`, cierra H17/P12) con generadores y refresco semanal en `tools/catalog/`; Gradle de Android apunta a esa ruta y mantiene los conteos `548 / 514 / 39 / 127`.
  - Prueba de contrato contra la API real de Dbus movida a `packages/core/tests/integration.test.ts` (`vitest.live.config.ts`), `integration.yml` y el script diario del servidor (`dbus-integration-daily.sh`) actualizados y verificados por proxy ES.
  - Retirados `apps/bot/`, `Procfile`, `pg`/`telegraf` y pasos de CI del bot.
- **Fase 2 — PWA archivada ([ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md)):**
  - Tag `archive/pwa-2026-11-29` creado (`531432f`, incluye el fix `1902509` de nombres de parada).
  - Retirada `apps/mobile/` del workspace pnpm, scripts raíz y CI; `docs/04-planning/`, `docs/05-ui/` y `docs/plan/` marcados como históricos en `docs/README.md`.
- **Fase 3 — Robustez de Android (`android/robustez` integrada en `main`):**
  - Re-verificados los hallazgos Android de `docs/auditoria/2026-11-arquitectura.md`: H5/P3, H15, H20 y H21 ya estaban remediados y cubiertos por tests en `v1.2.0` (`AlertEngineTest`, `ConfigTest`).
  - Aplicada **P5**: `callTimeoutSec` ajustado de `15` a `8` s en `apps/android/app/src/main/assets/config.json` con aserciones en `ConfigTest`, alineado con `04-android-platform.md §0`. Verificado con `./gradlew check assembleDebug`.
- **Fase 4 — Docs y roadmap al día:**
  - Creado [`docs/08-engineering-plan/ROADMAP.md`](docs/08-engineering-plan/ROADMAP.md) con los hitos **M1** (`Badator!` en producción), **M2** (`v1.3` «Fiable») y **M3** (`v1.4` según uso).
  - `SPRINT-7` (avisos recurrentes) marcado como **descartado (decisión 2026-11-29)** y `SPRINT-8` (KMP/iOS) **en espera de datos de uso de Google Play**.
  - Alineados `AGENTS.md`, `README.md`, `README.es.md`, `docs/README.md`, `docs/contributing/02-ramas-integracion.md` y `ESTADO.md` con el monorepo resultante.

- **Hitos M1 validados (2026-11-29):**
  - Prueba cerrada (`alpha`) en Google Play en progreso positivo: **2/14 días con >12 testers activos**.
  - **Modo alarma** en avisos probado en condiciones reales y validado como plenamente funcional en `v1.2.0`.
  - **`BOT_TOKEN` revocado formalmente** en `@BotFather` tras el archivo del bot de Telegram ([ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md)).

## Pendiente (para Iker)

1. **M1 — Prueba cerrada en Google Play (`alpha`):** completar los 14 días con al menos 12 testers activos (**2/14 días con >12 testers activos**), revisar el euskera de la ficha y comprobar en dispositivo real las políticas de privacidad (ES/EU/EN).
2. **Decisiones de publicación:** resolver el draft vacío en `internal` (Google Play) y decidir si se publica `v1.2.0` en GitHub Releases.

## Decisiones tomadas

- **2026-11-29 — Consolidación de producto:** el bot de Telegram ([ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md)) y la PWA ([ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md)) se archivan en tags; los avisos recurrentes **no se reabren** (avisos exclusivamente de un solo uso); KMP/iOS queda en espera de datos de uso reales de Google Play.
- El repositorio público solo contiene el historial purgado; el anterior se conserva como `bus-dbus-archive-privado` (privado, nunca público).
- Las subidas a Play se hacen con `tools/play-store/10-release-gplay.mjs` y necesitan autorización explícita para cada versión.
- Las skills genéricas de terceros no se versionan en el repo público.
