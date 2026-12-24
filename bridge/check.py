#!/usr/bin/env python3
"""Probe a paired Android runtime or write a fixed fictional note and optional static page."""
import argparse
import asyncio
import json
from pathlib import Path
import re
import secrets
import sys
import time

sys.path.insert(0, str(Path(__file__).resolve().parent))
import host  # noqa: E402


async def probe(state: Path, rpc=host.rpc) -> dict:
    """Use only the task's PROBE right. Never enumerate the folder or print free-form input."""
    start = time.monotonic()
    info = await rpc(state, {"action": "status"})
    if info["code"] != "READY":
        return {"code": "HOST_UNAVAILABLE" if info["code"] == "HOST_UNAVAILABLE" else "NOT_CONNECTED"}
    if "PROBE" not in info["rights"]:
        return {"code": "OUT_OF_SCOPE"}
    reply = await rpc(state, dict(action="request", task=info["task"], op="PROBE",
                                  id="PROBE" + secrets.token_hex(6).upper()))
    if reply["code"] != "ENVIRONMENT":
        known = host.ERRORS | {"NOT_CONNECTED", "TASK_CHANGED", "HOST_UNAVAILABLE"}
        return {"code": reply["code"] if reply["code"] in known else "UNEXPECTED_REPLY"}
    fields = re.fullmatch(
        r"Android API ([1-9][0-9]{1,2}) \| app storage (>=1GiB|100MiB-1GiB|<100MiB|unknown)"
        r" \| SAF (none|read|read\+create) \| Android Runtime \| Markdown subset -> HTML"
        r" \| title \+ h1 tests \| no shell", reply.get("untrusted_data", ""))
    if fields is None:
        return {"code": "UNRECOGNIZED_ENVIRONMENT"}
    return dict(code="PASS", android_api=int(fields[1]), app_storage=fields[2], folder_mode=fields[3],
                runtime="Android Runtime", build="Markdown subset -> HTML", tests=["title", "h1"],
                elapsed_ms=round(1000 * (time.monotonic() - start)))


async def check(state: Path, sample: str, build: bool, rpc=host.rpc) -> dict:
    host.require(re.fullmatch("[A-Z0-9]{8}", sample))
    events = []
    start = time.monotonic()

    def finish(code):
        return dict(code=code, events=events, elapsed_ms=round(1000 * (time.monotonic() - start)))

    info = await rpc(state, {"action": "status"})
    if info["code"] != "READY":
        return finish("NOT_CONNECTED")
    needed = {"READ", "CREATE"} | ({"BUILD"} if build else set())
    if not needed <= set(info["rights"]):
        return finish("OUT_OF_SCOPE")
    task = info["task"]
    name = "Orbit-" + sample + ".md"
    title = "Orbit " + sample
    content = "# " + title + "\nA synthetic cloud."
    expected = host.digest(content.encode())

    async def invoke(op, **kwargs):
        message = dict(action="request", task=task, id=op + sample, name=name, op=op, **kwargs)
        before = time.monotonic()
        result = await rpc(state, message)
        code = result["code"]
        events.append(dict(op=op, code=code, ms=round(1000 * (time.monotonic() - before))))
        return result

    first = await invoke("CREATE", text=content)
    if first["code"] not in host.PUBLISHED:
        return finish(first["code"])
    if first["sha256"] != expected:
        return finish("MISMATCH")
    read = await invoke("READ")
    if read["code"] != "READ":
        return finish(read["code"])
    if (read.get("untrusted_data") != content or read["version"] != first["version"]
            or read["sha256"] != expected):
        return finish("MISMATCH")
    repeated = await invoke("CREATE", text=content)
    if repeated["code"] != "REPLAY_VERIFIED" or repeated.get("version") != first["version"]:
        return finish("REPLAY_NOT_CONFIRMED")
    if build:
        test = await invoke("TEST", version=read["version"], text=title)
        if test["code"] != "TEST_PASSED":
            return finish(test["code"])
        page = await invoke("BUILD", version=read["version"])
        if page["code"] not in host.PUBLISHED:
            return finish(page["code"])
        html = (f'<html><head><meta charset="utf-8"/><title>{title}</title></head><body><h1>{title}</h1>'
                '\n<p>A synthetic cloud.</p></body></html>\n')
        if page["sha256"] != host.digest(html.encode()) or page["bytes"] != len(html):
            return finish("BUILD_MISMATCH")
    return dict(finish("PASS"), file=name, sha256=expected, bytes=len(content))


def options(description):
    parser = argparse.ArgumentParser(description=description)
    parser.add_argument("--state", type=Path, default=host.DEFAULT)
    choice = parser.add_mutually_exclusive_group(required=True)
    choice.add_argument("--probe", action="store_true", help="Check Android runtime only. No file operations.")
    choice.add_argument("--sample", help="Write a sample. Use a fresh ID of 8 uppercase letters or digits.")
    parser.add_argument("--build", action="store_true", help="also test and build one static HTML file")
    args = parser.parse_args()
    if args.probe and args.build:
        parser.error("--build needs --sample")
    if args.sample is not None and not re.fullmatch("[A-Z0-9]{8}", args.sample):
        parser.error("Use exactly eight uppercase ASCII letters or digits.")
    return args


if __name__ == "__main__":
    args = options(__doc__)
    try:
        report = asyncio.run(probe(args.state) if args.probe else check(args.state, args.sample, args.build))
    except Exception:
        if args.probe:
            sys.exit("PROBE_UNAVAILABLE. Check that the trusted host and phone task are active.")
        sys.exit("UNCERTAIN. Inspect the host and sample before repeating the identical request.")
    print(json.dumps(report, indent=2))
    sys.exit(0 if report["code"] == "PASS" else 1)
