#!/usr/bin/env python3
"""Check the immutable alpha APK against a local unsigned rebuild and pinned metadata."""
from argparse import ArgumentParser
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
META = json.loads((ROOT / "release/alpha.json").read_text(encoding="utf-8"))
PAYLOAD = {"AndroidManifest.xml", "classes.dex", "resources.arsc", "res/drawable/icon.xml"}
SIGNATURES = {"META-INF/PILOT.RSA", "META-INF/PILOT.SF", "META-INF/MANIFEST.MF"}


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def android_tool(tool, *args):
    program = Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0" / tool
    return subprocess.check_output([program, *args], text=True, encoding="utf-8")


def contents(path, expected):
    with ZipFile(path) as apk:
        names = apk.namelist()
        require(len(names) == len(expected) and set(names) == expected,
                "Unexpected, duplicate or missing APK entries")
        require(not apk.comment and apk.testzip() is None, "Unexpected ZIP metadata or bad CRC")
        return {name: apk.read(name) for name in PAYLOAD}


def manifest(path):
    android_tool("zipalign", "-c", "4", path)
    perms = android_tool("aapt2", "dump", "permissions", path)
    expected = ["INTERNET", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_DATA_SYNC", "POST_NOTIFICATIONS"]
    require(META["package"] == "lab.dotbridge.pilot"
            and perms.splitlines() == ["package: lab.dotbridge.pilot"] + [
                f"uses-permission: name='android.permission.{p}'" for p in expected],
            "Unexpected package or permissions")
    info = android_tool("aapt2", "dump", "badging", path).splitlines()
    prefix = ("package: name='{package}' versionCode='{versionCode}' "
              "versionName='{versionName}'").format(**META)
    require(info[0].startswith(prefix) and f"minSdkVersion:'{META['minSdk']}'" in info
            and f"targetSdkVersion:'{META['targetSdk']}'" in info, "Wrong version or SDK")
    xml = android_tool("aapt2", "dump", "xmltree", "--file", "AndroidManifest.xml", path)
    for field in ("allowBackup", "debuggable", "usesCleartextTraffic"):
        require(re.search(r":" + field + r"\(0x[0-9a-f]+\)=false\b", xml),
                "Missing safety flag " + field)
    require(xml.count("E: activity ") == 3 and xml.count("E: service ") == 1
            and xml.count("E: uses-permission ") == 4 and xml.count("E: queries ") == 1
            and xml.count("E: provider ") == 1 and xml.count("E: package ") == 1
            and xml.count("E: intent-filter ") == 2 and xml.count("E: action ") == 2
            and not re.search(r"E: (receiver|activity-alias|uses-permission-.+?) ", xml),
            "Unexpected component or manifest query")
    for text in ("lab.dotbridge.MainActivity", "lab.dotbridge.ShareActivity", "lab.dotbridge.Pilot",
                 "lab.dotbridge.TreePicker", "lab.dotbridge.BridgeService", "com.android.externalstorage.documents", "md.obsidian",
                 "android.intent.action.MAIN", "android.intent.action.SEND", "text/plain"):
        require(f'="{text}"' in xml, "Unexpected component, action or query")
    require(re.findall(r":exported\(0x[0-9a-f]+\)=(true|false)", xml) == ["true", "true", "false", "false"]
            and re.search(r":foregroundServiceType\(0x[0-9a-f]+\)=0x00000001\b", xml),
            "Service must be private and limited to dataSync")


def verify(unsigned, signed=None):
    unsigned = unsigned.resolve()
    require(digest(unsigned) == META["unsignedSha256"], "Unsigned APK digest mismatch")
    original = contents(unsigned, PAYLOAD)
    manifest(unsigned)
    print("Unsigned SHA-256", digest(unsigned))
    if signed is None:
        return
    signed = signed.resolve()
    require(signed.stat().st_size == META["apkBytes"] and digest(signed) == META["apkSha256"],
            "Wrong alpha APK size or SHA-256")
    certs = android_tool("apksigner", "verify", "--verbose", "--print-certs", signed)
    require("Verified using v3 scheme (APK Signature Scheme v3): true" in certs
            and "Number of signers: 1" in certs.splitlines()
            and re.findall(r"^Signer #\d+ certificate SHA-256 digest: (\w+)$",
                           certs, re.MULTILINE) == [META["signerSha256"]],
            "Unexpected signature or signer")
    manifest(signed)
    require(contents(signed, PAYLOAD | SIGNATURES) == original, "Signed payload differs")
    print("Signed SHA-256", digest(signed))
    print("APK v3 signer SHA-256", META["signerSha256"])
    print("All four payloads match. Network, dataSync foreground service and notifications only.")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("apk", nargs="?", type=Path, help="also verify a downloaded alpha APK")
    parser.add_argument("--unsigned", type=Path, default=ROOT / "out/DotLab-unsigned.apk")
    args = parser.parse_args()
    verify(args.unsigned, args.apk)
