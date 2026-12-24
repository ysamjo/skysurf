#!/bin/bash
# Baut die SkySurf-Demo-APK und installiert sie per USB auf dem Android-Handy.
set -euo pipefail
cd "$(dirname "$0")"

# --- Java 17+ -------------------------------------------------------------
java_major() {
  "$1" -version 2>&1 | sed -n 's/.*version "\([^"]*\)".*/\1/p' | head -1 \
    | awk -F'[.-]' '{ if ($1 == 1) print $2; else print $1 }'
}

java_ok() {
  [ -n "${1:-}" ] && [ -x "$1" ] && [ "$(java_major "$1")" -ge 17 ] 2>/dev/null
}

JAVA_BIN=""
if [ -n "${JAVA_HOME:-}" ] && java_ok "$JAVA_HOME/bin/java"; then
  JAVA_BIN="$JAVA_HOME/bin/java"
elif java_ok "$(command -v java 2>/dev/null || true)"; then
  JAVA_BIN="$(command -v java)"
elif [ -x "/usr/libexec/java_home" ] && HOME_DIR="$(/usr/libexec/java_home -v 17+ 2>/dev/null)"; then
  JAVA_BIN="$HOME_DIR/bin/java"
  export JAVA_HOME="$HOME_DIR"
elif [ -x "/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java" ]; then
  JAVA_BIN="/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java"
  export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
fi

if [ -z "$JAVA_BIN" ]; then
  echo "Fehler: Java 17 oder neuer wurde nicht gefunden."
  echo "Installiere Android Studio oder ein JDK 17, z. B. mit: brew install --cask temurin@17"
  exit 1
fi

# Gradle braucht JAVA_HOME. Wenn Java aus dem PATH kommt, den echten Pfad setzen.
if [ -z "${JAVA_HOME:-}" ]; then
  JAVA_HOME="$(cd "$(dirname "$JAVA_BIN")/../.." 2>/dev/null && pwd || true)"
fi

# --- Android SDK und adb --------------------------------------------------
if [ -z "${ANDROID_HOME:-}" ]; then
  if [ -d "$HOME/Library/Android/sdk" ]; then
    export ANDROID_HOME="$HOME/Library/Android/sdk"
  fi
fi

if [ -z "${ANDROID_HOME:-}" ]; then
  echo "Fehler: Das Android SDK wurde nicht gefunden."
  echo "Installiere Android Studio oder setze ANDROID_HOME, z. B.: export ANDROID_HOME=\$HOME/Library/Android/sdk"
  exit 1
fi

if [ -n "${ADB:-}" ] && [ -x "$ADB" ]; then
  :
elif command -v adb >/dev/null 2>&1; then
  ADB="$(command -v adb)"
elif [ -x "$ANDROID_HOME/platform-tools/adb" ]; then
  ADB="$ANDROID_HOME/platform-tools/adb"
else
  ADB=""
fi

if [ -z "$ADB" ]; then
  echo "Fehler: adb wurde nicht gefunden."
  echo "Installiere die Android Platform-Tools, z. B. mit: brew install --cask android-platform-tools"
  echo "Oder starte Android Studio einmal, damit das SDK unter $ANDROID_HOME entsteht."
  exit 1
fi

# --- Handy pruefen --------------------------------------------------------
DEVICES="$("$ADB" devices | awk 'NR > 1 && NF >= 2 { print $1, $2 }')"
READY="$(printf '%s\n' "$DEVICES" | awk '$2 == "device" { print $1 }')"
READY_COUNT="$(printf '%s\n' "$READY" | grep -c . || true)"

if [ "$READY_COUNT" -eq 0 ]; then
  if printf '%s\n' "$DEVICES" | awk '$2 == "unauthorized" { found = 1 } END { exit !found }'; then
    echo "Fehler: Das Handy ist nicht freigegeben."
    echo "Entsperre das Handy und bestaetige auf dem Bildschirm 'USB-Debugging zulassen'."
  else
    echo "Fehler: Kein Android-Handy gefunden."
    echo "1. Verbinde das Handy per USB mit dem Mac."
    echo "2. Aktiviere auf dem Handy die Entwickleroptionen und USB-Debugging."
    echo "3. Starte das Skript erneut."
  fi
  exit 1
fi

if [ "$READY_COUNT" -gt 1 ]; then
  echo "Fehler: Mehrere Handys sind verbunden:"
  printf '%s\n' "$READY" | sed 's/^/  /'
  echo "Ziehe alle bis auf eines ab und starte das Skript erneut."
  exit 1
fi

TARGET="$(printf '%s\n' "$READY" | head -1)"
OTHER_COUNT="$(printf '%s\n' "$DEVICES" | grep -c . || true)"

# Bei weiteren Geraeten (z. B. offline) die Installation an das richtige Handy binden.
install_apk() {
  if [ "$OTHER_COUNT" -gt 1 ]; then
    "$ADB" -s "$TARGET" install -r "$1"
  else
    "$ADB" install -r "$1"
  fi
}

echo "Handy gefunden: $TARGET"

# --- Bauen und installieren ----------------------------------------------
echo "Baue app-demo.apk ..."
./gradlew assembleDemo

echo "Installiere die APK ..."
install_apk app/build/outputs/apk/demo/app-demo.apk

echo ""
echo "Fertig. SkySurf ist als 'Skysurf' auf dem Handy installiert."
echo "Richte es jetzt auf dem Handy ein:"
echo "  1. Mikrofon erlauben."
echo "  2. Bildschirmsteuerung aktivieren (Einstellungen -> Bedienungshilfen -> Installierte Apps -> Skysurf)."
echo "  3. In Skysurf den Gemini-API-Key einfuegen und speichern."
echo "  4. 'ok pixel' sagen, wenn das Wake-Word im Setup an ist."
