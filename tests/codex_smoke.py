#!/usr/bin/env python3
"""Opt-in local Codex CLI transport check using the probe or fixed sample from bridge/check.py."""
import asyncio
import json
import os
from pathlib import Path
import shutil
import sys
import tempfile

BRIDGE = Path(__file__).resolve().parents[1] / "bridge"
sys.path.insert(0, str(BRIDGE))
import check  # noqa: E402


async def exercise(binary: Path, base: Path, state: Path, sample: str | None, build: bool) -> dict:
    config = base / "codex"
    config.mkdir(mode=0o700)
    args = ["-IB", str(BRIDGE / "mcp_server.py"), "--state", str(state)]
    quote = lambda value: json.dumps(value, ensure_ascii=False)
    (config / "config.toml").write_text(
        "check_for_update_on_startup = false\n[analytics]\nenabled = false\n"
        f"[mcp_servers.dotlab]\ncommand = {quote(sys.executable)}\nargs = {quote(args)}\n"
        "startup_timeout_sec = 90\ntool_timeout_sec = 115\n", encoding="utf-8")
    env = dict(HOME=str(base), CODEX_HOME=str(config), LANG="C.UTF-8", PATH=os.environ["PATH"])
    pipes = asyncio.subprocess
    proc = await asyncio.create_subprocess_exec(
        str(binary), "app-server", "--listen", "stdio://", cwd=base, env=env,
        stdin=pipes.PIPE, stdout=pipes.PIPE, stderr=pipes.DEVNULL, limit=1024 * 1024)
    seq = 0

    async def call(method, params, notify=False):
        nonlocal seq
        seq += 1
        packet = dict(method=method, params=params)
        if not notify:
            packet["id"] = seq
        proc.stdin.write((json.dumps(packet) + "\n").encode())
        await proc.stdin.drain()
        if notify:
            return
        async with asyncio.timeout(135):
            while True:
                message = json.loads(await proc.stdout.readline())
                if "method" in message and "id" in message:
                    raise ValueError("Interactive approval required")
                if message.get("id") == seq:
                    return message["result"]

    try:
        await call("initialize", dict(clientInfo=dict(name="dotlab_smoke", version="0.2.0-alpha.1"),
                                      capabilities=dict(experimentalApi=True)))
        await call("initialized", {}, notify=True)
        thread = await call("thread/start", dict(ephemeral=True, cwd=str(base), sandbox="read-only"))

        async def via_cli(_, message):
            if message["action"] == "status":
                method, fields = "phone_status", {}
            elif message["op"] == "PROBE":
                method = "inspect_environment"
                fields = dict(task=message["task"], request_id=message["id"])
            else:
                op = message["op"]
                method = dict(CREATE="create_file", READ="read_file", TEST="test_page", BUILD="build_page")[op]
                fields = dict(task=message["task"], request_id=message["id"], name=message["name"])
                if op in ("BUILD", "TEST"):
                    fields["version"] = message["version"]
                if op == "CREATE":
                    fields["text"] = message["text"]
                if op == "TEST":
                    fields["expected_title"] = message["text"]
            result = await call("mcpServer/tool/call", dict(threadId=thread["thread"]["id"],
                                 server="dotlab", tool=method, arguments=fields))
            if result.get("isError"):
                raise ValueError("Transport error")
            return result.get("structuredContent") or json.loads(result["content"][0]["text"])

        if sample is None:
            return await check.probe(state, rpc=via_cli)
        return await check.check(state, sample, build, rpc=via_cli)
    finally:
        proc.stdin.close()
        try:
            await asyncio.wait_for(proc.wait(), timeout=8)
        except TimeoutError:
            proc.terminate()
            await proc.wait()


if __name__ == "__main__":
    opts = check.options(__doc__)
    program = shutil.which("codex")
    if not program:
        sys.exit("Requires an installed Codex CLI.")
    try:
        with tempfile.TemporaryDirectory(prefix="pilot-client-") as tmp:
            report = asyncio.run(exercise(Path(program).absolute(), Path(tmp), opts.state.resolve(),
                                          opts.sample, opts.build))
    except Exception:
        if opts.probe:
            sys.exit("PROBE_UNAVAILABLE. Check CLI support, approvals and the current task.")
        sys.exit("UNCERTAIN. Check client compatibility, approval prompts and files before retrying the same ID.")
    print(json.dumps(report, indent=2))
    sys.exit(0 if report["code"] == "PASS" else 1)
