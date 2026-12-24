#!/usr/bin/env bash
# A loopback-only JVM/host interoperability test. Does not use Android or existing host state.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
mkdir -p out
tmp="$(mktemp -d out/link.XXXXXXXX)"
trap 'python3 -c "import shutil,sys;shutil.rmtree(sys.argv[1])" "$tmp"' EXIT
javac --release 11 -encoding UTF-8 -Xlint:all,-options -Werror -d "$tmp" \
  app/src/main/java/lab/dotbridge/{NoteEngine,Workspace,MiniSite,Channel}.java \
  tests/java/lab/dotbridge/*.java
python3 -IB tests/test_link.py "$tmp"
