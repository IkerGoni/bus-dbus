# AGENTS.md — `@dbus/mobile` (lane `mobile`, CONGELADO)

> **Estado: CONGELADO por [ADR 009](../../docs/03-architecture/adrs/009-android-nativo-mvp.md).** Si este archivo contradice al [`AGENTS.md`](../../AGENTS.md) raíz, manda el `AGENTS.md` raíz.

## Reglas

- **No arreglar, modificar ni borrar** `apps/mobile/**` sin acuerdo explícito del propietario.
- Este paquete permanece en el repositorio solo por trazabilidad histórica de la fase PWA (ver [`KNOWN_ISSUES.md`](KNOWN_ISSUES.md)).
- Está excluido deliberadamente de `pnpm verify`, `pnpm lint`, `pnpm typecheck` y de la CI requerida en GitHub Actions.
- Si en algún momento se reactiva con acuerdo explícito, respetar la frontera de lane: no editar fuera de `apps/mobile/**` salvo cambios aditivos coordinados en `packages/core/**` o `packages/contracts/**`.
