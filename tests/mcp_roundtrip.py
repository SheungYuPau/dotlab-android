"""Run the real private stdio adapter with the SDK, not a transport double."""
import json
from pathlib import Path
import sys
import tempfile

from mcp import ClientSession, StdioServerParameters
from mcp.client.stdio import stdio_client


async def exercise(state, task):
    root = Path(__file__).resolve().parents[1]
    server = StdioServerParameters(command=sys.executable,
                                   args=["-IB", str(root / "bridge/mcp_server.py"), "--state", str(state)])
    body = "# Observatory\nSynthetic witness."
    file = "Pacific.md"
    with tempfile.TemporaryFile(mode="w+") as quiet:
        async with stdio_client(server, errlog=quiet) as (reader, writer):
            async with ClientSession(reader, writer) as api:
                await api.initialize()
                available = (await api.list_tools()).tools
                assert len(available) == 10
                assert {x.name for x in available} == {
                    "phone_status", "inspect_environment", "list_files", "read_file", "create_file",
                    "new_revision", "build_page", "test_page", "suggest_action", "cancel_request"
                }
                for item in available:
                    if item.name in ("read_file", "list_files", "inspect_environment", "phone_status", "test_page"):
                        assert item.annotations.readOnlyHint
                    else:
                        assert not item.annotations.readOnlyHint

                async def call(tool, code, **args):
                    result = await api.call_tool(tool, args)
                    assert not result.isError
                    reply = result.structuredContent or json.loads(result.content[0].text)
                    assert reply["code"] == code, (tool, reply.get("code"))
                    return reply

                info = await call("phone_status", "READY")
                assert info["task"] == task and "paired" not in info
                req = dict(task=task, request_id="STDIO001", name=file, text=body)
                write = await call("create_file", "VERIFIED", **req)
                assert "untrusted_data" not in write
                replay = await call("create_file", "REPLAY_VERIFIED", **req)
                assert replay["version"] == write["version"]
                filename = dict(name=file, task=task)
                data = await call("read_file", "READ", **filename, request_id="STDIO002")
                assert data["untrusted_data"] == body
                await call("suggest_action", "OUT_OF_SCOPE", **filename, request_id="STDIO003",
                           adapter="SHARE", version=data["version"])
                await call("read_file", "INVALID_FILE", request_id="STDIO004", name="../outside.md", task=task)
                await call("read_file", "BAD_REQUEST", request_id="x", **filename)
                await call("read_file", "TASK_CHANGED", request_id="STDIO005", name=file, task="f"*32)
                await call("cancel_request", "BAD_REQUEST", request_id="x", task=task)
                await call("cancel_request", "BAD_REQUEST", request_id="STDIO006", task="unpaired")
                await call("cancel_request", "NOT_PENDING", request_id="STDIO006", task=task)
        quiet.seek(0)
        errors = quiet.read()
        assert all(value not in errors for value in (body, file, "Synthetic witness.", task, str(state)))
    print("PASS SDK stdio discovery, paired create/read/replay, scope, bad task, no payload in stderr")
