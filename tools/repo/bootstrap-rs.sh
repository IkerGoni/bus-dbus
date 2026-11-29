#!/usr/bin/env bash
set -euo pipefail

# Bootstrap idempotente de bus-dbus en servidor Linux (RS) o máquina nueva.
# Nunca lee, imprime ni versiona secretos (.env, BOT_TOKEN, keystores, devplayconsole.json).

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

INSTALL_ANDROID_SDK=0
SETUP_GPLAY=0
WITH_LIVE=0
SKIP_ANDROID=0

usage() {
  cat <<'EOF'
Uso: ./tools/repo/bootstrap-rs.sh [opciones]

Prepara el entorno local de bus-dbus (identidad Git, pnpm, SDK Android, verificación).

Opciones:
  --install-android-sdk  Descarga Android Command-Line Tools e instala platform 36 / build-tools 36.0.0
  --setup-gplay          Ajusta permisos y configura el perfil default de gplay si existe ~/.config/gplay/devplayconsole.json
  --with-live            Ejecuta también `pnpm verify` (tests live contra app.dbus.eus) además de `verify:offline`
  --skip-android         Omite la comprobación y compilación Gradle de apps/android
  -h, --help             Muestra esta ayuda
EOF
}

while (($# > 0)); do
  case "$1" in
    --install-android-sdk) INSTALL_ANDROID_SDK=1 ;;
    --setup-gplay) SETUP_GPLAY=1 ;;
    --with-live) WITH_LIVE=1 ;;
    --skip-android) SKIP_ANDROID=1 ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Error: opción desconocida '$1'" >&2
      usage >&2
      exit 1
      ;;
  esac
  shift
done

info() { printf '\n==> %s\n' "$1"; }
warn() { printf 'AVISO: %s\n' "$1" >&2; }

TMP_DIR=""
cleanup() {
  if [[ -n "$TMP_DIR" && -d "$TMP_DIR" ]]; then
    rm -rf "$TMP_DIR"
  fi
}
trap cleanup EXIT

# 1. Identidad Git local aprobada por tools/repo/check-identity.mjs
info "1/6 Comprobando identidad Git local"
CURRENT_EMAIL="$(git config --get user.email || true)"
CURRENT_EMAIL_LC="$(printf '%s' "$CURRENT_EMAIL" | tr '[:upper:]' '[:lower:]')"
if [[ "$CURRENT_EMAIL_LC" != "8208093+ikergoni@users.noreply.github.com" && "$CURRENT_EMAIL_LC" != "dev.mail.igoni@gmail.com" ]]; then
  git config user.name "IkerGoni"
  git config user.email "8208093+ikergoni@users.noreply.github.com"
  echo "Configurada identidad Git local: IkerGoni <8208093+ikergoni@users.noreply.github.com>"
else
  echo "Identidad Git local ya aprobada: $CURRENT_EMAIL"
fi

# 2. Node.js >= 22 y pnpm@11.5.3
info "2/6 Comprobando Node.js (>= 22) y pnpm@11.5.3"
if ! command -v node >/dev/null 2>&1; then
  echo "Error: Node.js >= 22 no encontrado en PATH." >&2
  exit 1
fi
NODE_MAJOR="$(node -p "Number(process.versions.node.split('.')[0])")"
if ((NODE_MAJOR < 22)); then
  echo "Error: se requiere Node.js >= 22 (detectado $(node -v))." >&2
  exit 1
fi

EXPECTED_PNPM="11.5.3"
CURRENT_PNPM="$(pnpm -v 2>/dev/null || true)"
if [[ "$CURRENT_PNPM" != "$EXPECTED_PNPM" ]] && command -v corepack >/dev/null 2>&1; then
  corepack enable || true
  corepack prepare "pnpm@${EXPECTED_PNPM}" --activate
fi
if ! command -v pnpm >/dev/null 2>&1; then
  echo "Error: pnpm no encontrado en PATH (habilita corepack o instala pnpm@${EXPECTED_PNPM})." >&2
  exit 1
fi
echo "Node $(node -v) · pnpm $(pnpm -v)"
pnpm install --frozen-lockfile

# 3. Java 17 y Android SDK
ANDROID_READY=0
DETECTED_JAVA_HOME="${JAVA_HOME:-}"
DETECTED_ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"

if ((SKIP_ANDROID == 0)); then
  info "3/6 Comprobando JDK 17 y Android SDK"
  if [[ -z "$DETECTED_JAVA_HOME" ]]; then
    for candidate in /usr/lib/jvm/java-17-openjdk-* /usr/lib/jvm/temurin-17-* /usr/lib/jvm/jdk-17* /opt/homebrew/opt/openjdk@17; do
      if [[ -x "$candidate/bin/java" ]]; then
        DETECTED_JAVA_HOME="$candidate"
        break
      fi
    done
    if [[ -z "$DETECTED_JAVA_HOME" ]] && command -v java >/dev/null 2>&1; then
      JAVA_BIN="$(command -v java)"
      DETECTED_JAVA_HOME="$(cd "$(dirname "$JAVA_BIN")/.." && pwd)"
    fi
  fi
  if [[ -n "$DETECTED_JAVA_HOME" && -d "$DETECTED_JAVA_HOME" ]]; then
    export JAVA_HOME="$DETECTED_JAVA_HOME"
    export PATH="$JAVA_HOME/bin:$PATH"
    echo "JAVA_HOME=$JAVA_HOME"
  else
    warn "No se encontró JDK 17; Gradle no podrá ejecutarse."
  fi

  if [[ -z "$DETECTED_ANDROID_HOME" ]]; then
    for candidate in "$HOME/android-sdk" "/opt/android-sdk" "/opt/homebrew/share/android-commandlinetools"; do
      if [[ -d "$candidate" ]]; then
        DETECTED_ANDROID_HOME="$candidate"
        break
      fi
    done
    if [[ -z "$DETECTED_ANDROID_HOME" && $INSTALL_ANDROID_SDK -eq 1 ]]; then
      DETECTED_ANDROID_HOME="$HOME/android-sdk"
    fi
  fi

  if ((INSTALL_ANDROID_SDK == 1)) && [[ ! -x "$DETECTED_ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]]; then
    if ! command -v unzip >/dev/null 2>&1; then
      echo "Error: se requiere 'unzip' para --install-android-sdk." >&2
      exit 1
    fi
    CMDLINE_URL="${ANDROID_CMDLINE_TOOLS_URL:-https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip}"
    TMP_DIR="$(mktemp -d)"
    ZIP_PATH="$TMP_DIR/cmdline-tools.zip"
    echo "Descargando Android Command-Line Tools en $DETECTED_ANDROID_HOME..."
    if command -v curl >/dev/null 2>&1; then
      curl -fsSL "$CMDLINE_URL" -o "$ZIP_PATH"
    elif command -v wget >/dev/null 2>&1; then
      wget -qO "$ZIP_PATH" "$CMDLINE_URL"
    else
      echo "Error: se requiere 'curl' o 'wget' para --install-android-sdk." >&2
      exit 1
    fi
    mkdir -p "$DETECTED_ANDROID_HOME/cmdline-tools"
    unzip -q "$ZIP_PATH" -d "$TMP_DIR/extract"
    rm -rf "$DETECTED_ANDROID_HOME/cmdline-tools/latest"
    mv "$TMP_DIR/extract/cmdline-tools" "$DETECTED_ANDROID_HOME/cmdline-tools/latest"
  fi

  if [[ -n "$DETECTED_ANDROID_HOME" ]]; then
    export ANDROID_HOME="$DETECTED_ANDROID_HOME"
    SDKMANAGER=""
    for sm in "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "$ANDROID_HOME/cmdline-tools/bin/sdkmanager" "$(command -v sdkmanager 2>/dev/null || true)"; do
      if [[ -n "$sm" && -x "$sm" ]]; then
        SDKMANAGER="$sm"
        break
      fi
    done

    if [[ -n "$SDKMANAGER" ]] && ([[ ! -d "$ANDROID_HOME/platforms/android-36" ]] || [[ ! -d "$ANDROID_HOME/build-tools/36.0.0" ]] || [[ ! -d "$ANDROID_HOME/platform-tools" ]]); then
      echo "Aceptando licencias e instalando Android SDK (android-36, build-tools 36.0.0, platform-tools)..."
      (set +o pipefail; yes | "$SDKMANAGER" --sdk_root="$ANDROID_HOME" --licenses >/dev/null)
      "$SDKMANAGER" --sdk_root="$ANDROID_HOME" "platforms;android-36" "build-tools;36.0.0" "platform-tools"
    fi

    if [[ -d "$ANDROID_HOME" ]]; then
      printf 'sdk.dir=%s\n' "$ANDROID_HOME" > "$ROOT/apps/android/local.properties"
      echo "Actualizado apps/android/local.properties -> $ANDROID_HOME"
    fi

    if command -v java >/dev/null 2>&1 && [[ -d "$ANDROID_HOME/platforms/android-36" && -d "$ANDROID_HOME/build-tools/36.0.0" ]]; then
      ANDROID_READY=1
    fi
  else
    warn "ANDROID_HOME no detectado (usa --install-android-sdk o exporta ANDROID_HOME)."
  fi
else
  info "3/6 Android omitido (--skip-android)"
fi

# 4. Auditoría no intrusiva de artefactos externos (solo existencia/permisos)
info "4/6 Auditoría de artefactos externos (sin leer secretos)"
GPLAY_KEY="$HOME/.config/gplay/devplayconsole.json"
GRADLE_PROPS="$HOME/.gradle/gradle.properties"
PENDING_ARTIFACTS=()

if [[ -f "$GPLAY_KEY" ]]; then
  echo "OK: credencial de Play Console presente en ~/.config/gplay/devplayconsole.json"
  if ((SETUP_GPLAY == 1)); then
    mkdir -p -m 700 "$HOME/.config/gplay"
    chmod 700 "$HOME/.config/gplay"
    chmod 600 "$GPLAY_KEY"
    if command -v gplay >/dev/null 2>&1; then
      gplay auth login --service-account "$GPLAY_KEY" --profile default --set-default
      gplay auth status
    else
      warn "--setup-gplay solicitado pero 'gplay' no está en PATH."
    fi
  fi
else
  echo "PENDIENTE: ~/.config/gplay/devplayconsole.json (necesario solo para gplay)"
  PENDING_ARTIFACTS+=("~/.config/gplay/devplayconsole.json")
fi

if [[ -f "$GRADLE_PROPS" || -n "${DBUS_RELEASE_STORE_FILE:-}" ]]; then
  echo "OK: configuración de firma release detectada (~/.gradle/gradle.properties o DBUS_RELEASE_STORE_FILE)"
else
  echo "PENDIENTE: ~/.gradle/gradle.properties + keystore de subida (necesario solo para bundleRelease/assembleRelease firmado)"
  PENDING_ARTIFACTS+=("~/.gradle/gradle.properties + keystore upload.jks")
fi

command -v psql >/dev/null 2>&1 && echo "OK: psql disponible en PATH" || echo "INFO: psql no detectado en PATH (los tests usan DB_DRIVER=memory)"
command -v gplay >/dev/null 2>&1 && echo "OK: gplay disponible en PATH" || echo "INFO: gplay no detectado en PATH"

# 5. Verificación TypeScript / Node / Identidad
info "5/6 Ejecutando verificación de workspace y build CI"
pnpm run verify:offline
if ((WITH_LIVE == 1)); then
  pnpm verify
fi
pnpm run build:ci

# 6. Verificación Android (si procede) e identidad final
info "6/6 Verificación Android e identidad pública"
if ((SKIP_ANDROID == 0)); then
  if ((ANDROID_READY == 1)); then
    (cd "$ROOT/apps/android" && ./gradlew check assembleDebug --no-daemon)
  else
    warn "Se omite ./gradlew check assembleDebug (falta JDK 17, platforms;android-36 o build-tools;36.0.0)."
  fi
fi

node tools/repo/check-identity.mjs
git status --short --branch

info "Bootstrap completado"
if ((${#PENDING_ARTIFACTS[@]} > 0)); then
  echo "Artefactos externos pendientes (solo para firma release / Google Play):"
  for item in "${PENDING_ARTIFACTS[@]}"; do
    echo "  - $item"
  done
fi
echo "Recordatorio: no arranques @dbus/bot mientras otra instancia use el mismo BOT_TOKEN (regla 4 de AGENTS.md)."
