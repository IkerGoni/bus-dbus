# AGENTS.md — `Badator!` (`apps/android`, lane `android`)

> Propiedad del lane `android`. Si este archivo contradice al [`AGENTS.md`](../../AGENTS.md) raíz, manda el `AGENTS.md` raíz.

## Frontera del lane

- No editar archivos fuera de `apps/android/**` salvo cambios **aditivos** en `packages/contracts/**` (`design-tokens.json`, `fixtures/**`).
- Gradle vive **fuera** del workspace pnpm. No tocar `apps/mobile/**` (congelado por ADR 009). El bot de Telegram fue archivado (ADR 010).

## Reglas operativas

1. **Arquitectura (ADR 009):** Kotlin + Jetpack Compose + Material 3, sin SDK de mapas, sin Firebase/FCM y sin servidor propio. Único remoto propio opcional: `config.json` estático (`BuildConfig.REMOTE_CONFIG_URL`), nunca bloqueante al arranque. HTTP cleartext limitado a `app.dbus.eus`.
2. **Tokens y configuración en 3 niveles (`AGENTS.md` raíz):**
   - Nivel 1 (`assets/config.json`): parámetros operativos de sondeo, frescura, avisos, geo y límites UI.
   - Nivel 2 (`packages/contracts/design-tokens.json` → `DesignTokens` / `MotionTokens` generados en build): prohibido `tween(...)`, `delay(...)`, escalas, espaciados o radios estándar inline.
   - Nivel 3: solo identidades (`0`, `1`, `0f`, `1f`), micro-ajustes ópticos locales (`1.dp`, `2.dp`) y constantes de protocolo Dbus.
3. **UX sin códigos opacos:** nunca renderizar `stopId`, `StopCodePill`, números de poste ni IDs internos de línea/itinerario (`32` para `28`) en UI o notificaciones.
4. **Pureza KMP y rendimiento:** prohibido `java.time.*`, `java.util.Locale`, `java.text.*` o `String.format()` en `domain/`. Cero I/O en Main Thread, animar en `graphicsLayer`/`offset`, `key` + `contentType` en `LazyColumn`, respetar `LocalReducedMotion` y `!LocalInspectionMode.current`.
5. **Paridad y catálogo:** textos sincronizados en `values/` (`es`), `values-eu/` (`eu`) y `values-en/` (`en`) (`StringsParityTest`). El catálogo en `app/build/` se genera en build desde `packages/contracts/data/*.json` y no se edita a mano.
6. **Verificación y publicación:** `./gradlew check assembleDebug` (lint + 191 tests debug / 179 release + APK debug). Prohibido subir AABs, crear releases o tocar Play Store (`gplay` / `tools/play-store/10-release-gplay.mjs`) sin orden explícita del propietario. Nunca leer ni commitear keystores, `local.properties` ni `~/.config/gplay/devplayconsole.json`.
