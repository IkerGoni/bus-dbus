# AGENTS.md — `@dbus/bot` (lane `bot`)

> Propiedad del lane `bot`. Si este archivo contradice al [`AGENTS.md`](../../AGENTS.md) raíz, manda el `AGENTS.md` raíz.

## Frontera del lane

- No editar archivos fuera de `apps/bot/**` salvo cambios **aditivos** coordinados en `packages/core/**` o `packages/contracts/**` (actualizando `packages/core/API.md`, `packages/contracts/alert-semantics.md` y tests/fixtures en el mismo commit o PR).
- No tocar `apps/android/**` ni `apps/mobile/**` (congelado por ADR 009).

## Reglas operativas

1. **Datos reales únicamente:** fuente `http://app.dbus.eus/SSIIMovilWSv2/ws/cons` (HTTP JSON, sin auth). Prohibido mock/fallback en producción ni revivir feeds `.pb` (403).
2. **Catálogo e índice geográfico:** `data/dbus-catalog.json` y `data/dbus-stop-coordinates.json` son solo descubrimiento; nunca fuente de horarios. Regenerar con `pnpm --filter @dbus/bot run build:catalog` / `build:coordinates` sin editarlos a mano.
3. **Persistencia:** PostgreSQL (`DATABASE_URL`, `postgres` JS puro). Los tests usan `DB_DRIVER=memory` sin abrir conexión de red.
4. **Secretos:** `BOT_TOKEN` y `DATABASE_URL` solo por entorno (nunca en `apps/bot/.env`, logs ni commits). `.env.example` es plantilla. Si un token se expuso en texto plano, rotarlo.
5. **Instancia única:** lock por PID (`single-instance.ts`) y reintento de 409 (`telegram-launch.ts`). Producción con `pnpm run start` desde `apps/bot` (nunca `tsx watch`). Nunca levantar una segunda instancia contra el mismo `BOT_TOKEN`.
6. **Identidad de línea, favoritos y avisos:** manda el código público (`28`); id interno (`32`) solo alias de entrada; GPS solo `tipo=1`; dedup por `(chat, parada, línea)`; caducidad de avisos a 7 días; ubicación en `/ubicacion` efímera en memoria.
7. **Verificación y reinicio en producción:** ejecutar `pnpm --filter @dbus/bot verify` y `pnpm --filter @dbus/bot build`. Todo cambio en `apps/bot/src/**` o `packages/**` consumido por el bot requiere reinicio explícito autorizado en producción (regla 9 del `AGENTS.md` raíz); `git push` no despliega.
