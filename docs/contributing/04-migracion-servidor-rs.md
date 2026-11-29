# Migración y puesta en marcha en servidor Linux (RS)

> **Histórico:** esta guía describe el alta con el bot de Telegram en
> producción (PostgreSQL, `BOT_TOKEN`, systemd), archivado el 2026-11-29
> ([ADR 010](../03-architecture/adrs/010-archivo-bot-telegram.md)). Las
> secciones de Node.js/pnpm, JDK 17, Android SDK y `bootstrap-rs.sh` siguen
> siendo válidas; ignora todo lo relativo a PostgreSQL, `BOT_TOKEN` y arranque
> del bot. Las reglas vigentes están en [`AGENTS.md`](../../AGENTS.md).

Guía operativa para importar `IkerGoni/bus-dbus` en el servidor Linux **RS** y continuar el desarrollo con todas las verificaciones de **bot**, **paquetes compartidos** y **Android** en verde.

> **Importante:** este repositorio es **público**. Nunca copies secretos (`.env`, `BOT_TOKEN`, `DATABASE_URL`, keystores `.jks`, `~/.config/gplay/devplayconsole.json`) dentro del árbol Git ni ejecutes `git push` sin pasar `node tools/repo/check-identity.mjs`.

---

## Arranque rápido (1 comando en RS)

Si el servidor Linux ya tiene `git`, `node >= 22`, `jdk-17` y `curl`/`unzip`, puedes ejecutar todo el alta en local con [`tools/repo/bootstrap-rs.sh`](../../tools/repo/bootstrap-rs.sh):

```bash
git clone https://github.com/IkerGoni/bus-dbus.git
cd bus-dbus
./tools/repo/bootstrap-rs.sh --install-android-sdk --setup-gplay --with-live
```

Banderas disponibles (idempotentes):
- `--install-android-sdk`: descarga Android Command-Line Tools en `$ANDROID_HOME` (`$HOME/android-sdk` por defecto) e instala `platforms;android-36`, `build-tools;36.0.0` y `platform-tools`, generando `apps/android/local.properties`.
- `--setup-gplay`: fija permisos `700`/`600` y autentica el perfil `default` si ya copiaste `~/.config/gplay/devplayconsole.json`.
- `--with-live`: añade `pnpm verify` (tests live contra `app.dbus.eus`) además de `pnpm run verify:offline`.
- `--skip-android`: omite la compilación/verificación Gradle si aún no está instalado JDK 17 / Android SDK.

---

## 1. Clonado e identidad Git

```bash
git clone https://github.com/IkerGoni/bus-dbus.git
cd bus-dbus
git status --short --branch
```

Configura la identidad local con un correo aprobado por [`tools/repo/check-identity.mjs`](../../tools/repo/check-identity.mjs):

```bash
git config user.name "IkerGoni"
git config user.email "8208093+ikergoni@users.noreply.github.com"
```

*(También está aprobado `dev.mail.igoni@gmail.com`; cualquier otro correo o ruta privada en ficheros versionados hará fallar CI y el guard previo al push.)*

---

## 2. Toolchain en Linux (RS)

### 2.1 Node.js y pnpm (`@dbus/contracts`, `@dbus/core`, `@dbus/bot`)

- **Node.js `>= 22`** y **pnpm `11.5.3`** (declarado en `packageManager` de [`package.json`](../../package.json)):

```bash
node -v
corepack enable
corepack prepare pnpm@11.5.3 --activate
pnpm install --frozen-lockfile
```

### 2.2 JDK 17 y Android SDK (`apps/android`)

Instala OpenJDK 17 y las **Android Command-Line Tools** fuera del repositorio (por ejemplo en `$HOME/android-sdk` o `/opt/android-sdk`):

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64   # ajustar según distro Linux
export ANDROID_HOME="$HOME/android-sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"

yes | sdkmanager --licenses
sdkmanager "platforms;android-36" "build-tools;36.0.0" "platform-tools"
```

Genera `apps/android/local.properties` (ignorado por Git):

```bash
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > apps/android/local.properties
```

### 2.3 PostgreSQL (bot en producción/staging)

- Los tests unitarios y de integración de `@dbus/bot` usan `DB_DRIVER=memory` y **no** requieren PostgreSQL corriendo.
- Para ejecutar o probar el bot con persistencia real, prepara una base de datos PostgreSQL y configura `DATABASE_URL` por entorno (ver [`apps/bot/.env.example`](../../apps/bot/.env.example)).

### 2.4 Google Play CLI (`gplay`, opcional para consultas y releases autorizados)

Sigue [`docs/play-console/gplay-release-automation.md`](../play-console/gplay-release-automation.md).

---

## 3. Transferencia segura de secretos y artefactos externos

Ninguno de estos elementos viaja por Git:

1. **Bot de Telegram (`BOT_TOKEN` y `DATABASE_URL`):**
   - Inyectar `BOT_TOKEN` y `DATABASE_URL` exclusivamente por variables de entorno del servicio (`systemd` `EnvironmentFile=` fuera del repo o gestor de secretos). Nunca escribir el token real en `apps/bot/.env` ni commitearlo.
   - **Instancia única (regla 4 de [`AGENTS.md`](../../AGENTS.md)):** no arrancar el bot en RS mientras el otro host siga haciendo polling con el mismo `BOT_TOKEN` (causará conflictos `409` en Telegram). Detener primero la instancia antigua con `SIGTERM` —o rotar `BOT_TOKEN` en `@BotFather`— antes de iniciar `pnpm run start` en `apps/bot`.
   - **Base de datos heredada (`apps/bot/bot.db`):** el runtime actual del bot usa **PostgreSQL** (`apps/bot/src/db.ts`), no SQLite. Si `bot.db` en la máquina origen contiene avisos o favoritos históricos que quieras conservar, migra sus filas a PostgreSQL antes de retirarla; en caso contrario, archívala o descártala fuera del repo.
2. **Firma Android de release:**
   - Copiar de forma segura el keystore de subida (`*.jks` / `*.keystore`) fuera del repositorio (`chmod 600`).
   - Configurar `~/.gradle/gradle.properties` (`dbus.release.storeFile`, `dbus.release.storePassword`, `dbus.release.keyAlias`, `dbus.release.keyPassword`) o exportar `DBUS_RELEASE_*` en entorno.
3. **Service Account de Google Play:**
   - Copiar fuera del repo a `~/.config/gplay/devplayconsole.json` con `mkdir -p -m 700 ~/.config/gplay && chmod 600 ~/.config/gplay/devplayconsole.json`.
   - Activar perfil: `gplay auth login --service-account ~/.config/gplay/devplayconsole.json --profile default --set-default && gplay auth status`.
   - Recordar: **prohibido** subir AABs o crear releases sin autorización explícita del propietario para la versión concreta.

---

## 4. Verificación de bienvenida en RS

Ejecuta la batería completa tras clonar y configurar toolchains:

```bash
pnpm run verify:offline   # lint + tsc -b + check-identity + 107 tests sin red
pnpm verify               # incluye integración del bot contra app.dbus.eus (143 tests)
pnpm run build:ci         # compila @dbus/contracts, @dbus/core y @dbus/bot
cd apps/android && ./gradlew check assembleDebug   # lint + 191 debug / 179 release JVM tests + APK debug
```

> Si la red de RS no alcanza `http://app.dbus.eus/SSIIMovilWSv2/ws/cons`, `pnpm verify` fallará en `integration.test.ts` / `handlers.test.ts`: **repórtalo siempre** (no silenciar fallos de Dbus) y usa `pnpm run verify:offline` para la suite sin red.

---

## 5. Reglas clave al retomar el desarrollo en RS

- Respetar los lanes de [`AGENTS.md`](../../AGENTS.md) y de `apps/{bot,android,mobile}/AGENTS.md`.
- No tocar `apps/mobile/` (congelada por ADR 009) ni alterar contratos de `packages/core/API.md` / `packages/contracts/alert-semantics.md` de forma incompatible.
- Pasar `node tools/repo/check-identity.mjs` (`0` hallazgos) y revisar `git diff --stat origin/main..HEAD` antes de cada `git push`.
- Conservar la lista de próximos hitos en [`ESTADO.md`](../../ESTADO.md) y [`docs/08-engineering-plan/README.md`](../08-engineering-plan/README.md).
