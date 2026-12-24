#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
export LC_ALL=C.UTF-8
mkdir -p out
tmp="$(mktemp -d out/test.XXXXXXXX)"
trap 'python3 -c "import shutil,sys;shutil.rmtree(sys.argv[1])" "$tmp"' EXIT
javac --release 11 -encoding UTF-8 -Xlint:all,-options -Werror -d "$tmp" \
    app/src/main/java/lab/dotbridge/{NoteEngine,Workspace,MiniSite,Channel}.java tests/java/lab/dotbridge/*.java
java -Djava.io.tmpdir="$tmp" -cp "$tmp" lab.dotbridge.EngineTest
java -Djava.io.tmpdir="$tmp" -cp "$tmp" lab.dotbridge.WorkspaceTest
python3 -B tests/test_receipts.py
