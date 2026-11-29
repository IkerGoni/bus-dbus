# ADR 011: Archivo de la PWA (`apps/mobile`)

- **Estado:** Aceptado (2026-11-29, decisión de Iker)
- **Sustituye en la práctica a:** los ADR 001–008 (frontend, PWA offline, push,
  estado, hosting) y los ADR 005–008 en lo que tengan de PWA
- **Relacionados:** [ADR 009](009-android-nativo-mvp.md) (Android nativo como
  producto; congeló la PWA), [ADR 010](010-archivo-bot-telegram.md) (misma
  decisión para el bot de Telegram, mismo patrón)

## Contexto

La PWA (`apps/mobile`, paquete `@dbus/mobile`, SvelteKit + Tailwind 4) fue el
primer cliente del proyecto. El ADR 009 la **congeló** al decidir Android
nativo como producto: su build llevaba roto desde el Sprint 3 (B8, 28 errores
de `tsc` y 202 de biome preexistentes), no se publicaba y no tenía usuarios.
Aun así seguía en el workspace pnpm: arrastraba ~140 paquetes al lockfile
(vite-plugin-pwa, workbox, svelte, tailwind), entraba en `typecheck:all` y
`lint:all`, y ocupaba un lane en `AGENTS.md`.

## Decisión

**Archivar la PWA**, no borrarla de la historia, con el mismo patrón que el
bot (ADR 010):

- **Tag de resurrección:** `archive/pwa-2026-11-29` (último `main` con la PWA
  completa, commit `531432f`). Incluye el árbol íntegro de `apps/mobile/`,
  `KNOWN_ISSUES.md` y los wireframes.
- **Razón:** sin build verde, sin publicación y sin usuarios, la PWA solo
  costaba dependencias y mantenimiento de plumbing. Su conocimiento útil
  (inventario de pantallas, brechas B1–B16) ya vive en
  `docs/07-android-mvp/docs/`.

## Qué se movió y adónde

Nada. La PWA no tenía código reutilizable fuera de sí misma: `packages/**`
y `tools/**` no importan nada de `apps/mobile` (verificado con grep antes
del borrado). Su documentación ya era histórica desde el ADR 009.

**Muere con la PWA** (vive en el tag): componentes Svelte, rutas, stores,
`vite.config`, manifest, service worker, `KNOWN_ISSUES.md`, wireframes de
`docs/05-ui/wireframes/02-mobile-web/`.

## Qué exige esto de los consumidores

- **Workspace pnpm:** `apps/*` deja de aportar paquetes TypeScript; el
  workspace queda con `packages/contracts` y `packages/core`. Scripts raíz
  `dev:mobile` y `build:mobile` retirados; `typecheck` ya no referencia
  `apps/mobile`.
- **`biome.json`:** fuera el ignore de `apps/mobile/public/proto`; se
  conserva la restricción de import `@dbus/mobile` como salvaguarda por si
  alguien la recrea (el mensaje cita el ADR 011).
- **CI:** `ci.yml` no cambiaba con la PWA (ya estaba excluida de la CI
  requerida); `android.yml` tampoco. Ninguna acción necesaria.
- **Docs:** `docs/04-planning/`, `docs/05-ui/` (ya histórico tras el ADR
  010) y `docs/plan/` quedan como registro de la época PWA.

## Docs que se quedan y para qué sirven

La PWA deja un rastro documental útil y se conserva **tal cual**, sin
reescribir:

| Doc | Qué guarda |
|---|---|
| `docs/04-planning/` (hitos, alcance, métricas, stack de la PWA) | El porqué de las decisiones de producto de 2026 |
| `docs/05-ui/` (inventario, PWA, brechas, wireframes) | Las pantallas diseñadas y sus brechas B1–B16; el mapa de migración a Android está en `07-android-mvp/docs/05-migration-from-brechas.md` |
| `docs/plan/` (`repo-split.md`, `ui-audit.md`) | Cómo se repartió el monorepo y la auditoría de UI |
| ADRs 001–008 | Las decisiones técnicas originales, con su banner «Histórico» |

## Cómo resucitar la PWA

1. `git checkout archive/pwa-2026-11-29 -- apps/mobile` (trae el árbol
   completo, incluido `KNOWN_ISSUES.md`).
2. Restaurar el plumbing: `dev:mobile`/`build:mobile` en `package.json`, la
   referencia en `tsconfig.json`, el ignore de `apps/mobile/public/proto` en
   `biome.json`, `pnpm install`.
3. Asumir que el build sigue roto (B8): antes de nada, decidir si se
   arregla (28 errores de `tsc` + 202 de biome) o se actualiza el stack.
4. Como `packages/**` nunca importó de `apps/mobile`, no hay nada que
   reconciliar en el lado compartido.

## Consecuencias

- El lockfile pierde ~140 paquetes (−4466 líneas): solo quedan
  `@dbus/contracts` y `@dbus/core` como paquetes TypeScript.
- `pnpm-workspace.yaml` mantiene `apps/*` por si en el futuro hay otro
  paquete TS bajo `apps/`; hoy solo vive ahí `apps/android` (Gradle, fuera
  de pnpm).
- La app Android es el único producto del repo.
- Los avisos recurrentes **no se reabren** con esta decisión (decisión
  separada de Iker, 2026-11-29).
