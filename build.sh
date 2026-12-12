#!/bin/bash
# Builds simple-home.apk and update.json. The signing key lives outside this folder.
set -e; cd "$(dirname "$0")"; set -a; . "${SIMPLE_HOME_ENV:-$HOME/.config/simple-home/credentials.env}"; set +a
J=${ANDROID_JAR:-$HOME/.local/share/android-sdk/platforms/android-34/android.jar}; rm -rf out dist; mkdir -p out/c out/stubs dist
aapt2 link -I "$J" --manifest AndroidManifest.xml -o out/u.apk
javac -source 8 -target 8 -nowarn -Xlint:-options -cp "$J" -d out/stubs $(find stubs -name '*.java')
javac -source 8 -target 8 -nowarn -Xlint:-options -cp "$J:out/stubs" -d out/c src/local/homeredirect/*.java 2>&1 | grep -v '^Note:' || true
d8 --min-api 25 --lib "$J" --classpath out/stubs --output out $(find out/c -name '*.class'); (cd out && zip -q u.apk classes.dex)
Z=$(command -v zipalign || ls /opt/android-sdk/build-tools/*/zipalign | tail -1); "$Z" -f 4 out/u.apk out/a.apk
apksigner sign --ks "$SIMPLE_HOME_KS" --ks-pass env:SIMPLE_HOME_PW --v4-signing-enabled false --out dist/simple-home.apk out/a.apk; rm -rf out
C=$(sed -n 's/.*versionCode="\([0-9]*\)".*/\1/p' AndroidManifest.xml); N=$(sed -n 's/.*versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
printf '{"versionCode": %s, "versionName": "%s", "sha256": "%s"}\n' "$C" "$N" "$(sha256sum dist/simple-home.apk | cut -d' ' -f1)" > dist/update.json; cat dist/update.json
