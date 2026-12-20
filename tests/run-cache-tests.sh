#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
dest="$(mktemp -d)"
trap 'rm -rf "$dest"' EXIT HUP INT TERM
src=app/src/main/java/at/nightwave/iptv
javac -d "$dest" "$src/Content.java" "$src/M3uParser.java" "$src/CatalogCodec.java" tests/CatalogCodecTest.java
java -Xmx256m -cp "$dest" at.nightwave.iptv.CatalogCodecTest
