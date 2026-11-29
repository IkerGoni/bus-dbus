# Semántica canónica de avisos — `@dbus/contracts`

> **Estado:** Contrato vigente para **Badator!** (`apps/android`) y `@dbus/core`. El bot de Telegram (`@dbus/bot`) fue **archivado** el 2026-11-29 ([ADR 010](../../docs/03-architecture/adrs/010-archivo-bot-telegram.md), tag `archive/bot-2026-11-29`); las referencias a él describen la implementación de referencia original y siguen siendo la especificación de paridad. La PWA (`apps/mobile`) fue **archivada** el 2026-11-29 ([ADR 011](../../docs/03-architecture/adrs/011-archivo-pwa.md), tag `archive/pwa-2026-11-29`).

Este documento fija las invariantes funcionales de los avisos puntuales de llegada. Cualquier cambio debe ser respaldado por casos en [`fixtures/domain-cases.json`](fixtures/domain-cases.json) y tests de paridad en `packages/core` y Android.

---

## 1. Naturaleza y deduplicación

- **Aviso puntual (one-shot):** un aviso vigila una combinación de parada y línea y se consume tras disparar una notificación al usuario. No existen avisos recurrentes ni posposición en `v1.2.0`.
- **Clave de deduplicación:**
  - **Bot (`apps/bot`, PostgreSQL):** `(chat_id, stop_id, line_id)` con índice único parcial `uq_alerts_dedup` sobre `WHERE active`; un intento duplicado lanza `DuplicateAlertError`.
  - **Android (`apps/android`, Room):** `(stopId, lineId)`; al editar o crear sobre un par existente se actualiza la regla.

---

## 2. Identidad de línea y resolución de alias

- **Código público oficial como única clave de usuario:** siempre se guarda y muestra el código público (`"28"`, `"5"`, `"B4"`, `"B9"`).
- **Normalización (`normalizeLine`):** recorta espacios, pasa a mayúsculas, elimina un prefijo `"L"` inicial y ceros a la izquierda tras prefijo alfabético opcional (`"L28"`, `"028"` → `"28"`; `"b09"` → `"B9"`).
- **Alias interno (ejemplo `28` ↔ `32`):** Dbus publica la línea `"28"` con id interno `"32"`, mientras que también existe la línea pública `"32"`.
  - En búsquedas y resolución sin parada gana siempre el código público (`lineByCode` / `getLineByCode`).
  - En contexto de parada (`toPublicLineId(catalog, lineId, stopId)`), si el código coincide con una línea que pasa por la parada gana esa línea pública; si no, se resuelve el alias interno dentro de las líneas de esa parada.
  - En Android, `AlertRule.lineId` entra ya resuelto al código público y `findMatchingArrival` compara exclusivamente códigos públicos para que la línea pública `"32"` nunca dispare un aviso de la `"28"` (ver diferencia documentada en `Arrivals.kt` y `02-domain-contracts.md`).
- **Prohibición de códigos opacos en UI (Android):** ni UI ni notificaciones muestran `stopId` ni IDs internos de línea/itinerario.

---

## 3. Ventana temporal, preferencia GPS y filtro de destino

- **Resolución en minutos enteros:** la API de Dbus devuelve `minutos` enteros. Nunca se muestran segundos al usuario.
  - En `@dbus/contracts` (`AlertSpecSchema`) y el bot: `minutesAhead` en `1..60`.
  - En Android (`AlertsConfig` en `assets/config.json`): `minMinutesAhead = 1`, `maxMinutesAhead = 30`, `triggerBufferSec = 0`.
  - En Android, los minutos restantes frente al reloj se calculan con `remainingMinutes(arrival, nowMs)` sin subir el contador si el reloj va atrasado (`elapsedMin = max(0, (nowMs - fetchedAtMs) / 60_000)`).
- **Preferencia estricta de GPS (`tipo === 1`):**
  - Solo `tipo === 1` equivale a estimación en tiempo real (`realtime: true` / `ArrivalSource.LIVE`).
  - Cualquier otro valor (`2`, `0` observado el 2026-11-22, u otros) se interpreta como horario programado (`realtime: false` / `ArrivalSource.SCHEDULED`). Ningún test asume un conjunto cerrado de valores no-GPS.
  - Si existen candidatas válidas dentro de la ventana (`0 <= minutes <= minutesAhead`), el grupo `LIVE` tiene prioridad absoluta sobre `SCHEDULED`, y dentro del grupo elegido se escoge la de menor número de minutos.
- **Filtro de destino (`destinationsMatch`):**
  - Igualdad exacta tras normalizar: `trim()`, minúsculas, colapsar espacios múltiples a uno y quitar espacios alrededor de `-` y `/` (p. ej. `"Buenavista - Altza"` equivale a `"  BUENAVISTA-ALTZA "`).
  - **Prohibido usar contención de subcadenas (`includes`/`contains`):** un destino corto como `"Altza"` no debe casar con `"Buenavista - Altza"` (regresión corregida en A5-02 y cubierta en `core.test.ts` + `domain-cases.json`).
  - Si no hay destino fijado o vale `UNKNOWN_DESTINATION` (`"Servicio programado"`), no se filtra por destino.

---

## 4. Caducidad, resiliencia y entrega

- **Caducidad máxima común:** **7 días** desde su creación (`MAX_ALERT_AGE_MS` en `apps/bot/src/alerts.ts`; `AlertsConfig.expirationDays = 7` en `apps/android`).
- **Garantías del scheduler del bot (`apps/bot/src/alerts.ts`):**
  - Ejecución periódica cada minuto (`node-cron`) protegida por guard de reentrada (`checking`).
  - Agrupación de avisos por `stopId` para no duplicar llamadas a Dbus.
  - Aislamiento de fallos por aviso: un chat bloqueado incrementa `sendFailures` y se desactiva al alcanzar `MAX_SEND_FAILURES = 3` sin afectar al resto de avisos.
- **Garantías del motor Android (`apps/android` `v1.2.0`):**
  - Sondeo adaptativo en 4 escalones gobernados por `assets/config.json` (`PollingConfig.adaptiveTiers`: `>=31 min → 600 s`, `15..30 min → 240 s`, `8..14 min → 60 s`, `<=7 min → 30 s`; sin datos/sin servicio/error: `baseBackgroundSec * noServiceOrErrorMultiplier = 60 s`).
  - Tope de vigilancia continua sin llegadas de la línea: `AlertsConfig.maxWatchHours = 3` (A5-09), notificando y retirando el aviso para evitar sondear indefinidamente líneas fuera de servicio.
  - Apagado por corte prolongado sin servicio/errores: `PollingConfig.noServiceStopMin = 60` min.
  - Un aviso disparado solo se borra si `canNotify` es verdadero (permiso de notificaciones concedido y canal activo/no bloqueado).
  - Dos modos de entrega (`AlertMode`): `NOTIFICATION` (canal estándar) y `ALARM` (canal `dbus_arrivals_alarm` con `AudioAttributes.USAGE_ALARM`, `FLAG_INSISTENT` y silenciado automático a los `alarmTimeoutSec = 60` s).

---

## 5. Fixtures reales y verificación cruzada

Las respuestas reales capturadas sin editar viven en [`fixtures/`](fixtures/README.md) y cubren los estados y casos críticos de la API (`DATOS`, `SIN_SERVICIO` con y sin `avisos`, `NO DESC`, alias `28↔32`, mezcla `tipo=0`/`tipo=1`/`tipo=2` y múltiples llegadas):

- `tiemposParada-1.json` · `tiemposParada-50-datos.json` · `tiemposParada-340-datos-avisos.json`
- `tiemposParada-1-sin-servicio.json` · `tiemposParada-566-sin-servicio.json`
- `tiemposParada-99999-no-desc.json` · `tiemposParada-2-datos-tipo0.json`
- `domain-cases.json` (casos compartidos verificados por `packages/core/tests/parity.test.ts` y `apps/android/.../DomainParityTest.kt`).

Regla de verificación offline:

```bash
pnpm --filter @dbus/contracts test
pnpm --filter @dbus/core test
```
