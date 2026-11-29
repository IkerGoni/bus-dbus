# Estado — bus-dbus

Actualizado: 2026-11-29 · Última sesión: audit del repo y limpieza para que sirva de escaparate público

## Objetivo actual

`Badator!` **`1.2.0` (`versionCode 3`)** está en la prueba cerrada (`alpha`) de
Google Play, con el modo de aviso **Alarma** y el rediseño visual v4. Las pistas
`beta` y `production` están vacías. GitHub Releases sigue en `v1.1.0`. El bot de
Telegram funciona y está verificado, pero no tiene despliegue público.

Histórico de sesiones anteriores: `git log` y
[`docs/auditoria/2026-11-estado-publicacion.md`](docs/auditoria/2026-11-estado-publicacion.md).

## Hecho en esta sesión

- Audit: `pnpm run verify:offline` 107/107, `check-identity.mjs` 0/0, CI de `main` en verde.
  Las vitals de Play del 21 al 28 de noviembre tienen 0 filas (todavía no hay uso medible).
- `.gitignore`: se ignoran las skills de agentes de terceros y solo se versionan las propias (`compose-motion`).
- Retirado el worktree huérfano de Kilo, cuyo commit ya estaba en `main`.
- `AGENTS.md` y `SPRINTS.md` alineados con la realidad: el bot no tiene despliegue público, ya no hay un prompt de sprint vigente y se añade la fila de v1.2.0.

## Pendiente

1. Actualizar [`docs/auditoria/2026-11-sprint5-remediacion.md`](docs/auditoria/2026-11-sprint5-remediacion.md):
   17 de sus 18 filas siguen marcadas como «pendiente», aunque varios arreglos ya
   están en el código (p. ej. A5-08, A5-09 y A5-18). Hay que comprobarlos uno a uno con evidencia.
2. Prueba cerrada: 12 testers durante 14 días en `alpha`, la revisión del euskera de la ficha
   y la comprobación en un dispositivo real de las políticas de privacidad y del modo alarma.
3. Decisiones de Iker: el draft vacío en `internal` (Play), el bundle pre-purga
   que está fuera del repo (contiene datos personales) y si se publica `v1.2.0` en GitHub Releases.

## Decisiones tomadas

- El repositorio público solo contiene el historial purgado; el anterior se
  conserva como `bus-dbus-archive-privado` (privado, nunca público).
- Las subidas a Play se hacen con `tools/play-store/10-release-gplay.mjs` y
  necesitan autorización explícita para cada versión.
- Las skills genéricas de terceros no se versionan en el repo público.
