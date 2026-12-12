#!/bin/bash
# Raise versionCode/versionName in AndroidManifest.xml, commit, then run: ./release.sh "what changed"
set -e; cd "$(dirname "$0")"; [ -z "$(git status --porcelain)" ] || { echo "Commit your changes first."; exit 1; }
./build.sh; N=$(sed -n 's/.*versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
git push -q; gh release create "v$N" dist/simple-home.apk dist/update.json --title "Simple Home $N" --notes "${1:-Update}"
