#!/bin/sh
# Buduje podpisany APK i publikuje go jako wydanie na GitHubie.
# Najpierw podnieś VERSION_NAME w version.properties, zacommituj i wypchnij.
set -eu
cd "$(dirname "$0")/.."
V=$(sed -n 's/^VERSION_NAME=//p' version.properties)
[ -z "$(git status --porcelain)" ] || { echo "Są niezacommitowane zmiany."; exit 1; }
git fetch -q origin
[ "$(git rev-parse HEAD)" = "$(git rev-parse '@{u}')" ] || { echo "Najpierw: git push"; exit 1; }
[ -f "$HOME/.android-keys/narzedziownik-cnc.properties" ] || { echo "Brak klucza podpisu."; exit 1; }
JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64} ./gradlew test assembleRelease
mkdir -p app/build/dist
cp app/build/outputs/apk/release/app-release.apk "app/build/dist/narzedziownik-cnc-$V.apk"
gh release create "v$V" "app/build/dist/narzedziownik-cnc-$V.apk" \
  --target "$(git rev-parse HEAD)" --title "Wersja $V" --generate-notes
