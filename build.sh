#!/data/user/0/ai.antigem/files/usr/bin/bash
# Build TeleBackup.apk without Gradle (aapt2 + javac + d8 + apksigner).
set -e
set -o pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
PREFIX="${PREFIX:-/data/data/ai.antigem/files/usr}"
if [ -d "$PREFIX/lib/jvm/java-17-openjdk" ]; then
    export JAVA_HOME="$PREFIX/lib/jvm/java-17-openjdk"
    export PATH="$JAVA_HOME/bin:$PATH"
fi
SDK="$HOME/.android-sdk"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
KS="$HOME/.android/telebackup.jks"
OUT="$ROOT/build"
AAPT2="$(command -v aapt2)"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "==> aapt2 compile"
"$AAPT2" compile --dir "$ROOT/res" -o "$OUT/res.zip"

echo "==> aapt2 link"
"$AAPT2" link \
    -o "$OUT/unsigned.apk" \
    -I "$ANDROID_JAR" \
    --manifest "$ROOT/AndroidManifest.xml" \
    "$OUT/res.zip" \
    --java "$OUT/gen" \
    --min-sdk-version 23 \
    --target-sdk-version 34 \
    --version-code 3 \
    --version-name 1.2

echo "==> javac"
find "$OUT/gen" "$ROOT/src" -name "*.java" > "$OUT/sources.txt"
if ! javac -source 11 -target 11 -encoding UTF-8 \
    -classpath "$ANDROID_JAR" \
    -d "$OUT/classes" \
    @"$OUT/sources.txt" > "$OUT/javac.log" 2>&1; then
    cat "$OUT/javac.log"
    exit 1
fi

echo "==> d8"
find "$OUT/classes" -name "*.class" > "$OUT/classes.txt"
bash "$BT/d8" --min-api 23 --lib "$ANDROID_JAR" --output "$OUT/dex" @"$OUT/classes.txt"

echo "==> add classes.dex"
python3 - "$OUT/unsigned.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
print("classes.dex added")
PY

echo "==> align"
python3 "$ROOT/tools/align.py" "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ ! -f "$KS" ]; then
    echo "==> keystore"
    mkdir -p "$(dirname "$KS")"
    keytool -genkeypair -keystore "$KS" -alias tb -keyalg RSA -keysize 2048 \
        -validity 10950 -storepass android -keypass android \
        -dname "CN=TeleBackup,O=AntiGem,C=BD" >/dev/null 2>&1
fi

echo "==> apksigner"
apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
    --out "$ROOT/TeleBackup.apk" "$OUT/aligned.apk"
apksigner verify --print-certs "$ROOT/TeleBackup.apk" | head -4

echo "==> done"
ls -lh "$ROOT/TeleBackup.apk"
"$AAPT2" dump badging "$ROOT/TeleBackup.apk" | head -6
