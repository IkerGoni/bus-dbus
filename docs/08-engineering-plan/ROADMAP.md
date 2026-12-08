# Roadmap de producto e ingeniería — Badator! (Bus Donostia)

Actualizado el 2026-12-05 · Producto único activo: **Badator!** (app nativa Android, Kotlin + Jetpack Compose).

> **Play, 2026-12-05:** `v1.3.0` (`versionCode 4`) figura como `completed` en la pista cerrada `alpha`. La pista `production` está vacía. La consulta de pistas no confirma la continuidad de inscripción de testers ni la concesión del acceso a producción.

> **Estado de partida (2026-11-30):** `Badator!` `v1.2.0` (`versionCode 3`, modo alarma en avisos y rediseño visual v4) está en la prueba cerrada (`alpha`) de Google Play (observación reportada por Iker el 2026-11-29: `2/14 días con >12 testers activos`; no es estado actual y la confirmación en Play Console sigue pendiente). Sobre el modo alarma, consta una prueba funcional reportada por Iker el 2026-11-29 acotada al escenario probado en `v1.2.0`, sin validación general cerrada en todas las condiciones reales. El bot de Telegram ([ADR 010](../03-architecture/adrs/010-archivo-bot-telegram.md), tag `archive/bot-2026-11-29`) y la PWA ([ADR 011](../03-architecture/adrs/011-archivo-pwa.md), tag `archive/pwa-2026-11-29`) están archivados: el token histórico expuesto en `bot-code.zip` quedó revocado en la [auditoría del 2026-11-23](../07-android-mvp/auditoria-secretos.md), mientras que la revocación reportada el 2026-11-29 del `BOT_TOKEN` que quedaba vigente tras el archivo sigue sin comprobación independiente. Los avisos siguen siendo exclusivamente de **un solo uso** (decisión 2026-11-29).

---

## Hitos

### M1 — `Badator!` en producción (salir de `alpha`)

**Propietario:** Iker (operación en Play Console y prueba en dispositivo real).

- [ ] Confirmar en Google Play Console que **al menos 12 testers han estado inscritos de forma continua durante 14 días** y solicitar acceso a producción cuando el panel lo permita. El dato reportado por Iker el 2026-11-29 queda como observación histórica. [Requisitos de prueba de Play](https://support.google.com/googleplay/android-developer/answer/14151465).
- [ ] Revisión nativa del euskera de la ficha de Google Play.
- [ ] Verificación en dispositivo físico de las políticas de privacidad (ES/EU/EN).
- [ ] Validación general del **modo alarma** en avisos en condiciones reales *(consta prueba funcional acotada al escenario reportado por Iker el 2026-11-29 en `v1.2.0`; la validación general en condiciones reales no se da por completada)*.
- [ ] Decidir cierre del draft vacío en `internal` (Play Console) y publicación de `v1.2.0` en GitHub Releases.
- [ ] Confirmar la revocación en `@BotFather` y el borrado local del `BOT_TOKEN` que quedaba vigente tras el archivo del bot ([ADR 010](../03-architecture/adrs/010-archivo-bot-telegram.md)) *(revocación reportada el 2026-11-29, aún no comprobada independientemente; distinta del token histórico expuesto en `bot-code.zip`, ya revocado en la [auditoría del 2026-11-23](../07-android-mvp/auditoria-secretos.md))*.

**Criterio de cierre:** `Badator!` disponible en la pista `production` de Google Play.

---

### M2 — `v1.3` «Fiable»

**Foco:** robustez, mantenibilidad de pantallas y rendimiento medido en frío.

- **Sprint 9 · experiencia de aviso única y limpieza visual:** plan en [`sprints/SPRINT-9-v1.3-ux-avisos-y-limpieza.md`](sprints/SPRINT-9-v1.3-ux-avisos-y-limpieza.md) (base `main` `d415d13`, UI de la APK de testing integrada).
- **Robustez Android (Fase 3 — ya integrada en `main`):** H5/P3, H15, H20 y H21 re-verificados en `v1.2.0` + P5 aplicada (`callTimeout` 8 s en `assets/config.json` y `ConfigTest`). Ver [auditoría de arquitectura](../auditoria/2026-11-arquitectura.md).
- **Auditoría P7 (`AppContainer`):** extraer `LiveRepository` (`fetchStop`, `fetchStops`, `liveFeeds`, registro de hora y colores) y `MonitoringStarter` (observador de `alerts`) para dejar `AppContainer` como cableado puro (H9).
- **Auditoría P8 (recomposición y lógica en UI):** claves estables completas en `items(...)`, aislar `nowMs` en A05, mover helpers puros de presentación a `domain/` con tests y deduplicar peticiones en vuelo por parada en `fetchStop` (H10, H11, H16).
- **División de composables grandes:** partir los composables que superan las 500 líneas en subcomponentes enfocados para mejorar mantenibilidad y `@Preview`.
- **Baseline Profile:** generar y verificar Baseline Profile del flujo crítico (`Home` → `StopDetail` → `Alerts`).
- **Métricas base reproducibles:** medir tiempo de arranque en frío (TTID/TTFD) y tamaño del APK/AAB release antes y después de los cambios.

**Criterio de cierre:** `./gradlew check assembleDebug` en verde, Baseline Profile integrado y métricas de arranque y tamaño registradas.

---

### M3 — `v1.4` «Crecimiento y confianza»

**Foco:** conseguir las primeras descargas públicas, facilitar que los usuarios recomienden la app y construir una base fácil de mantener para novedades y comunicados. M1 va antes de la distribución pública de la v1.4. El desarrollo de M3 puede comenzar durante la prueba cerrada.

- **Sprint 10:** contrato y host de mensajes, preparación de salida pública, ficha localizada y referencia de métricas.
- **Sprint 11:** novedades, comunicados, recomendación, valoración de Play independiente y piloto estacional.
- **Sprint 12:** QA física, comparación de rendimiento, privacidad y candidato de publicación.

El acceso directo a la parada favorita y el widget se reconsideran tras los datos de uso público. [Alcance técnico, aceptación y dependencias de M3](M3-v1.4-crecimiento-y-confianza.md).

---

## Alcance descartado o en espera (decisión 2026-11-29)

| Iniciativa | Doc original | Estado | Motivo |
|---|---|---|---|
| **Avisos recurrentes diarios** | [`sprints/SPRINT-7-v1.2-recurrentes-y-marca.md`](sprints/SPRINT-7-v1.2-recurrentes-y-marca.md) | **Descartado** | Decisión de producto (2026-11-29): los avisos siguen siendo de un solo uso y no se reabren los recurrentes. |
| **KMP + app nativa iOS** | [`sprints/SPRINT-8-v2.0-kmp-y-ios.md`](sprints/SPRINT-8-v2.0-kmp-y-ios.md) | **En espera** | En espera de datos de uso reales tras la salida a producción de Android en Google Play (M1). |
| **Bot de Telegram** | [ADR 010](../03-architecture/adrs/010-archivo-bot-telegram.md) | **Archivado** | Tag `archive/bot-2026-11-29`. No revivir sin acuerdo explícito. |
| **PWA web** | [ADR 011](../03-architecture/adrs/011-archivo-pwa.md) | **Archivada** | Tag `archive/pwa-2026-11-29`. No revivir sin acuerdo explícito. |
