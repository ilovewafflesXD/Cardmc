#!/bin/sh
set -eu

cd "$(dirname "$0")/.."
if [ "$#" -eq 0 ]; then
    set -- $(awk -F= '/^[0-9]+\./ {print $1}' minecraft-versions.properties)
fi

for version do
    ./gradlew --max-workers=2 "-PminecraftVersion=$version" test shadowJar
done
