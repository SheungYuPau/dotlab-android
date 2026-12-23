#!/usr/bin/env bash
# Linux, Android SDK Platform 35, Build Tools 35.0.0, JDK 21, Python 3.11+.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ $# -gt 1 || ( $# -eq 1 && $1 != --alpha ) ]]; then
  echo "Usage: bash tools/ci.sh [--alpha]" >&2
  exit 2
fi
export LC_ALL=C.UTF-8 TZ=UTC
python3 -I -B tests/test_attribution.py
python3 -I -B tests/test_alpha.py
bash tools/test.sh
if [[ ${1:-} == --alpha ]]; then
  manifest="$PWD/release/sdk-linux.sha256"
  (cd "${ANDROID_HOME:?}" && sha256sum -c "$manifest")
fi
bash tools/build.sh --unsigned
cp out/DotLab-unsigned.apk out/rebuild-1.apk
bash tools/build.sh --unsigned
cmp out/rebuild-1.apk out/DotLab-unsigned.apk
echo "Two unsigned builds are byte-identical."
if [[ ${1:-} == --alpha ]]; then
  python3 -I tools/verify_apk.py
fi
