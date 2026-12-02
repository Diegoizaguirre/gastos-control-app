#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"

# Carga configuración local opcional (ignorada por Git, sin secretos en el repo)
load_kv_file() {
    local file="$1"
    [ -f "$file" ] || return 0
    while IFS='=' read -r raw_k raw_v || [ -n "$raw_k" ]; do
        case "$raw_k" in
            ""|\#*) continue ;;
        esac
        local k
        k="$(echo "$raw_k" | tr -d '[:space:]')"
        # Solo asigna si la variable no vino ya definida por el entorno
        if [ -z "${!k:-}" ]; then
            export "$k=$raw_v"
        fi
    done < "$file"
}

load_kv_file "$PROJECT_DIR/local.properties"
load_kv_file "$PROJECT_DIR/signing.properties"

if [ -n "${EXTRA_LD_LIBRARY_PATH:-}" ]; then
    export LD_LIBRARY_PATH="${EXTRA_LD_LIBRARY_PATH}:${LD_LIBRARY_PATH:-}"
fi

# Resolver JDK
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
    JAVAC="$JAVA_HOME/bin/javac"
    JAVA="$JAVA_HOME/bin/java"
    KEYTOOL="$JAVA_HOME/bin/keytool"
else
    JAVAC="$(command -v javac || true)"
    JAVA="$(command -v java || true)"
    KEYTOOL="$(command -v keytool || true)"
fi

if [ -z "${JAVAC:-}" ] || [ -z "${JAVA:-}" ]; then
    echo "❌ Error: No se encontró javac/java. Configura JAVA_HOME o local.properties." >&2
    exit 1
fi

# Resolver SDK Android (ANDROID_SDK_ROOT o ANDROID_HOME)
SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"

resolve_tool() {
    local current="$1"
    local cmd_name="$2"
    shift 2
    if [ -n "$current" ] && [ -e "$current" ]; then
        echo "$current"
        return 0
    fi
    local found
    found="$(command -v "$cmd_name" 2>/dev/null || true)"
    if [ -n "$found" ]; then
        echo "$found"
        return 0
    fi
    for candidate in "$@"; do
        if [ -n "$candidate" ] && [ -e "$candidate" ]; then
            echo "$candidate"
            return 0
        fi
    done
    return 1
}

LATEST_BT=""
if [ -n "$SDK_ROOT" ] && [ -d "$SDK_ROOT/build-tools" ]; then
    LATEST_BT="$(ls -1d "$SDK_ROOT/build-tools"/* 2>/dev/null | sort -V | tail -n 1 || true)"
fi

AAPT="$(resolve_tool "${AAPT:-}" aapt "${LATEST_BT:+$LATEST_BT/aapt}")" || {
    echo "❌ Error: No se encontró aapt. Configura ANDROID_SDK_ROOT o AAPT en local.properties." >&2
    exit 1
}
ZIPALIGN="$(resolve_tool "${ZIPALIGN:-}" zipalign "${LATEST_BT:+$LATEST_BT/zipalign}")" || {
    echo "❌ Error: No se encontró zipalign. Configura ANDROID_SDK_ROOT o ZIPALIGN en local.properties." >&2
    exit 1
}
DX_JAR="${DX_JAR:-${LATEST_BT:+$LATEST_BT/lib/dx.jar}}"
APKSIGNER_JAR="${APKSIGNER_JAR:-${LATEST_BT:+$LATEST_BT/apksigner.jar}}"
if [ ! -f "${APKSIGNER_JAR:-}" ] && [ -n "$LATEST_BT" ] && [ -f "$LATEST_BT/lib/apksigner.jar" ]; then
    APKSIGNER_JAR="$LATEST_BT/lib/apksigner.jar"
fi

if [ -z "${ANDROID_JAR:-}" ] && [ -n "$SDK_ROOT" ] && [ -d "$SDK_ROOT/platforms" ]; then
    ANDROID_JAR="$(ls -1 "$SDK_ROOT"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -n 1 || true)"
fi

for req in "$DX_JAR" "$APKSIGNER_JAR" "$ANDROID_JAR"; do
    if [ -z "${req:-}" ] || [ ! -f "$req" ]; then
        echo "❌ Error: Falta artefacto requerido del SDK ($req). Configura ANDROID_SDK_ROOT o local.properties." >&2
        exit 1
    fi
done

VERSION_NAME="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml | head -n 1)"
VERSION_CODE="$(sed -n 's/.*android:versionCode="\([^"]*\)".*/\1/p' AndroidManifest.xml | head -n 1)"
VERSION_NAME="${VERSION_NAME:-dev}"
VERSION_CODE="${VERSION_CODE:-0}"

echo "🚀 [1/6] Generando R.java (v${VERSION_NAME}, versionCode=${VERSION_CODE})..."
rm -rf bin/classes
mkdir -p bin/classes
"$AAPT" package -f -m \
    -J src \
    -M AndroidManifest.xml \
    -S res \
    -I "$ANDROID_JAR"

echo "☕ [2/6] Compilando clases Java..."
mapfile -t JAVA_SOURCES < <(find src -name '*.java' | sort)
"$JAVAC" -d bin/classes \
    -cp "$ANDROID_JAR" \
    -source 8 -target 8 \
    "${JAVA_SOURCES[@]}"

echo "📦 [3/6] Generando DEX (Dalvik Executable)..."
"$JAVA" -jar "$DX_JAR" --dex --output=bin/classes.dex bin/classes

echo "📑 [4/6] Empaquetando recursos base..."
"$AAPT" package -f \
    -M AndroidManifest.xml \
    -S res \
    -I "$ANDROID_JAR" \
    -F bin/app.unaligned.apk

echo "➕ [5/6] Agregando DEX y alineando APK..."
(
    cd bin
    "$AAPT" add app.unaligned.apk classes.dex
    rm -f app.aligned.apk
    "$ZIPALIGN" -v -p 4 app.unaligned.apk app.aligned.apk > /dev/null
)

echo "🔐 [6/6] Firmando APK con esquema v1/v2/v3..."
BUILD_MODE="DEBUG"
OUT_APK="ControlDeGastos_v${VERSION_NAME}_DEBUG.apk"

if [ -n "${ARGON_KEYSTORE:-}" ] && [ -f "${ARGON_KEYSTORE}" ] \
   && [ -n "${ARGON_KEY_ALIAS:-}" ] \
   && [ -n "${ARGON_KEYSTORE_PASS:-}" ] \
   && [ -n "${ARGON_KEY_PASS:-}" ]; then
    BUILD_MODE="RELEASE"
    OUT_APK="ControlDeGastos.apk"
    "$JAVA" -jar "$APKSIGNER_JAR" sign \
        --ks "$ARGON_KEYSTORE" \
        --ks-key-alias "$ARGON_KEY_ALIAS" \
        --ks-pass "env:ARGON_KEYSTORE_PASS" \
        --key-pass "env:ARGON_KEY_PASS" \
        --out "$OUT_APK" \
        bin/app.aligned.apk
    cp -f "$OUT_APK" GastosControlArgon.apk
else
    echo "⚠️  No se proporcionaron credenciales de release (ARGON_KEYSTORE/ARGON_KEY_ALIAS/ARGON_KEYSTORE_PASS/ARGON_KEY_PASS)."
    echo "⚠️  Generando APK DEBUG etiquetado: este APK NO reemplaza una instalación previa firmada con release."
    DEBUG_KS="bin/debug.keystore"
    if [ ! -f "$DEBUG_KS" ]; then
        "$KEYTOOL" -genkeypair -v \
            -keystore "$DEBUG_KS" \
            -storepass android \
            -alias androiddebugkey \
            -keypass android \
            -keyalg RSA -keysize 2048 -validity 10000 \
            -dname "CN=ArgonDebug,O=Local,C=GT" > /dev/null 2>&1
    fi
    "$JAVA" -jar "$APKSIGNER_JAR" sign \
        --ks "$DEBUG_KS" \
        --ks-key-alias androiddebugkey \
        --ks-pass pass:android \
        --key-pass pass:android \
        --out "$OUT_APK" \
        bin/app.aligned.apk
fi

if [ -n "${ARGON_APK_OUT_DIR:-}" ] && [ -d "${ARGON_APK_OUT_DIR}" ]; then
    if [ "$BUILD_MODE" = "RELEASE" ]; then
        cp -f "$OUT_APK" "${ARGON_APK_OUT_DIR}/ControlDeGastos_v${VERSION_NAME}.apk"
        cp -f "$OUT_APK" "${ARGON_APK_OUT_DIR}/ControlDeGastos.apk"
        cp -f "$OUT_APK" "${ARGON_APK_OUT_DIR}/GastosControlArgon.apk"
        echo "📍 APK copiado a: ${ARGON_APK_OUT_DIR}/ControlDeGastos_v${VERSION_NAME}.apk"
    else
        cp -f "$OUT_APK" "${ARGON_APK_OUT_DIR}/${OUT_APK}"
        echo "📍 APK DEBUG copiado a: ${ARGON_APK_OUT_DIR}/${OUT_APK}"
    fi
fi

echo "✅ ¡APK ${BUILD_MODE} (v${VERSION_NAME}, versionCode=${VERSION_CODE}) generado y firmado con éxito!"
echo "📍 Archivo: $PROJECT_DIR/$OUT_APK"
