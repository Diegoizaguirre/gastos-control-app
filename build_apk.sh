#!/usr/bin/env bash
set -e

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
export PATH=/home/izaguirre/tools/jdk17/bin:$PATH
export LD_LIBRARY_PATH=/home/izaguirre/tools/android-env/usr/lib:/home/izaguirre/tools/android-env/usr/lib/7zip:/home/izaguirre/tools/android-env/usr/lib/x86_64-linux-gnu/android:/home/izaguirre/tools/android-env/usr/lib/x86_64-linux-gnu:$LD_LIBRARY_PATH

AAPT=/home/izaguirre/tools/android-env/usr/bin/aapt
ZIPALIGN=/home/izaguirre/tools/android-env/usr/bin/zipalign
DX_JAR=/home/izaguirre/tools/android-env/usr/lib/android-sdk/build-tools/debian/lib/dx.jar
APKSIGNER_JAR=/home/izaguirre/tools/android-env/usr/lib/android-sdk/build-tools/debian/apksigner.jar
ANDROID_JAR=/home/izaguirre/tools/android-env/usr/lib/android-sdk/platforms/android-23/android.jar

echo "🚀 [1/6] Generando R.java..."
cd "$PROJECT_DIR"
rm -rf bin/classes
mkdir -p bin/classes
"$AAPT" package -f -m \
    -J src \
    -M AndroidManifest.xml \
    -S res \
    -I "$ANDROID_JAR"

echo "☕ [2/6] Compilando clases Java..."
javac -d bin/classes \
    -cp "$ANDROID_JAR" \
    -source 8 -target 8 \
    src/com/controlgastos/argon/*.java

echo "📦 [3/6] Generando DEX (Dalvik Executable)..."
java -jar "$DX_JAR" --dex --output=bin/classes.dex bin/classes

echo "📑 [4/6] Empaquetando recursos base..."
"$AAPT" package -f \
    -M AndroidManifest.xml \
    -S res \
    -I "$ANDROID_JAR" \
    -F bin/app.unaligned.apk

echo "➕ [5/6] Agregando DEX a APK..."
cd bin
"$AAPT" add app.unaligned.apk classes.dex
rm -f app.aligned.apk
"$ZIPALIGN" -v -p 4 app.unaligned.apk app.aligned.apk > /dev/null
cd ..

echo "🔐 [6/6] Firmando APK con firma v1/v2/v3..."
java -jar "$APKSIGNER_JAR" sign \
    --ks release.keystore \
    --ks-key-alias argon \
    --ks-pass pass:argon2026 \
    --key-pass pass:argon2026 \
    --out ControlDeGastos.apk \
    bin/app.aligned.apk

cp -f ControlDeGastos.apk GastosControlArgon.apk
cp -f ControlDeGastos.apk /home/izaguirre/Descargas/ControlDeGastos_v2.0.0_fase5.apk
cp -f ControlDeGastos.apk /home/izaguirre/Descargas/ControlDeGastos.apk
cp -f ControlDeGastos.apk /home/izaguirre/Descargas/GastosControlArgon.apk

echo "✅ ¡APK Fase 5 — Analítica Local (v2.0.0) generado y firmado con éxito!"
echo "📍 APK Fase 5 (v2.0.0): /home/izaguirre/Descargas/ControlDeGastos_v2.0.0_fase5.apk"
echo "📍 APK Fase 2 conservado en: /home/izaguirre/Descargas/ControlDeGastos_v1.5.0_fase2.apk"
echo "📍 APK Fase 1 conservado en: /home/izaguirre/Descargas/ControlDeGastos_v1.4.0_fase1.apk"
echo "📍 APK Estable v1.3.0 conservado en: /home/izaguirre/Descargas/ControlDeGastos_v1.3.0_estable.apk"
echo "📍 Proyecto: $PROJECT_DIR/ControlDeGastos.apk"
