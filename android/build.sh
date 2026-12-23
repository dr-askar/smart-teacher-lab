#!/bin/bash
set -eu
cd "$(dirname "$0")"
: "${TOOLS:?Android build-tools 34}" "${PLATFORM:?Android platform 35}"
OUT=$(mktemp -d)
mkdir "$OUT/classes"
if [ -n "${ECJ:-}" ]; then compiler=(java -jar "$ECJ" -1.8); else compiler=(javac -source 8 -target 8); fi
"${compiler[@]}" -proc:none -encoding UTF-8 -bootclasspath "$PLATFORM/android.jar:$TOOLS/core-lambda-stubs.jar" -d "$OUT/classes" src/*.java
"$TOOLS/aapt" package -f -M AndroidManifest.xml -S res -A assets -I "$PLATFORM/android.jar" -F "$OUT/raw.apk"
"$TOOLS/d8" --min-api 26 --lib "$PLATFORM/android.jar" --output "$OUT" "$OUT/classes/org/askar/teacherlab/"*.class
(cd "$OUT" && zip -q raw.apk classes.dex)
"$TOOLS/zipalign" -f 4 "$OUT/raw.apk" "$OUT/align.apk"
"$TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass env:STOREPASS --out "$OUT/lab.apk" "$OUT/align.apk"
"$TOOLS/apksigner" verify --verbose "$OUT/lab.apk"
cp "$OUT/lab.apk" "${APK:-TeacherLab.apk}"
