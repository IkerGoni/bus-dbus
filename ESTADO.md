# Estado — bus-dbus

Actualizado: 2026-12-08 · Última sesión: integración local de `android/v131-release` (`ce3cf29`) y `sprint/m3-v14-crecimiento-confianza` (`b820c20`) en `android/qa-integracion-m3` con APK QA debug `1.4.0` (`versionCode 5`), pendiente de QA del usuario (sin avanzar `main` ni subir a Play)

## Objetivo actual

**`Badator!`** (**Android**, Kotlin + Jetpack Compose) es el único producto activo del repositorio. La versión **`v1.2.0` (`versionCode 3`)** está en la prueba cerrada (`alpha`) de Google Play (observación reportada por Iker el 2026-11-29: `2/14 días con >12 testers activos`; no es estado actual y la confirmación en Play Console sigue pendiente) con el modo de aviso **Alarma** (consta prueba funcional acotada al escenario reportado por Iker el 2026-11-29; la validación general en condiciones reales sigue pendiente) y el rediseño visual v4. Las pistas `beta` y `production` están vacías; GitHub Releases sigue en `v1.1.0`.

El monorepo queda consolidado en `apps/android/` + `packages/` (`@dbus/core`, `@dbus/contracts`) + `tools/`. Hoja de ruta vigente en [`docs/08-engineering-plan/ROADMAP.md`](docs/08-engineering-plan/ROADMAP.md).

Histórico de sesiones anteriores: `git log` y
[`docs/auditoria/2026-11-estado-publicacion.md`](docs/auditoria/2026-11-estado-publicacion.md).

## Hecho en esta sesión

- **Integración local de QA para M3 `v1.4.0` (2026-12-08, rama local `android/qa-integracion-m3`, `main` sin avanzar en `56eb688`, sin subir):**
  - Dos merges `--no-ff` en orden: `1abee64` (`android/v131-release`, `ce3cf29`) y `a388a8c` (`sprint/m3-v14-crecimiento-confianza`, `b820c20`); los 6 conflictos de solape resueltos preservando el árbol de M3 (`0` diferencias en `apps/android/**` y `packages/**` frente a `b820c20`) y manteniendo los docs únicos de `android/v131-release`.
  - Verificación en verde con relanzado completo (`--rerun-tasks`): `pnpm run verify` (`55/55` tests TS), `check-identity.mjs` (`0`/`0`), `./gradlew check assembleDebug` (`574` tests debug / `379` release, `0` fallos; `lintDebug` `0` errores).
  - Generado el APK QA debug `1.4.0` (`versionCode 5`, `eus.busdonostia.app`). Siguiente puerta: **QA del usuario** antes de decidir avance de `main` y publicación.

- **Histórico — candidato `v1.3.1` sin subir (2026-12-05, fuente `ce3cf29` en `android/v131-release`, integrado en `1abee64` y superado en código por M3 `1.4.0` en `a388a8c`):**
  - Iconos de marca, bienvenida con icono oficial y acción «Compartir Badator!» en Ajustes; `versionCode 5`, `versionName 1.3.1`.
  - `./gradlew check assembleDebug bundleRelease` en verde con tests y lint relanzados (`504` debug / `336` release, `0` fallos; `lintDebug` `0` errores). AAB firmado con la clave de subida y verificado con bundletool (`5` / `1.3.1`).
  - Ficha ES/EU/EN en [`docs/play-console/ficha-badator-1.3.1.json`](docs/play-console/ficha-badator-1.3.1.json); paquete en `build/outputs/play-store/v1.3.1/metadata/` (textos, icono 512, gráfico 1024×500 y 5 capturas por idioma con datos reales de Dbus, 1106×2211). `gplay metadata validate` válido y `gplay preflight` con `0` errores.
  - Alcance del milestone M3 (`v1.4`) en [`docs/08-engineering-plan/M3-v1.4-crecimiento-y-confianza.md`](docs/08-engineering-plan/M3-v1.4-crecimiento-y-confianza.md).

- **Remediación de auditoría Android v1.3 en `integration/badator-v13` ([`docs/auditoria/2026-11-v13-remediacion.md`](docs/auditoria/2026-11-v13-remediacion.md)):**
  - Cerrados los 9 hallazgos confirmados (`M1` tema oscuro raíz + hojas, `M2` clearances IME y scroll de errores en `AlertEditScreen`, `M3` formato `>= 60 min`, `validatedClockTime` con `FreshnessConfig` en `Europe/Madrid` y layout hero sin recorte, `M4` cota peatonal con `GeoConfig` y píldora solo distancia, `m1` `FavoriteStar` + `maxLines = 2`, `m2` catálogo offline con colores ARGB oficiales en `39/39` líneas, `m3` slider discreto sin chips duplicados, `n1` divisores simétricos + `bodySmall` OSM y retirada de `arrivalDividerInset`, `n2` tokens radar y `headerWashAlpha` en `design-tokens.json`).
  - Re-auditoría adversarial ciega cerrada con **`APPROVED (0 BLOCKER · 0 MAJOR · 0 MINOR · 0 NIT)`** en R5 y recuentos sincronizados (`304` tests totales: `55` TS en `packages/**` + `249` Android debug / `190` release, `lintDebug` `0` errores, `check-identity.mjs` = `0`).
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

- **Seguimiento M1 — reportes del 2026-11-29 (pendientes de cierre/confirmación):**
  - Prueba cerrada (`alpha`) en Google Play: observación reportada por Iker el 2026-11-29 de `2/14 días con >12 testers activos` (no constituye estado actual; confirmación oficial en Play Console pendiente).
  - **Modo alarma** en avisos (`v1.2.0`): prueba funcional reportada por Iker el 2026-11-29 y acotada a ese escenario; no se da por completada la validación general en condiciones reales.
  - **`BOT_TOKEN` del bot archivado ([ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md)):** revocación reportada el 2026-11-29, sin comprobación independiente ni verificación del borrado local; es distinta del token histórico expuesto en `bot-code.zip`, que ya quedó revocado y rotado en la [auditoría del 2026-11-23](docs/07-android-mvp/auditoria-secretos.md).

## Pendiente (para Iker)

0. **QA del usuario sobre el APK debug `1.4.0` (`versionCode 5`) y decisión posterior de Play:** completar la QA del usuario en dispositivo antes de avanzar `main` o decidir publicación. Nota de versionado: tanto el candidato histórico `v1.3.1` (`ce3cf29`, sin subir) como el árbol integrado `v1.4.0` usan `versionCode 5`; la selección de candidato y el versionado para Google Play se decidirán después de la QA (si se usa `versionCode 5` para `v1.3.1`, `v1.4.0` necesitará un `versionCode` superior). Pendiente también confirmar en Play Console los 14 días con 12 testers, revisar capturas/ficha y la revisión nativa del euskera (`home_open_stop` usa «geralekua» y el resto de la app «geltoki»).

1. **Confirmar revocación y borrado local del `BOT_TOKEN` vigente tras el archivo ([ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md)):** distinguir del token histórico expuesto en `bot-code.zip` (ya revocado en la [auditoría del 2026-11-23](docs/07-android-mvp/auditoria-secretos.md)); aunque el 2026-11-29 se reportó la revocación del token que quedaba vigente, falta confirmación comprobada en `@BotFather` y borrado del secreto local guardado fuera del repo.
2. **M1 — Prueba cerrada en Google Play (`alpha`) y verificación en dispositivo real:** completar y confirmar en Play Console los 14 días con al menos 12 testers activos *(solo consta la observación reportada por Iker el 2026-11-29 de `2/14 días con >12 testers`)*, revisar el euskera de la ficha, comprobar las políticas de privacidad (ES/EU/EN) y completar la validación general en condiciones reales del modo alarma *(la prueba reportada por Iker el 2026-11-29 queda acotada a su escenario)*.
3. **Decisiones de publicación:** resolver el draft vacío en `internal` (Google Play) y decidir si se publica `v1.2.0` en GitHub Releases.

## Decisiones tomadas

- **2026-11-29 — Consolidación de producto:** el bot de Telegram ([ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md)) y la PWA ([ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md)) se archivan en tags; los avisos recurrentes **no se reabren** (avisos exclusivamente de un solo uso); KMP/iOS queda en espera de datos de uso reales de Google Play.
- El repositorio público solo contiene el historial purgado; el anterior se conserva como `bus-dbus-archive-privado` (privado, nunca público).
- Las subidas a Play se hacen con `tools/play-store/10-release-gplay.mjs` y necesitan autorización explícita para cada versión.
- Las skills genéricas de terceros no se versionan en el repo público.
