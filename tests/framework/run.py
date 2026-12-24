#!/usr/bin/env python3
"""Optional Robolectric regression. Never connects to a device. Offline unless --prepare."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
SDK = "org/robolectric/android-all-instrumented/"

def pinned(repo: Path, prepare: bool):
    for row in (HERE / "dependencies.sha256").read_text(encoding="utf-8").splitlines():
        digest, name = row.split()
        if not re.fullmatch("[0-9a-f]{64}", digest) or ".." in name or not re.fullmatch(
                r"[A-Za-z0-9][A-Za-z0-9_./-]*\.(?:jar|aar)", name):
            raise SystemExit("Unexpected dependency manifest entry")
        dest = repo / name
        if not dest.is_file() and prepare:
            host = ("https://dl.google.com/dl/android/maven2/" if name.startswith("androidx/")
                    else "https://repo.maven.apache.org/maven2/")
            dest.parent.mkdir(parents=True, exist_ok=True)
            with tempfile.TemporaryDirectory(dir=dest.parent) as work:
                part = Path(work) / "artifact"
                subprocess.run(["curl", "-q", "-fsSL", "--max-time", "900", "--retry", "4", "--proto", "=https",
                                "--proto-redir", "=https", "-o", part, host+name], check=True)
                verify(part, digest)
                part.rename(dest)
        if not dest.is_file():
            raise SystemExit("Missing pinned dependency. See tests/framework/README.md: " + name)
        verify(dest, digest)
        yield name, dest

def verify(path: Path, expected: str):
    with path.open("rb") as f:
        if hashlib.file_digest(f, "sha256").hexdigest() != expected:
            raise SystemExit("Checksum mismatch, stopping: " + path.name)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, default=ROOT / "out" / "framework-deps")
    parser.add_argument("--prepare", action="store_true",
                        help="Download missing pinned public test dependencies and exit. No app build.")
    opts = parser.parse_args()
    repo = opts.repo.resolve()
    deps = list(pinned(repo, opts.prepare))
    print("Pinned public test artifacts verified:", len(deps), flush=True)
    if opts.prepare:
        return
    platform = Path(os.environ["ANDROID_HOME"]) / "platforms/android-35/android.jar"
    if not platform.is_file():
        raise SystemExit("Missing Android SDK Platform 35")
    (ROOT / "out").mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=ROOT / "out") as t:
        work = Path(t)
        classes, sdks = work / "classes", work / "sdks"
        classes.mkdir()
        sdks.mkdir()
        cp = []
        for name, path in deps:
            if name.startswith(SDK):
                try:
                    (sdks / path.name).symlink_to(path)
                except OSError:
                    shutil.copyfile(path, sdks / path.name)
            elif path.suffix == ".aar":
                jar = work / (path.stem + ".jar")
                with zipfile.ZipFile(path) as f:
                    jar.write_bytes(f.read("classes.jar"))
                cp.append(jar)
            else:
                cp.append(path)
        cp.append(platform)
        paths = os.pathsep.join(map(str, cp))
        src = sorted((ROOT / "app/src/main/java").rglob("*.java")) + sorted(HERE.glob("*.java"))
        subprocess.run(["javac", "-J-XX:ActiveProcessorCount=2", "--release", "11", "-encoding",
                        "UTF-8", "-cp", paths, "-d", classes, *src], check=True)
        # Robolectric's descriptor shim needs access to java.io in this disposable test VM.
        subprocess.run(["java", "--add-opens=java.base/java.io=ALL-UNNAMED",
                        "-XX:ActiveProcessorCount=2", "-Xmx1600m",
                        f"-Djava.io.tmpdir={work}", f"-Duser.home={work}", "-Drobolectric.offline=true",
                        f"-Drobolectric.dependency.dir={sdks}", "-Drobolectric.graphicsMode=LEGACY",
                        "-cp", str(classes) + os.pathsep + paths, "org.junit.runner.JUnitCore",
                        "lab.dotbridge.FrameTest", "lab.dotbridge.ProviderTest"], check=True, cwd=work)

if __name__ == "__main__":
    main()
