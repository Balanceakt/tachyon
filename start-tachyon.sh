#!/usr/bin/env bash
# ==========================================================================
#  Tachyon starten (Linux / macOS) / start Tachyon
#
#  Startet den Tachyon-Launcher (tachyon.jar). Er erledigt den Rest:
#   - jede Minecraft-Version ab 1.8 (Tachyon, Paper oder Spigot)
#   - laedt das passende Java und baut/laedt die Server-Jar selbst
#   - Absturz-/Haenger-Erkennung mit automatischem Neustart
#   - Welten beim Stoppen verlustfrei verdichten
#   - Version umstellen: im Spiel/Konsole  /launcher set 1.20.4
#
#  Einstellungen: tachyon-launcher.properties (oder Umgebungsvariablen, siehe README)
#  Fehlt Java oder tachyon.jar, werden sie automatisch heruntergeladen.
# ==========================================================================
set -uo pipefail
cd "$(dirname "$0")"
LAUNCHER_URL="https://github.com/Balanceakt/tachyon/releases/download/launcher/tachyon.jar"

fetch() { curl -fsSL -o "$2" "$1" 2>/dev/null || wget -qO "$2" "$1"; }

if [[ ! -f tachyon.jar ]]; then
  echo "[Tachyon] Lade tachyon.jar ..."
  fetch "$LAUNCHER_URL" tachyon.jar || { echo "[FEHLER] tachyon.jar konnte nicht geladen werden."; exit 1; }
fi

# Java fuer den Launcher (8 oder neuer) - die Server-Version bekommt ihr eigenes, passendes Java
JAVA="${JAVA:-}"
[[ -z "$JAVA" && -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]] && JAVA="$JAVA_HOME/bin/java"
[[ -z "$JAVA" ]] && command -v java >/dev/null && JAVA="$(command -v java)"
if [[ -z "$JAVA" ]]; then
  JAVA="$(find tachyon-launcher/java -path '*/bin/java' -type f 2>/dev/null | head -1)"
fi
if [[ -z "$JAVA" ]]; then
  echo "[Tachyon] Kein Java gefunden - lade Java 21 (Eclipse Temurin) ..."
  case "$(uname -s)" in Darwin) OS=mac ;; *) OS=linux ;; esac
  [[ -f /etc/alpine-release ]] && OS=alpine-linux
  case "$(uname -m)" in aarch64|arm64) ARCH=aarch64 ;; *) ARCH=x64 ;; esac
  mkdir -p tachyon-launcher/java/java-21
  fetch "https://api.adoptium.net/v3/binary/latest/21/ga/$OS/$ARCH/jdk/hotspot/normal/eclipse" tachyon-launcher/java/java-21.tar.gz \
    && tar -xzf tachyon-launcher/java/java-21.tar.gz -C tachyon-launcher/java/java-21 && rm -f tachyon-launcher/java/java-21.tar.gz
  JAVA="$(find tachyon-launcher/java -path '*/bin/java' -type f 2>/dev/null | head -1)"
  [[ -n "$JAVA" ]] || { echo "[FEHLER] Java konnte nicht geladen werden."; exit 1; }
fi

# exec: Stop-Signale (Docker, Panels, systemd) gehen direkt an den Launcher, der den Server sauber stoppt
exec "$JAVA" -Xmx128m -XX:+UseSerialGC -jar tachyon.jar "$@"
