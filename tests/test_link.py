"""JVM production protocol against an isolated temporary Unix + loopback host."""
import asyncio
import json
import os
from pathlib import Path
import socket
import sys
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "bridge"))
import host  # noqa: E402
from check import check as sample_check, probe  # noqa: E402
sys.path.insert(0,str(Path(__file__).resolve().parent))
import mcp_roundtrip  # noqa: E402


def check(value, expected):
    if value != expected:
        raise AssertionError(f"{value!r} != {expected!r}")


async def fixture(folder, descriptor, attempts):
    proc = await asyncio.create_subprocess_exec(
        "java", f"-Djava.io.tmpdir={folder}", "-cp", sys.argv[1],
        "lab.dotbridge.ChannelFixture", descriptor, str(attempts),
        stdout=asyncio.subprocess.PIPE)
    fingerprint = await line(proc)
    assert host.HEX.fullmatch(fingerprint)
    check(await line(proc), "CONNECTING")
    return proc, fingerprint


async def line(proc):
    return (await asyncio.wait_for(proc.stdout.readline(), 40)).decode().strip()


def receipt_tests():
    req = dict(op="READ",id="READ0001",name="Demo.md")
    value = "Test"
    h = host.digest(value.encode())
    good = ["RESULT", "READ0001", "READ", host.encode("Demo.md"), h, "0"*64, "4", host.encode(value)]
    check(host.receipt(req,good)["untrusted_data"], value)
    failure = ["RESULT", "READ0001", "ACCESS_DENIED", "", "", "", "0", ""]
    check(host.receipt(req,failure), {"id":"READ0001","code":"ACCESS_DENIED"})
    for packet in (good[:-1]+[host.encode("fake")], good[:6]+["3",good[-1]],
                   good[:3]+[host.encode("Other.md")]+good[4:], failure[:-1]+[host.encode(value)],
                   failure[:2]+["TEST_PASSED"]+failure[3:], failure[:2]+["UNEXPECTED"]+failure[3:],
                   good[:1]+["READ0002"]+good[2:]):
        try:
            host.receipt(req,packet)
        except ValueError:
            continue
        raise AssertionError("accepted a mismatched result")
    create = dict(req,op="CREATE",text=value)
    saved = good[:2]+["VERIFIED"]+good[3:7]+[""]
    assert "untrusted_data" not in host.receipt(create,saved)
    try:
        host.receipt(dict(create,text="Else"),saved)
    except ValueError:
        print("PASS reply type, id, file, body hashing and no error payload")
    else:
        raise AssertionError("accepted unexpected write digest")


async def probe_check():
    token = "a"*32
    enabled = dict(code="READY", rights=["PROBE"], task=token)
    calls = []

    async def rpc(_, req):
        if not calls:
            check(req, {"action": "status"})
            calls.append("status")
            return status
        check(calls, ["status"])
        check(set(req), {"action","op","id","task"})
        check((req["action"],req["op"],req["task"]),("request","PROBE",token))
        assert host.ID.fullmatch(req["id"])
        calls.append("probe")
        return response

    runtime = "Android API 29 | app storage >=1GiB | SAF none | Android Runtime | Markdown subset -> HTML | title + h1 tests | no shell"
    for status, response, expected in [
        (dict(code="NOT_CONNECTED"), None, "NOT_CONNECTED"),
        (dict(code="READY",rights=["READ"]), None, "OUT_OF_SCOPE"),
        (enabled, dict(code="ENVIRONMENT",untrusted_data=runtime), "PASS"),
        (enabled, dict(code="ENVIRONMENT",untrusted_data=runtime+"\nprivate example"), "UNRECOGNIZED_ENVIRONMENT"),
        (enabled, dict(code="TASK_CHANGED"), "TASK_CHANGED"),
    ]:
        calls.clear()
        report = await probe(None,rpc=rpc)
        check(report["code"],expected)
        check(calls, ["status","probe"] if response else ["status"])
        assert "private example" not in json.dumps(report) and token not in json.dumps(report)
        if expected == "PASS":
            check((report["folder_mode"],report["android_api"]),("none",29))
    print("PASS no-file probe, response filtering, no active task and scope refusal")


async def exercise(folder):
    state = folder / "station"
    for invalid in ("0.0.0.0", "127.0.0.2", "192.0.2.18", "::1", "localhost", "169.254.169.254"):
        try:
            host.address(invalid)
        except ValueError:
            continue
        raise AssertionError("accepted unsupported bind")
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    descriptor = host.initialize(state, "127.0.0.1", port)
    assert (state / "private.pem").stat().st_mode & 0o077 == 0
    for item in ("private.pem", "descriptor"):
        secret = state / item
        secret.chmod(0o640)
        try:
            host.Host(state)
        except ValueError:
            pass
        else:
            raise AssertionError("accepted shared file")
        finally:
            secret.chmod(0o600)
    station = host.Host(state)
    service = asyncio.create_task(station.serve())
    devices = []

    async def control(action, **kwargs):
        return await host.rpc(state, dict(action=action, **kwargs), admin=True)

    async def agent(action, **kwargs):
        return await host.rpc(state, dict(action=action, **kwargs))

    try:
        for _ in range(300):
            if (state/"control.sock").exists():
                break
            await asyncio.sleep(0.02)
        check((await agent("pair"))["code"], "OUT_OF_SCOPE")
        check((await agent("status")), {"code": "NOT_CONNECTED"})
        wrong = descriptor[:-64]+"0"*64
        proc, _ = await fixture(folder, wrong, 1)
        devices.append(proc)
        check(await line(proc), "UNTRUSTED")
        proc, _ = await fixture(folder, descriptor, 1)
        devices.append(proc)
        check(await line(proc), "NOT_PAIRED")
        check((await control("pair"))["code"], "PAIRING")
        proc, fingerprint = await fixture(folder, descriptor, 4)
        devices.append(proc)
        check(await line(proc), "COMPARE")
        check((await control("status"))["pending"], fingerprint)
        check((await control("approve", fingerprint="1"*64))["code"], "DENIED")
        check((await control("approve", fingerprint=fingerprint))["code"], "PAIRED")
        check(await line(proc), "ONLINE")
        other, _ = await fixture(folder, descriptor, 1)
        devices.append(other)
        check(await line(other), "NOT_PAIRED")
        print("PASS private listener, bad pin, closed enrollment, fingerprint comparison, wrong device, admin isolation")
        info = await agent("status")
        check(info["code"], "READY")
        assert "paired" not in info and "pending" not in info
        task = info["task"]

        async def call(op, ident, expected, **kwargs):
            result = await agent("request", task=task, id=ident, op=op, **kwargs)
            check(result["code"], expected)
            return result

        stale = await agent("request", task="0"*32, id="STALE001", op="LIST")
        check(stale["code"], "TASK_CHANGED")
        check((await call("PROBE", "ENV00001", "ENVIRONMENT"))["untrusted_data"], "JVM synthetic")
        check(await probe(state), {"code": "UNRECOGNIZED_ENVIRONMENT"})
        await call("READ", "ESCAPE01", "INVALID_FILE", name="../Demo.md")
        await call("CREATE", "ESCAPE02", "INVALID_FILE", name="A.md", text="<script>")
        data = dict(name="Demo.md", text="# Cloud\n虚构：周二看云。")
        write = await call("CREATE", "MAKE0001", "VERIFIED", **data)
        check(write["sha256"], host.digest(data["text"].encode()))
        assert "untrusted_data" not in write
        check((await call("READ", "READ0001", "READ", name="Demo.md"))["untrusted_data"], data["text"])
        await call("CREATE", "MAKE0001", "REPLAY_VERIFIED", **data)
        await call("CREATE", "MAKE0001", "ID_CONFLICT", name="Demo.md", text="changed")
        await call("OBSIDIAN", "VIEW0001", "OUT_OF_SCOPE", name="Demo.md", version=write["version"])
        await call("TEST", "TEST0001", "TEST_PASSED", name="Demo.md", version=write["version"], text="Cloud")
        await call("TEST", "TEST0002", "TEST_FAILED", name="Demo.md", version=write["version"], text="Other")
        await call("BUILD", "BUILD001", "VERIFIED", name="Demo.md", version=write["version"])
        await call("REVISE", "EDIT0001", "VERIFIED", name="Demo.md", version=write["version"], text="New")
        await call("REVISE", "EDIT0002", "REVISION_EXISTS", name="Demo.md", version=write["version"], text="Other")
        print("PASS dual signatures, scoped list/read/write, replay, conflict, test pass/fail and build")
        blocked = asyncio.create_task(call("CREATE", "CANCEL01", "CANCELLED", name="Stop.md", text="cancel me"))
        check(await line(proc), "BARRIER")
        await call("LIST", "BUSY0001", "BUSY")
        check((await agent("cancel", task=task, id="CANCEL01"))["code"], "CANCEL_REQUESTED")
        await blocked
        check((await call("LIST", "LIST0001", "LISTED"))["untrusted_data"], "Demo-vEDIT0001.md\nDemo.md")
        await mcp_roundtrip.exercise(state,task)
        report = await sample_check(state,"DEMO0123",True)
        check(report["code"],"PASS")
        check([event["code"] for event in report["events"]],
              ["VERIFIED","READ","REPLAY_VERIFIED","TEST_PASSED","VERIFIED"])
        again = await sample_check(state,"DEMO0123",True)
        check(again["code"],"PASS")
        check(again["events"][0]["code"],"REPLAY_VERIFIED")
        assert "A synthetic cloud." not in json.dumps(again) and task not in json.dumps(again)
        print("PASS fixed synthetic phone check, independent HTML comparison and replay")
        station.link.close()
        check(await line(proc), "DISCONNECTED")
        check(await line(proc), "CONNECTING")
        check(await line(proc), "ONLINE")
        await call("CREATE", "MAKE0001", "REPLAY_VERIFIED", **data)
        # A validly signed wrong sequence must terminate this transport.
        station.link.tx += 1
        await station.link.send("PING")
        check(await line(proc), "UNTRUSTED")
        check(await line(proc), "CONNECTING")
        check(await line(proc), "ONLINE")
        check((await control("forget"))["code"], "FORGOTTEN")
        check(await line(proc), "DISCONNECTED")
        check(await line(proc), "CONNECTING")
        check(await line(proc), "NOT_PAIRED")
        check((await agent("status"))["code"], "NOT_CONNECTED")
        print("PASS cancellation, busy, disconnect, reauthorization, stale sequence and revocation")
        check((await control("stop"))["code"], "STOPPING")
        await asyncio.wait_for(service, 10)
    finally:
        for device in devices:
            if device.returncode is None:
                device.terminate()
                await device.wait()
        if not service.done():
            station.stop.set()
            await service


if __name__ == "__main__":
    os.umask(0o077)
    receipt_tests()
    asyncio.run(probe_check())
    with tempfile.TemporaryDirectory(prefix="dotlab-test-") as tmp:
        asyncio.run(exercise(Path(tmp)))
