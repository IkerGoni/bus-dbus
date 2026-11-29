# Roadmap de producto e ingeniería — Badator! (Bus Donostia)

Actualizado: 2026-11-29 · Producto único activo: **Badator!** (app nativa Android, Kotlin + Jetpack Compose).

> **Estado de partida (2026-11-29):** `Badator!` `v1.2.0` (`versionCode 3`, modo alarma en avisos —ya validado en condiciones reales— y rediseño visual v4) está en la prueba cerrada (`alpha`) de Google Play (**2/14 días con >12 testers activos**). El bot de Telegram ([ADR 010](../03-architecture/adrs/010-archivo-bot-telegram.md), tag `archive/bot-2026-11-29`, `BOT_TOKEN` revocado) y la PWA ([ADR 011](../03-architecture/adrs/011-archivo-pwa.md), tag `archive/pwa-2026-11-29`) están archivados. Los avisos siguen siendo exclusivamente de **un solo uso** (decisión 2026-11-29).

---

## Hitos

### M1 — `Badator!` en producción (salir de `alpha`)

**Propietario:** Iker (operación en Play Console y prueba en dispositivo real).

- [ ] Completar la prueba cerrada (`alpha`) en Google Play (**en curso: 2/14 días con >12 testers activos**; requisito: 12 testers activos durante 14 días).
- [ ] Revisión nativa del euskera de la ficha de Google Play.
- [ ] Verificación en dispositivo físico de las políticas de privacidad (ES/EU/EN).
- [ ] Decidir cierre del draft vacío en `internal` (Play Console) y publicación de `v1.2.0` en GitHub Releases.
- [x] Verificación en condiciones reales del **modo alarma** en avisos (`v1.2.0`, plenamente funcional).
- [x] Revocar formalmente el antiguo `BOT_TOKEN` en `@BotFather` tras el archivo del bot ([ADR 010](../03-architecture/adrs/010-archivo-bot-telegram.md)).

**Criterio de cierre:** `Badator!` disponible en la pista `production` de Google Play.

---

### M2 — `v1.3` «Fiable»

**Foco:** robustez, mantenibilidad de pantallas y rendimiento medido en frío.

- **Robustez Android (Fase 3 — ya integrada en `main`):** H5/P3, H15, H20 y H21 re-verificados en `v1.2.0` + P5 aplicada (`callTimeout` 8 s en `assets/config.json` y `ConfigTest`). Ver [auditoría de arquitectura](../auditoria/2026-11-arquitectura.md).
- **Auditoría P7 (`AppContainer`):** extraer `LiveRepository` (`fetchStop`, `fetchStops`, `liveFeeds`, registro de hora y colores) y `MonitoringStarter` (observador de `alerts`) para dejar `AppContainer` como cableado puro (H9).
- **Auditoría P8 (recomposición y lógica en UI):** claves estables completas en `items(...)`, aislar `nowMs` en A05, mover helpers puros de presentación a `domain/` con tests y deduplicar peticiones en vuelo por parada en `fetchStop` (H10, H11, H16).
- **División de composables grandes:** partir los composables que superan las 500 líneas en subcomponentes enfocados para mejorar mantenibilidad y `@Preview`.
- **Baseline Profile:** generar y verificar Baseline Profile del flujo crítico (`Home` → `StopDetail` → `Alerts`).
- **Métricas base reproducibles:** medir tiempo de arranque en frío (TTID/TTFD) y tamaño del APK/AAB release antes y después de los cambios.

**Criterio de cierre:** `./gradlew check assembleDebug` en verde, Baseline Profile integrado y métricas de arranque y tamaño registradas.

---

### M3 — `v1.4` (según el uso en producción)

**Foco:** accesos rápidos cotidianos guiados por feedback real tras M1.

- **Widget de parada favorita** en la pantalla de inicio de Android (Glance / AppWidget) para consultar llegadas sin abrir la app.
- **App shortcuts** (accesos directos desde el icono de la app a paradas o acciones frecuentes).
- Ajustes y mejoras priorizadas a partir del feedback real en Google Play y GitHub Issues.

---

## Alcance descartado o en espera (decisión 2026-11-29)

| Iniciativa | Doc original | Estado | Motivo |
|---|---|---|---|
| **Avisos recurrentes diarios** | [`sprints/SPRINT-7-v1.2-recurrentes-y-marca.md`](sprints/SPRINT-7-v1.2-recurrentes-y-marca.md) | **Descartado** | Decisión de producto (2026-11-29): los avisos siguen siendo de un solo uso y no se reabren los recurrentes. |
| **KMP + app nativa iOS** | [`sprints/SPRINT-8-v2.0-kmp-y-ios.md`](sprints/SPRINT-8-v2.0-kmp-y-ios.md) | **En espera** | En espera de datos de uso reales tras la salida a producción de Android en Google Play (M1). |
| **Bot de Telegram** | [ADR 010](../03-architecture/adrs/010-archivo-bot-telegram.md) | **Archivado** | Tag `archive/bot-2026-11-29`. No revivir sin acuerdo explícito. |
| **PWA web** | [ADR 011](../03-architecture/adrs/011-archivo-pwa.md) | **Archivada** | Tag `archive/pwa-2026-11-29`. No revivir sin acuerdo explícito. |
