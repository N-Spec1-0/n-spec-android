#!/usr/bin/env bash
# Packs ../site into an APK. Runs on GitHub's build machine. Usage: build.sh release|debug
set -euo pipefail; cd "$(dirname "$0")"
MODE=$1; BT=$(ls -d "$ANDROID_HOME"/build-tools/3[4-6].* | sort -V | tail -1); JAR=$ANDROID_HOME/platforms/android-34/android.jar
[ -f "$JAR" ] || yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-34" >/dev/null
VER=$(cat ../VERSION); CODE=$(echo "$VER" | awk -F. '{print $1*10000+$2*100+$3}')
# The photo checker's engine: Microsoft's ONNX Runtime (MIT), checked against a known fingerprint
ORT=1.31.1; SUM=d4d50660300ed2c4f38ffdfd5ab5bfa3a22f995f282dda24f42ea3ea55467b49
[ -d build/ort ] || { mkdir -p build; curl -sSfL --retry 3 -o build/ort.aar "https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/$ORT/onnxruntime-android-$ORT.aar"; echo "$SUM  build/ort.aar" | sha256sum -c -; unzip -q build/ort.aar -d build/ort; }
W=build/$MODE; rm -rf "$W"; mkdir -p "$W/assets" "$W/classes" "$W/lib"; cp -r ../site "$W/assets/site"
for ABI in arm64-v8a $([ "$MODE" = debug ] && echo x86_64); do mkdir -p "$W/lib/$ABI"; cp build/ort/jni/$ABI/*.so "$W/lib/$ABI/"; done
"$BT/aapt2" compile --dir res -o "$W/res.zip"
"$BT/aapt2" link -o "$W/base.apk" -I "$JAR" --manifest AndroidManifest.xml -A "$W/assets" --version-code "$CODE" --version-name "$VER" $([ "$MODE" = debug ] && echo --debug-mode) "$W/res.zip"
javac -Xlint:-options -source 11 -target 11 -classpath "$JAR:build/ort/classes.jar" -d "$W/classes" $(find src -name '*.java')
"$BT/d8" --release --min-api 29 --lib "$JAR" --output "$W" build/ort/classes.jar $(find "$W/classes" -name '*.class')
(cd "$W" && zip -q base.apk classes.dex && zip -qr base.apk lib)
"$BT/zipalign" -f 4 "$W/base.apk" "$W/aligned.apk"
echo "$KEYSTORE" | base64 -d > "$W/key.p12"
"$BT/apksigner" sign --ks "$W/key.p12" --ks-type PKCS12 --ks-key-alias nspec --ks-pass env:KEYPASS --out "n-spec-$MODE.apk" "$W/aligned.apk"; rm "$W/key.p12"
"$BT/apksigner" verify --print-certs "n-spec-$MODE.apk" | head -2; "$BT/aapt2" dump permissions "n-spec-$MODE.apk"; ls -la "n-spec-$MODE.apk"
