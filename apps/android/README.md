# apps/android — Bus Donostia (MVP v1)

App Android nativa (Kotlin + Compose). Spec: `docs/07-android-mvp/`,
plan: `docs/07-android-mvp/SPRINTS.md`, decisión: ADR 009. Sprints 0–4 hechos;
`v1.2.0` (`versionCode 3`, avisos con modo alarma) publicada en prueba cerrada
(`alpha`) de Google Play y rediseño visual, UX y motion v4 integrado en `main`.

## Toolchain (macOS, instalado con Homebrew)

```bash
brew install openjdk@17
brew install --cask android-commandlinetools
export JAVA_HOME=/opt/homebrew/opt/openjdk@17
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
export PATH="$JAVA_HOME/bin:$PATH"
sdkmanager "platforms;android-36" "build-tools;36.0.0" "platform-tools"
echo "sdk.dir=$ANDROID_HOME" > local.properties   # no se commitea
```

Emulador: `sdkmanager "emulator" "system-images;android-36;google_apis;arm64-v8a"`
y `avdmanager create avd -n dbus36 -k "system-images;android-36;google_apis;arm64-v8a" -d pixel_7`.

## Toolchain (Linux / servidor RS)

Instala OpenJDK 17 y las **Android Command-Line Tools** en `$HOME/android-sdk` (o `/opt/android-sdk`):

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64   # ajustar según distro Linux
export ANDROID_HOME="$HOME/android-sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
yes | sdkmanager --licenses
sdkmanager "platforms;android-36" "build-tools;36.0.0" "platform-tools"
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > local.properties   # no se commitea
```

## Verificación

```bash
./gradlew check assembleDebug   # lint (MissingTranslation/HardcodedText = error) + tests JVM + APK debug
```

Resultado esperado: **249 tests JVM (debug) / 190 tests JVM (release)**, 0 fallos, 0 errores de lint. CI: `.github/workflows/android.yml`.

## Pruebas en dispositivo físico

Los tests JVM/Robolectric y el emulador cubren la verificación diaria y la CI,
pero conviene validar en un móvil Android real los comportamientos que dependen
del sistema operativo:

- Apertura de las políticas de privacidad (ES/EU/EN) y acciones externas.
- Permisos de notificación, optimizaciones de batería, flujo de notificaciones
  y modo Alarma.
- Rendimiento real y comprobación visual (`adb install`, `adb shell`,
  capturas con `adb exec-out screencap -p`).

Consideraciones al probar por `adb`:

1. **Firma y `applicationId`:** la variante `debug` comparte el mismo
   `applicationId` (`eus.busdonostia.app`) que la compilación distribuida por
   Google Play (Play App Signing). Si el móvil ya tiene instalada la versión de
   Google Play, `adb install` del APK `debug` fallará por conflicto de firma y
   requerirá desinstalar antes la versión de Play (lo que borra los favoritos y
   avisos locales del dispositivo).
2. **Conexión local o inalámbrica:** la configuración concreta de red,
   emparejamiento `adb` o rutas del equipo se mantiene fuera de este
   repositorio público.

## Release firmado (H8)

La clave de subida la crea y custodia Iker (Play App Signing); nunca va al repo.
Gradle la lee de `~/.gradle/gradle.properties`:

```properties
dbus.release.storeFile=/ruta/fuera/del/repo/upload.jks
dbus.release.storePassword=…
dbus.release.keyAlias=…
dbus.release.keyPassword=…
```

o de `DBUS_RELEASE_STORE_FILE`, `DBUS_RELEASE_STORE_PASSWORD`,
`DBUS_RELEASE_KEY_ALIAS` y `DBUS_RELEASE_KEY_PASSWORD`. Sin ellas,
`assembleRelease`/`bundleRelease` fallan con un mensaje que dice qué falta.
Para medir tamaño sin firma: `./gradlew assembleRelease -Pdbus.release.unsigned=true`.
Ojo: con la caché de configuración activa, Gradle guarda esos valores en
`apps/android/.gradle/` (ignorado por git); bórrala si el equipo se comparte.

### Publicación automatizada en Google Play (`gplay`)

El flujo completo para compilar, validar con `gplay preflight` y publicar un
AAB firmado en Google Play está automatizado en
`tools/play-store/10-release-gplay.mjs` (ver guía operativa en
`docs/play-console/gplay-release-automation.md`):

```bash
gplay status --package eus.busdonostia.app --pretty
node tools/play-store/10-release-gplay.mjs --track alpha --status completed --dry-run
node tools/play-store/10-release-gplay.mjs --track alpha --status completed --skip-build
```

La credencial de Service Account vive fuera del repositorio en
`~/.config/gplay/devplayconsole.json` (`600`). No subir AABs, crear releases ni
editar la ficha sin aprobación explícita para la versión concreta.

## Versiones

AGP 8.13.2 · Gradle 8.14.3 · Kotlin 2.2.21 · Compose BOM 2025.12.01 ·
minSdk 26 · targetSdk/compileSdk 36. Se eligió la línea AGP 8 por estabilidad;
migrar a AGP 9 (Kotlin integrado) es tarea aparte.

Fuentes Plus Jakarta Sans y JetBrains Mono: OFL, ver `licenses/`.

## Datos (Sprint 1)

- El asset `catalog.json` **no se commitea**: lo genera `merge<Variant>Catalog` (en `app/build/`) en
  cada build fusionando `packages/contracts/data/dbus-catalog.json` +
  `dbus-stop-coordinates.json` (548 paradas, 514 con coordenadas, 39 líneas,
  127 itinerarios). Para actualizarlo, regenerar con
  `node tools/catalog/build-catalog.mjs`.
- `app/src/main/assets/config.json`: config de la API por defecto (ADR 009). La
  URL de la config remota va en `BuildConfig.REMOTE_CONFIG_URL` (vacía mientras
  no haya hosting estático dedicado; solo HTTPS).
- Paquetes: `domain/` (Kotlin puro, sin imports de Android), `data/api`
  (`DbusClient` → `StopFeed`), `data/config`, `data/catalog`, `data/db` (Room;
  esquema exportado en `app/schemas/`, commitearlo en cada cambio de versión).
- Los tests JVM leen los fixtures reales de `packages/contracts/fixtures/` y el
  catálogo generado (rutas inyectadas por Gradle). La capa Room se prueba con
  Robolectric (SDK 35).
