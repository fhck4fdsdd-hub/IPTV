#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
dest="$(mktemp -d)"
trap 'rm -rf "$dest"' EXIT HUP INT TERM
src=app/src/main/java/at/nightwave/iptv
: "${NETWORK_CP:?Set NETWORK_CP to OkHttp 4.12.0, Okio JVM 3.6.0 and Kotlin stdlib 1.9.10 jars}"
# Set ZXING_JAR to an existing com.google.zxing:core:3.5.3 JAR.
: "${ZXING_JAR:?Please set ZXING_JAR to the ZXing core 3.5.3 jar}"
javac -cp "$NETWORK_CP:$ZXING_JAR" -d "$dest" "$src/Content.java" "$src/M3uParser.java" "$src/Network.java" "$src/PairingServer.java" tests/LargePlaylistTest.java tests/PairingServerTest.java
java -Xmx256m -cp "$dest:$NETWORK_CP:$ZXING_JAR" at.nightwave.iptv.LargePlaylistTest
java -cp "$dest:$NETWORK_CP:$ZXING_JAR" at.nightwave.iptv.PairingServerTest
