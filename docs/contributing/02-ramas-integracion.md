# Ramas, worktrees e integración

## Ramas

- Nombre `<tipo>/<area>-<descripcion>` en minúsculas ASCII con guiones:
  `fix/bot-lock-eperm`, `android/sprint-7`, `docs/politica-git`.
- Sin IDs de sesión ni nombres de agente en ramas que se integren en
  `main`. Los worktrees internos de las herramientas (pools de agentes)
  quedan fuera.
- No renombrar ramas activas ni ajenas.

## Trabajo con varios agentes

1. Una rama (o worktree) por tarea.
2. Respetar los lanes de `AGENTS.md`; `packages/**` solo de forma aditiva y
   coordinada.
3. Nunca dos agentes editando el mismo fichero a la vez.
4. Antes de mutar: comprobar directorio, rama, base y `git status`.
5. Nunca `stash`, `reset` o `restore` para quitar de en medio trabajo ajeno.

Worktrees: `git worktree add ../bus-dbus-<tarea> -b <rama> main`. Tras
integrar, `git worktree remove <ruta>` solo si está limpio; `--force` nunca
sin confirmación.

## Integración en `main`

Se integra en local y se publica con `push` (el repo es público en GitHub; se
integra en local y se publica tras auditoría de identidad y secretos). El método se elige por cambio:

| Situación | Método |
|---|---|
| Rama con varios commits con sentido propio (sprint, auditoría) | `git merge --no-ff` con mensaje `merge: <desc> (<rama>)` |
| Rama pequeña o con commits WIP | squash; el commit resultante sigue `01-commits.md` |
| Cambio aislado de uno o dos commits | commit directo en `main` |

- Sin `rebase` sobre ramas compartidas ni ya publicadas.
- Antes de integrar: diff completo contra la base, sin secretos, datos
  personales ni binarios no previstos, y la verificación de `AGENTS.md` del
  área en verde.
- Si algún día se usan PRs: título con formato de `01-commits.md`; cuerpo
  con Objetivo, Cambios, Validación (comandos ejecutados), Riesgos y método
  de integración.

## CI y automatización

- `ci.yml`: `pnpm install --frozen-lockfile`, lint, typecheck, guard de
  identidad pública (`tools/repo/check-identity.mjs`), tests unitarios de
  `packages/**` y `build:ci`.
- `integration.yml` (manual): tests de integración contra la API real de
  Dbus, con una sonda previa. Si falla la sonda, Dbus no responde desde el
  runner; si falla el paso de tests, es una regresión. Desde los runners de
  GitHub la API no es alcanzable (timeout de TCP), así que la integración de
  cada cambio se verifica en local por proxy ES (`dbus-integration-daily.sh
  --no-issue`) o con `pnpm --filter @dbus/core exec vitest run --config
  vitest.live.config.ts`; si Dbus cae, se dice, no se silencia.
- Integración diaria (fuera de GitHub): un timer del servidor de desarrollo
  ejecuta cada mañana la sonda y estos mismos tests contra `origin/main`,
  saliendo por un proxy ES. Si falla, abre o comenta el issue
  «Integración Dbus diaria en rojo» (distingue Dbus caído de regresión) y lo
  cierra al volver a verde.
- `android.yml`: `./gradlew check assembleDebug` con filtro de rutas.
- El bot de Telegram (ADR 010) y la PWA (ADR 011) están archivados y fuera
  del workspace y de la CI.
- Sin commitlint ni hooks de mensaje por ahora: la revisión es manual. Si
  aparecen errores recurrentes, evaluar un chequeo opcional y probado; no
  instalar hooks ni cambiar `core.hooksPath` sin acuerdo.
