# Estado — bus-dbus

Actualizado: 2026-11-29 · Última sesión: consolidación del entorno, integración diaria y truncado de nombres en la PWA

## Objetivo actual

`Badator!` **`1.2.0` (`versionCode 3`)** está en la prueba cerrada (`alpha`) de
Google Play, con el modo de aviso **Alarma** y el rediseño visual v4. Las pistas
`beta` y `production` están vacías. GitHub Releases sigue en `v1.1.0`. El bot de
Telegram funciona y está verificado, pero no tiene despliegue público.

Histórico de sesiones anteriores: `git log` y
[`docs/auditoria/2026-11-estado-publicacion.md`](docs/auditoria/2026-11-estado-publicacion.md).

## Hecho en esta sesión

- **Entorno local consolidado.** El checkout de trabajo llevaba el historial previo a la
  purga (sin ancestro común con `origin/main`); se guardó en un bundle privado fuera del
  repo y se igualó a `origin/main`. Restos sin versionar (bot SQLite, fetcher `.pb`,
  `src/`, `public/`) archivados fuera del repo y borrados. Parado un `tsx watch`
  huérfano del fetcher de feeds `.pb` (vivo desde el 22-11). `BOT_TOKEN` local movido
  al almacén de secretos con `600`.
- **Dbus no responde desde la IP directa del servidor** (timeout de TCP, igual que desde
  los runners de GitHub); sí por un proxy ES. Por eso `pnpm verify` en local da 14
  fallos de integración por timeout aunque el código esté bien.
- **Integración diaria**: timer del servidor (07:30 Europe/Madrid) que ejecuta la sonda y
  `tests/integration.test.ts` + `tests/handlers.test.ts` contra `origin/main` por el
  proxy ES. Primera ejecución: sonda 200 y 36/36. Si falla abre o comenta el issue
  «Integración Dbus diaria en rojo». `integration.yml` sigue manual.
- **PWA, nombres de parada truncados** (`StopSelector`, `StopDetail`): el nombre envuelve
  (`line-clamp-2`), el metadato trunca, los botones de icono miden 48 px de verdad (en px)
  y el CTA «Crear alerta» sale de la cabecera. Medido en Chromium con los 546 nombres a
  320/390/430 px: 0 cortados, como máximo 2 líneas. `tsc -b` 28 → 28 y biome 202 → 202
  errores, todos preexistentes; el build de la PWA sigue rojo (B8). `ListRow` queda
  documentado en `apps/mobile/KNOWN_ISSUES.md`.

## Pendiente

1. Prueba cerrada: 12 testers durante 14 días en `alpha`, la revisión del euskera de la ficha
   y la comprobación en un dispositivo real de las políticas de privacidad y del modo alarma.
2. Decisiones de Iker: el draft vacío en `internal` (Play) y si se publica `v1.2.0` en GitHub Releases.
3. Decisiones de Iker del 2026-11-29, pendientes de ejecutar: **archivar el bot** y
   **archivar la PWA**; los avisos recurrentes **no se reabren**.
4. Rotar o revocar `BOT_TOKEN` en BotFather (el bot se archiva).

## Decisiones tomadas

- El repositorio público solo contiene el historial purgado; el anterior se
  conserva como `bus-dbus-archive-privado` (privado, nunca público).
- Las subidas a Play se hacen con `tools/play-store/10-release-gplay.mjs` y
  necesitan autorización explícita para cada versión.
- Bundle pre-purga borrado (2026-11-29): su contenido ya estaba en `bus-dbus-archive-privado`
  y su único commit propio está reescrito en `main` (`eb39b85`).
- Las skills genéricas de terceros no se versionan en el repo público.
