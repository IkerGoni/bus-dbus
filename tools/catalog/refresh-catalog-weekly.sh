#!/bin/sh
# Regeneración semanal del índice de descubrimiento.
# El catálogo es solo un índice: las llegadas siempre se consultan en vivo.
#
# Instalación en RS (Linux, cron del usuario):
#   0 3 * * 0 /bin/sh /ruta/a/bus-dbus/tools/catalog/refresh-catalog-weekly.sh
# En macOS hay además una plantilla launchd (com.dbus.catalog-weekly.plist).
set -eu

# cron no hereda el PATH interactivo: node suele estar fuera de /usr/bin:/bin.
# Añadir rutas habituales en macOS y Linux (RS).
PATH="${PATH:-}:/opt/homebrew/bin:/usr/local/bin:$HOME/.local/bin:$HOME/.nvm/versions/node/v24.19.0/bin:/usr/bin:/bin:/usr/sbin:/sbin"
export PATH
command -v node >/dev/null 2>&1 || { echo "node no encontrado en PATH" >&2; exit 1; }

ROOT=$(cd "$(dirname "$0")/../.." && pwd)
CATALOG=packages/contracts/data/dbus-catalog.json
LOG=${TMPDIR:-/tmp}/dbus-catalog-refresh.log

cd "$ROOT"
echo "=== $(date -u +%FT%TZ) refresh catálogo ===" >>"$LOG"

node tools/catalog/build-catalog.mjs >>"$LOG" 2>&1

if git diff --quiet -- "$CATALOG"; then
  echo "sin cambios" >>"$LOG"
  exit 0
fi

# generatedAt cambia siempre: solo publicamos si cambiaron los DATOS reales.
if node --input-type=module -e '
  import { execFileSync } from "node:child_process";
  const [file] = process.argv.slice(1);
  const head = JSON.parse(execFileSync("git", ["show", `HEAD:${file}`], { encoding: "utf8" }));
  const now = JSON.parse((await import("node:fs")).readFileSync(file, "utf8"));
  const strip = ({ generatedAt, coverage, ...rest }) => rest;
  process.stdout.write(JSON.stringify(strip(head)) === JSON.stringify(strip(now)) ? "same" : "changed");
' "$CATALOG" | grep -q '^same$'; then
  git checkout -- "$CATALOG"
  echo "solo generatedAt: descartado" >>"$LOG"
  exit 0
fi

git add "$CATALOG"
git commit -m "chore(catalogo): catálogo semanal regenerado desde la API de Dbus" >>"$LOG" 2>&1
git push origin main >>"$LOG" 2>&1
echo "publicado" >>"$LOG"
