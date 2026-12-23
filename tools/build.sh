#!/usr/bin/env bash
# Builds a test-only APK from platform libraries. No network, Gradle, or signing service.
set -euo pipefail
umask 077
if [[ $# -gt 1 || ( $# -eq 1 && $1 != --unsigned ) ]]; then
  echo "Usage: bash tools/build.sh [--unsigned]" >&2
  exit 2
fi
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME to Android SDK with platform 35 and Build Tools 35.0.0}"
bt="$ANDROID_HOME/build-tools/35.0.0"
platform="$ANDROID_HOME/platforms/android-35/android.jar"
for f in aapt2 d8 zipalign apksigner; do
  [[ -x "$bt/$f" ]] || { echo "Missing Android Build Tool $f" >&2; exit 2; }
done
[[ -r "$platform" ]] || { echo "Missing android-35" >&2; exit 2; }
export LC_ALL=C.UTF-8 TZ=UTC
mkdir -p out
tmp="$(mktemp -d out/build.XXXXXXXX)"
trap 'python3 -c "import shutil,sys;shutil.rmtree(sys.argv[1])" "$tmp"' EXIT
mkdir -p "$tmp"/{classes,dex}
main=app/src/main
"$bt/aapt2" compile --dir "$main/res" -o "$tmp/res.zip"
"$bt/aapt2" link -I "$platform" --manifest "$main/AndroidManifest.xml" \
  -o "$tmp/resources.apk" "$tmp/res.zip"
find "$main/java" -name '*.java' | LC_ALL=C sort > "$tmp/sources"
javac --release 8 -Xlint:all,-options -Werror -encoding UTF-8 -g:source,lines \
  -cp "$platform" -d "$tmp/classes" "@$tmp/sources"
jar --create --file "$tmp/all.jar" -C "$tmp/classes" .
"$bt/d8" --release --min-api 29 --lib "$platform" --output "$tmp/dex" "$tmp/all.jar"
python3 - "$tmp" <<'PY'
import sys
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_STORED
tmp=Path(sys.argv[1])
with ZipFile(tmp/"resources.apk") as src, ZipFile(tmp/"combined.apk","w") as dst:
    files={p:src.read(p) for p in src.namelist()}
    files["classes.dex"]=(tmp/"dex/classes.dex").read_bytes()
    for name,data in sorted(files.items()):
        dst.writestr(ZipInfo(name,(2000,1,1,0,0,0)), data, ZIP_STORED)
PY
"$bt/zipalign" -f 4 "$tmp/combined.apk" "$tmp/aligned.apk"
"$bt/zipalign" -c 4 "$tmp/aligned.apk"
cp "$tmp/aligned.apk" out/DotLab-unsigned.apk
if [[ ${1:-} == --unsigned ]]; then
  sha256sum out/DotLab-unsigned.apk
  exit 0
fi
# A new local disposable key per invocation. This is not an update or a release key.
set +x
TEMP_PASS="$(python3 -c 'import secrets;print(secrets.token_hex(24))')"
export TEMP_PASS
keytool -genkeypair -keystore "$tmp/ephemeral.p12" -storetype PKCS12 -alias pilot \
  -keyalg RSA -keysize 3072 -validity 90 -dname 'CN=DotLab local test only' \
  -storepass:env TEMP_PASS -keypass:env TEMP_PASS >/dev/null
"$bt/apksigner" sign --ks "$tmp/ephemeral.p12" --ks-pass env:TEMP_PASS \
  --key-pass env:TEMP_PASS --v4-signing-enabled false \
  --out out/DotLab-test.apk "$tmp/aligned.apk"
unset TEMP_PASS
"$bt/apksigner" verify --verbose --print-certs out/DotLab-test.apk
"$bt/aapt2" dump permissions out/DotLab-test.apk > out/permissions.txt
cat out/permissions.txt
if grep -Eq '(uses-permission|^permission:)' out/permissions.txt; then
  echo "Unexpected manifest permission" >&2
  exit 2
fi
sha256sum out/DotLab-unsigned.apk out/DotLab-test.apk
