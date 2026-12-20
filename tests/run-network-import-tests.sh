#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
dest="$(mktemp -d)"
trap 'rm -rf "$dest"' EXIT HUP INT TERM
src=app/src/main/java/at/nightwave/iptv
: "${NETWORK_CP:?Set NETWORK_CP to OkHttp 4.12.0, Okio JVM 3.6.0 and Kotlin stdlib 1.9.10 jars}"
javac --add-modules jdk.httpserver -cp "$NETWORK_CP" -d "$dest" "$src/Content.java" "$src/M3uParser.java" "$src/Network.java" tests/NetworkImportTest.java
java --add-modules jdk.httpserver -cp "$dest:$NETWORK_CP" at.nightwave.iptv.NetworkImportTest
