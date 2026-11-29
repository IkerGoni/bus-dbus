# AGENTS.md — bus-dbus

Fuente de verdad del proyecto. Si este archivo contradice a un doc antiguo,
manda aquí. `README.md` = visión y uso; `ESTADO.md` = estado de sesión;
`docs/README.md` = índice de docs (qué mirar para cada cosa);
`docs/07-android-mvp/` = spec del MVP Android (ADR 009);
`docs/03-architecture/` = ADRs (001–008 históricos; 009 vigente; 010 archiva
el bot de Telegram; 011 archiva la PWA); `docs/04-planning/`, `docs/05-ui/`
y `docs/plan/` = histórico de la PWA y del split.

## Qué hay hoy

- **App Android** (`apps/android/`): el producto publicado. Sprints 0–6 hechos;
  publicación en prueba cerrada (`alpha`) en Google Play (`v1.2.0`,
  `versionCode 3`, avisos con modo alarma) y automatización de releases con
  `gplay`. MVP v1 nativo (`Badator!`), Kotlin + Compose, Gradle fuera de pnpm.
  Spec en `docs/07-android-mvp/`, plan en `docs/07-android-mvp/SPRINTS.md`
  (prompts ya ejecutados en `docs/07-android-mvp/prompts/`), decisión en ADR 009.
- **Shared** (`packages/core/`, `packages/contracts/`): dominio, contratos y
  **datos** (`@dbus/core`, `@dbus/contracts`). El catálogo único de
  descubrimiento vive en `packages/contracts/data/` (cierra H17/P12). La
  superficie de `@dbus/core` está congelada en `packages/core/API.md`
  (aditiva) y la semántica de avisos en
  `packages/contracts/alert-semantics.md`. Herramientas del catálogo en
  `tools/catalog/`.
- **Productos archivados** (no revivir sin acuerdo explícito de Iker):
  - **PWA** (`apps/mobile/`, `@dbus/mobile`): archivada por ADR 011. Código
    en el tag `archive/pwa-2026-11-29`.
  - **Bot de Telegram** (`apps/bot/`, `@dbus/bot`): archivado por ADR 010.
    Código en el tag `archive/bot-2026-11-29`.
- Monorepo pnpm (`pnpm-workspace.yaml`), Node >= 22. Hoy los únicos paquetes
  TypeScript son `packages/contracts` y `packages/core`; `apps/android` usa
  Gradle y vive fuera de pnpm.

**Convención de lanes:** `apps/android/**` es propiedad del lane android;
`packages/**` es compartido y solo se modifica de forma aditiva. No tocar el
lane ajeno salvo acuerdo explícito.

## Reglas de datos y dominio (no negociables; aplican a Android y a `packages/**`)

Son las reglas 1, 2, 5, 6 y 7 del antiguo bloque «Reglas del bot», que
sobreviven al archivo del bot (ADR 010). Las reglas 3 (`BOT_TOKEN`), 4
(instancia única), 8 (UX de descubrimiento de Telegram) y 9 (reinicio del
bot) desaparecieron con él; están en el tag `archive/bot-2026-11-29`.

1. **Datos reales únicamente.** Fuente:
   `http://app.dbus.eus/SSIIMovilWSv2/ws/cons` (JSON, HTTP, sin auth).
   Prohibido mock/fallback en producción. Si no hay datos, se dice. Los feeds
   `.pb` de `opendata.euskadi.eus` dan 403: no revivirlos.
2. **Llegadas siempre en vivo.** `packages/contracts/data/dbus-catalog.json` es
   solo índice de descubrimiento (nombre/código/destino), nunca fuente de
   horarios. Regenerar con `node tools/catalog/build-catalog.mjs`; no editar a
   mano; commitear el JSON resultante. Lo mismo para
   `dbus-stop-coordinates.json` (`build-stop-coordinates.mjs`, Overpass).
3. **Identidad de línea.** Manda el código público (`28`); el id interno
   (`32`) es alias de entrada. `32` también es línea pública: en búsquedas
   gana la pública. Aceptar líneas alfanuméricas (`B4`, `B9`).
4. **Favoritos.** Parada completa (`line_id=''`), parada+línea y línea
   favorita. Dedup por `(parada, línea)`.
5. **Avisos.** Dedup por `(parada, línea)`, caducidad a 7 días, preferencia
   GPS (`tipo=1`), filtro de destino y guard de reentrada del scheduler. No
   quitar estas garantías. GPS es solo `tipo=1`; cualquier otro valor (`2`, y
   `0` visto el 2026-11-22) es horario. Ningún test asume un conjunto cerrado
   de valores de `tipo`. Semántica congelada en
   `packages/contracts/alert-semantics.md`.
6. **`packages/**` solo aditivo.** La superficie de `@dbus/core` está
   congelada en `packages/core/API.md`; cualquier añadido se documenta ahí y
   lleva test de paridad con Android (`packages/contracts/fixtures/`).

## Reglas de la app Android

Además de las reglas de datos y dominio anteriores:

- Sin SDK de mapas, sin Firebase/FCM y sin servidor propio. Único elemento
  remoto nuestro permitido: un `config.json` estático opcional con copia
  empaquetada (ADR 009); la app nunca depende de él para arrancar.
- Cleartext HTTP solo para `app.dbus.eus` (network security config).
- Nunca mostrar segundos: la API da `minutos` enteros.
- El catálogo empaquetado se genera en build desde
  `packages/contracts/data/*.json`; no se edita.
- Textos en `res/values*/strings*.xml`: `es` (`values/`), `eu`
  (`values-eu/`) y `en` (`values-en/`) con las mismas claves (`StringsParityTest`).

## Verificación

```bash
pnpm run verify            # lint + typecheck + guard de identidad + 54 tests de packages/**
pnpm run verify:offline    # idéntico hoy: ninguno de los 54 tests usa red
```

Android (toolchain en `apps/android/README.md`):

```bash
cd apps/android && ./gradlew check assembleDebug   # lint + 191 (debug) / 179 (release) JVM por variante + APK debug
```

No cubre Android (se verifica con `gradlew`). Los
tests de integración (`packages/core/tests/integration.test.ts`) usan la API real y no entran en `pnpm test`: se lanzan aparte con `pnpm --filter @dbus/core exec vitest run --config vitest.live.config.ts` (local, vía proxy ES, o `integration.yml` a mano). Si Dbus está caído, decirlo, no
silenciarlo. No dar nada por bueno sin ejecutar la verificación.

En RS, `/tmp` está montado `noexec`: Room (sqlite-jdbc) y Robolectric extraen
sus `.so` ahí y `./gradlew check` falla con `failed to map segment`. Exportar
`TMPDIR` **no basta** (los workers de test lo ignoran). Hace falta un init
script de Gradle fuera del repo que fije `java.io.tmpdir` en las tareas `Test`,
pasado con `-I <ruta>/tmpdir.init.gradle`:

```groovy
// <ruta-fuera-del-repo>/tmpdir.init.gradle
allprojects {
  tasks.withType(Test).configureEach {
    jvmArgs "-Djava.io.tmpdir=$TMPDIR_EJECUTABLE" // p. ej. un dir del disco real, no /tmp
  }
}
```

Junto con `GRADLE_OPTS="-Djava.io.tmpdir=<dir-ejecutable>"` (KSP corre en el
daemon JVM) y `ANDROID_HOME=/opt/android-sdk`, `JAVA_HOME=/usr/lib/jvm/java-17-temurin`
(el `java` por defecto es 21).

## Catálogo y `tools/catalog/`

- `packages/contracts/data/dbus-catalog.json` (548 paradas, 39 líneas, 127
  itinerarios) y `dbus-stop-coordinates.json` (514 con coordenadas) son la
  única fuente de descubrimiento del repo. Se regeneran, no se editan:
  `node tools/catalog/build-catalog.mjs` y `node tools/catalog/build-stop-coordinates.mjs`.
- Refresco semanal: `tools/catalog/refresh-catalog-weekly.sh` (cron en RS,
  plantilla launchd en `tools/catalog/com.dbus.catalog-weekly.plist`). Hace
  commit con prefijo `chore(catalogo):` y no requiere reiniciar nada.
- Android los fusiona en `assets/catalog.json` en cada build (`merge<Variant>Catalog`).

## Despliegue

No hay despliegue de servidor: el bot de Telegram está archivado (ADR 010) y
la app Android se distribuye por Google Play. Lo único que se «despliega» es
el catálogo semanal (`tools/catalog/refresh-catalog-weekly.sh`, commit
automático) y los AAB de Android, que solo suben con orden explícita (abajo).

### Publicación Android en Google Play (`gplay`)

- La credencial de Service Account de Google Play vive fuera del repo en
  `~/.config/gplay/devplayconsole.json` (permisos `600`), configurada en el
  perfil `default` de `gplay` (`~/.gplay/config.json`). **Nunca** abrir,
  imprimir ni commitear la clave (`devplayconsole*.json` está en `.gitignore`).
- Consultas de solo lectura permitidas: `gplay apps list` y
  `gplay status --package eus.busdonostia.app --pretty`.
- **Prohibido** subir AABs, crear releases, publicar en ningún canal
  (`internal`, `alpha`, `beta`, `production`) o editar la ficha de Play Store
  sin orden explícita del usuario para esa versión concreta.
- Cuando se autorice una versión: subir `versionCode`/`versionName` en
  `apps/android/app/build.gradle.kts`, preparar las notas en
  `build/outputs/play-store/release-notes-<versionName>.json` y ejecutar
  `node tools/play-store/10-release-gplay.mjs --track <alpha|internal|...> [--dry-run] [--skip-build] [--notes <ruta>]`.
  Guía completa en `docs/play-console/gplay-release-automation.md`.

## Convenciones

- Textos de la app en español, euskera e inglés (`values/`, `values-eu/`,
  `values-en/`), siempre desde recursos; nada hardcodeado en Compose.
- Preferir funciones puras testeables antes que lógica dentro de handlers,
  ViewModels o composables.
- No persistir ubicación del usuario: solo efímera en memoria.
- Tests nuevos: Android en `apps/android/app/src/test/`; dominio compartido
  en `packages/core/tests/`; fixtures de paridad en
  `packages/contracts/fixtures/`.

## Git

Antes de la primera operación Git que cambie algo en la sesión (commit,
ramas/worktrees, merge, push, `restore`, `reset`, `fetch --prune`), leer
`docs/contributing/README.md` y el doc que enrute. Las consultas y el
`fetch` normal no lo requieren. Resumen: Conventional Commits en español,
sin sprint/versión en el asunto; merges `merge: <desc> (<rama>)`;
`Co-authored-by` solo si es veraz. La política no concede permisos.

### Repositorio público — auditoría obligatoria antes de `git push`

Este repositorio es **público**. Queda **terminantemente prohibido** ejecutar
`git push` sin verificar antes:

1. `node tools/repo/check-identity.mjs` en verde (`0` correos no aprobados y
   `0` rutas locales en el árbol versionado y en `HEAD`).
2. Revisión de `git diff --stat origin/main..HEAD` y comprobación de que no hay
   secretos ni datos sensibles en los cambios: cero tokens de terceros
   (`BOT_TOKEN`, APIs), claves
   JSON de Service Account (`private_key`, `gserviceaccount.com`), keystores
   (`*.jks`, `*.keystore`), contraseñas, IDs privados de cuenta/proyecto de
   Google Cloud o Play, archivos `.env` reales ni binarios firmados
   (`*.apk`, `*.aab`).
3. Si un secreto llegó a un commit local sin publicar, rehacer el commit antes
   del push; si ya llegó al remoto, rotar la credencial de inmediato y aplicar
   `docs/contributing/03-seguridad.md`.

## Documentación

- `docs/README.md` es el índice: actualizarlo al añadir, retirar o archivar
  un doc.
- Un doc histórico no se reescribe: lleva arriba «Histórico: ver …» con el doc
  vigente. Los prompts ya ejecutados (`docs/07-android-mvp/prompts/SPRINT-N.md`)
  se conservan tal cual.


ANEXO HASTA FIN DE SPRINT 8:


## 1. Política de Configuración y Tokens (Modelo en 3 Niveles)

### Nivel 1 · Parámetros Operativos (`assets/config.json` — Runtime + Remoto)
Queda **prohibido** escribir inline en código Kotlin valores operativos de red, tiempos o negocio:
- Intervalos de sondeo (`pollDelayMs`, escalones adaptativos), periodo de `Ticker`, polling visible.
- Umbrales de frescura (`FRESH`, `STALE`, `EXPIRED`) y tamaño de historial de `LiveFeeds`.
- Reglas de avisos (`triggerBufferSec`, `expirationDays`, rangos de `minutesAhead`, tope de badge `9+`). Los avisos son exclusivamente de un solo uso (decisión 2026-11-29).
- Timeouts HTTP, caché remota, velocidad de caminata (`walkingSpeedKmh`) y límites de ítems en `HomeScreen`.

**Regla de inyección:** `domain/` nunca accede a `assets/` ni `Context`. Las funciones puras reciben sub-objetos tipados (`PollingConfig`, `FreshnessConfig`, `AlertsConfig`) con validación defensiva en `ConfigRepository`.

### Nivel 2 · Animaciones y Tokens Visuales (`MotionTokens` / `DesignTokens` — Compile-Time)
Queda **prohibido** declarar inline duraciones (`tween(200)`), fracciones de desplazamiento, escalas (`0.97f`), ángulos (`72f`), constantes de *spring*, parámetros de *stagger*, opacidades de pulso o espaciados/radios estándar.
- Todos estos valores se consumen desde `MotionTokens` y `DesignTokens` (inicialmente en `ui/theme/` y a partir de v1.1 generados en *build-time* desde `packages/contracts/design-tokens.json`).
- **No crear parsers JSON en runtime para estilos o animaciones** (protege tiempo de arranque, R8 inlining y `@Preview`).

### Nivel 3 · Excepciones Permitidas Inline
- Identidades matemáticas (`0`, `1`, `0f`, `1f`), índices de listas.
- Micro-ajustes ópticos locales irrepetibles (`1.dp` hairline, `2.dp` ajuste óptico de fuente).
- Constantes de protocolo inmutables de la API Dbus (`tipo == 1.0`, `"DATOS"`, `"SIN_SERVICIO"`).

### Regla "Boy Scout" Acotada (Anti-Explosión de Diffs)
- Si encuentras valores inline de Nivel 1 o Nivel 2 **dentro de los archivos que estás modificando para tu tarea actual**, extráelos a `config.json` o `MotionTokens`/`DesignTokens` y añade/actualiza el test correspondiente.
- **No hagas barridos globales** en archivos no relacionados con tu tarea actual salvo que la tarea sea explícitamente un ticket de auditoría/refactorización.

---

## 2. Regla UX Obligatoria: Cero Códigos Internos o Numéricos Opacos en UI

La interfaz está diseñada para personas en la calle, nunca para exponer claves de base de datos ni de API:
1. **Nunca mostrar códigos de parada (`stopId`) en UI:** No renderizar `stopId`, `StopCodePill` ni números de poste en tarjetas, filas de lista, timelines, cabeceras, banners, notificaciones o placeholders de búsqueda. Identificar siempre las paradas por su **nombre legible**, sus **líneas**, su **distancia a pie** o su **sentido/destino** (en caso de nombres homónimos).
   - *Uso interno intacto:* `stopId` permanece únicamente en capa interna (`Room`, `DbusClient`, `LazyColumn` `key`, `sharedElement` `key`, rutas y deep links `dbus://stop/{stopId}`). En búsqueda puede aceptarse coincidencia silenciosa en segundo plano sin mostrar el número al usuario.
2. **Nunca mostrar IDs internos de línea ni de itinerario:** Prohibido renderizar el ID interno de Dbus (ej. `32` para la línea pública `28`), IDs técnicos de sentido/itinerario o identificadores numéricos no reconocibles en la calle. Mostrar **exclusivamente el código público oficial** (`28`, `5`, `B4`, `B9`) en `LineBadge` y el **destino legible**.

---

## 3. Reglas de Rendimiento y Preparación KMP (iOS)

1. **Cero I/O en Main Thread:** Nunca leer `assets/`, `filesDir` ni Room en el hilo principal.
2. **Aislar el `Ticker` de 30 s:** No pasar `nowMs` a pantallas completas; usar `distinctUntilChanged()` en ViewModel o lambdas hacia composables hoja.
3. **Animaciones en fase de dibujo:** Leer estados animados dentro de `Modifier.graphicsLayer { ... }` o `Modifier.offset { ... }`, nunca disparando recomposición de filas de `LazyColumn`.
4. **Estabilidad de listas:** Todo `items(...)` en `LazyColumn` debe declarar `key` estable y `contentType`.
5. **Accesibilidad y Robolectric:** Toda animación respeta `LocalReducedMotion` (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`). Cualquier `rememberInfiniteTransition` debe condicionarse a `!reducedMotion && !LocalInspectionMode.current` para no bloquear `waitForIdle()` en tests.
6. **Pureza KMP en `domain/`:** Prohibido añadir nuevos imports `java.time.*`, `java.util.Locale`, `java.text.*` o `String.format()` dentro de `domain/`. Usar `Long` (epoch ms UTC) o `kotlinx.datetime` y formatear cadenas únicamente en `ui/`.

---

## 4. Checklist Obligatorio Antes de Entregar PR / Commit
- [ ] Ningún `tween(número)`, `delay(número)` ni constante operativa inline introducida en el diff.
- [ ] Ningún `stopId`, `StopCodePill`, ID interno de línea ni código técnico visible en la UI o notificaciones.
- [ ] Ningún texto o `contentDescription` hardcodeado (`HardcodedText = ERROR` + paridad `values/`, `values-eu/` y `values-en/`).
- [ ] Ningún import `java.time.*` o Android en `domain/`.
- [ ] `./gradlew check assembleDebug` ejecutado y en verde (incluyendo lint y todos los tests JVM/Robolectric).
- [ ] Antes de `git push` (repo público): `node tools/repo/check-identity.mjs` en verde y `0` secretos, credenciales, rutas locales ni correos no aprobados en el diff.