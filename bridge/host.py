#!/usr/bin/env python3
"""DotLab's private, single-principal companion. POSIX, Python 3.11+ and cryptography."""
from __future__ import annotations

import argparse
import asyncio
import base64
import contextlib
import datetime as dt
import hashlib
import ipaddress
import json
import os
from pathlib import Path
import re
import secrets
import ssl
import stat
import struct
import sys
import time

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization as enc
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID

MAX = 32768
OPERATIONS = {"PROBE", "LIST", "READ", "CREATE", "REVISE", "BUILD", "TEST", "OBSIDIAN", "SHARE"}
RIGHTS = OPERATIONS - {"TEST"}
DEFAULT = Path.home() / ".local" / "state" / "dotlab-pilot"
ID = re.compile(r"[A-Z0-9]{8,24}")
HEX = re.compile(r"[0-9a-f]{64}")
SHORT = re.compile(r"[0-9a-f]{32}")
ALLOWED = tuple(map(ipaddress.ip_network, ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")))


def address(value: str) -> ipaddress.IPv4Address:
    ip = ipaddress.IPv4Address(value)
    if str(ip) == "127.0.0.1" or any(ip in subnet for subnet in ALLOWED):
        return ip
    raise ValueError("Use loopback or a private IPv4 address")


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def pack(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).decode("ascii").rstrip("=")


def unpack(text: str) -> bytes:
    data = base64.urlsafe_b64decode(text + "=" * (-len(text) % 4))
    if pack(data) != text:
        raise ValueError("invalid encoding")
    return data


def encode(text: str) -> str:
    return pack(text.encode("utf-8"))


def decode(text: str) -> str:
    return unpack(text).decode("utf-8")


def pubbytes(key: ec.EllipticCurvePublicKey) -> bytes:
    return key.public_bytes(enc.Encoding.DER, enc.PublicFormat.SubjectPublicKeyInfo)


def require(valid: bool) -> None:
    if not valid:
        raise ValueError("invalid input")


def check_dir(state: Path) -> None:
    fs = state.lstat()
    require(stat.S_ISDIR(fs.st_mode) and fs.st_uid == os.getuid() and fs.st_mode & 0o077 == 0)


def private_file(path: Path) -> Path:
    fs = path.lstat()
    require(stat.S_ISREG(fs.st_mode) and fs.st_uid == os.getuid() and
            fs.st_nlink == 1 and fs.st_mode & 0o077 == 0)
    return path


def exclusive(path: Path, contents: bytes) -> None:
    with os.fdopen(os.open(path, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), "wb") as stream:
        stream.write(contents)
        stream.flush()
        os.fsync(stream.fileno())


def initialize(state: Path, listen: str, port: int) -> str:
    ip = address(listen)
    require(1024 <= port <= 65535)
    state.mkdir(mode=0o700, parents=True, exist_ok=False)
    check_dir(state)
    private = ec.generate_private_key(ec.SECP256R1())
    subject = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "DotLab private host")])
    now = dt.datetime.now(dt.timezone.utc)
    cert = (x509.CertificateBuilder().subject_name(subject).issuer_name(subject)
            .serial_number(x509.random_serial_number()).public_key(private.public_key())
            .not_valid_before(now - dt.timedelta(days=1)).not_valid_after(now + dt.timedelta(days=180))
            .add_extension(x509.SubjectAlternativeName([x509.IPAddress(ip)]), critical=False)
            .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
            .sign(private, hashes.SHA256()))
    exclusive(state / "private.pem", private.private_bytes(
        enc.Encoding.PEM, enc.PrivateFormat.PKCS8, enc.NoEncryption()))
    exclusive(state / "host.pem", cert.public_bytes(enc.Encoding.PEM))
    descriptor = f"D2|{ip}|{port}|{digest(cert.public_bytes(enc.Encoding.DER))}"
    exclusive(state / "descriptor", descriptor.encode("ascii"))
    return descriptor


async def read_frame(reader: asyncio.StreamReader, limit: int = MAX) -> str:
    (n,) = struct.unpack("!I", await reader.readexactly(4))
    require(0 < n <= limit)
    return (await reader.readexactly(n)).decode("ascii")


async def write_frame(writer: asyncio.StreamWriter, text: str, limit: int = MAX) -> None:
    data = text.encode("ascii")
    require(0 < len(data) <= limit)
    writer.write(struct.pack("!I", len(data)) + data)
    await asyncio.wait_for(writer.drain(), 10)


def pairs(items):
    result = {}
    for key, value in items:
        require(key not in result)
        result[key] = value
    return result


def parse_json(raw: str) -> dict:
    obj = json.loads(raw, object_pairs_hook=pairs)
    require(isinstance(obj, dict) and all(isinstance(v, str) for v in obj.values()))
    return obj


def fields(req: dict) -> list[str]:
    require({"id", "op", "task"} <= set(req) <= {"id", "op", "name", "version", "text", "task"})
    require(all(isinstance(value, str) for value in req.values()) and SHORT.fullmatch(req["task"]))
    ident, op = req["id"], req["op"]
    require(isinstance(ident, str) and ID.fullmatch(ident) is not None and op in OPERATIONS)
    name, version, text = (req.get(k, "") for k in ("name", "version", "text"))
    require(isinstance(name, str) and len(name) <= 128 and (not version or HEX.fullmatch(version)))
    require(isinstance(text, str) and len(text.encode("utf-8")) <= 16384)
    return ["REQUEST", ident, op, encode(name), version, encode(text)]


ERRORS = set("""
BAD_REQUEST APPROVAL_REQUIRED TARGET_DENIED NOT_EMPTY ID_CONFLICT UNCERTAIN MISSING_OR_MOVED
MISMATCH ACCESS_DENIED IO_ERROR JOURNAL_ERROR NOT_VERIFIED PROVIDER_DENIED LOCATION_DENIED
DIRECTORY_TOO_LARGE INVALID_FILE TOO_LARGE OUT_OF_SCOPE STALE_BASE REVISION_EXISTS CANCELLED
EXPIRED BUSY SESSION_LIMIT
""".split())
PUBLISHED = {"VERIFIED", "REPLAY_VERIFIED", "RECOVERED"}
ACCEPTED = {
    "PROBE": {"ENVIRONMENT"}, "LIST": {"LISTED"}, "READ": {"READ"},
    "CREATE": PUBLISHED, "REVISE": PUBLISHED, "BUILD": PUBLISHED,
    "TEST": {"TEST_PASSED", "TEST_FAILED"}, "OBSIDIAN": {"PENDING_USER"}, "SHARE": {"PENDING_USER"}
}


def receipt(request: dict, packet: list[str]) -> dict:
    """Accept only the result shape and data requested. Error replies carry no content."""
    kind, ident, code, name, sha, version, size, data = packet
    op = request["op"]
    require(kind == "RESULT" and ident == request["id"] and (code in ERRORS or code in ACCEPTED[op]))
    require(re.fullmatch(r"0|[1-9][0-9]{0,4}", size) and int(size) <= 16384)
    reply = {"id": ident, "code": code}
    if code in PUBLISHED or code in {"READ", "PENDING_USER"}:
        filename = request["name"]
        if op in ("REVISE", "BUILD"):
            stem, ext = filename.rsplit(".", 1)
            filename = f"{stem}-v{ident}.{ext}" if op == "REVISE" else f"{stem}-{ident}.html"
        require(decode(name) == filename and HEX.fullmatch(sha) and HEX.fullmatch(version) and int(size) > 0)
        if code == "PENDING_USER":
            require(version == request["version"])
        reply.update(name=filename, sha256=sha, version=version, bytes=int(size))
    else:
        require(not name and not sha and not version and size == "0")
    if code in {"LISTED", "ENVIRONMENT", "READ"}:
        value = decode(data)
        require(len(value.encode()) <= 16384)
        if value:
            reply["untrusted_data"] = value
    else:
        require(not data)
    if code == "READ" or (code in PUBLISHED and op in {"CREATE", "REVISE"}):
        expected = (value if code == "READ" else request["text"]).encode()
        require(len(expected) == int(size) and digest(expected) == sha)
    return reply


class Link:
    """Session bound to a random challenge in each direction, task and pinned certificate."""

    def __init__(self, reader, writer, key, remote_key, binding: str, task: str, rights: str):
        self.reader, self.writer, self.key, self.remote = reader, writer, key, remote_key
        self.binding, self.task, self.rights = binding, task, rights
        self.tx = self.rx = 0
        self.pending = None
        self.waiting = None
        self.lock = asyncio.Lock()
        self.closed = False

    async def send(self, *values: str) -> None:
        async with self.lock:
            require(not self.closed)
            self.tx += 1
            payload = "|".join((str(self.tx), *values))
            signed = (self.binding + "|H|" + payload).encode("ascii")
            signature = self.key.sign(signed, ec.ECDSA(hashes.SHA256()))
            await write_frame(self.writer, payload + "|" + pack(signature))

    def verify(self, frame: str) -> list[str]:
        payload, sig = frame.rsplit("|", 1)
        self.remote.verify(unpack(sig), (self.binding + "|P|" + payload).encode("ascii"),
                           ec.ECDSA(hashes.SHA256()))
        number, *values = payload.split("|")
        require(number == str(self.rx + 1))
        self.rx += 1
        return values

    def close(self) -> None:
        self.closed = True
        self.writer.close()
        if self.pending and not self.pending.done():
            self.pending.set_result({"code": "UNCERTAIN"})

    async def request(self, command: dict) -> dict:
        values = fields(command)
        if self.closed:
            return {"code": "NOT_CONNECTED"}
        if self.pending is not None:
            return {"code": "BUSY"}
        self.pending = asyncio.get_running_loop().create_future()
        self.waiting = command
        try:
            await self.send(*values)
            return await asyncio.wait_for(self.pending, 90)
        except (TimeoutError, OSError, ValueError):
            self.close()
            return {"code": "UNCERTAIN"}
        finally:
            self.pending = self.waiting = None

    async def consume(self) -> None:
        ping = False
        while not self.closed:
            # Timeout cancels only the wait, never a partially read frame.
            task = asyncio.create_task(read_frame(self.reader))
            try:
                done, _ = await asyncio.wait([task], timeout=45)
                if not done:
                    await self.send("PING")
                    ping = True
                packet = self.verify(await asyncio.wait_for(task, 45))
            finally:
                if not task.done():
                    task.cancel()
            if packet == ["PONG"]:
                require(ping)
                ping = False
                continue
            require(len(packet) == 8 and packet[0] == "RESULT" and self.pending is not None)
            require(not self.pending.done())
            self.pending.set_result(receipt(self.waiting, packet))



class Host:
    def __init__(self, state: Path):
        check_dir(state)
        self.state = state
        descriptor = private_file(state / "descriptor").read_text("ascii")
        prefix, addr, port, pin = descriptor.split("|")
        require(prefix == "D2" and HEX.fullmatch(pin) and 1024 <= int(port) <= 65535)
        self.addr, self.port, self.pin = str(address(addr)), int(port), pin
        cert = x509.load_pem_x509_certificate(private_file(state / "host.pem").read_bytes())
        require(digest(cert.public_bytes(enc.Encoding.DER)) == pin)
        self.key = enc.load_pem_private_key(private_file(state / "private.pem").read_bytes(), password=None)
        require(isinstance(self.key, ec.EllipticCurvePrivateKey) and
                isinstance(self.key.curve, ec.SECP256R1) and
                pubbytes(cert.public_key()) == pubbytes(self.key.public_key()))
        self.peer_path = state / "phone"
        self.peer = private_file(self.peer_path).read_text("ascii") if self.peer_path.exists() else None
        require(self.peer is None or HEX.fullmatch(self.peer))
        self.window = 0.0
        self.candidate = self.approval = self.link = None
        self.active = 0
        self.stop = asyncio.Event()

    def status(self, admin: bool) -> dict:
        link = self.link
        result = {"code": "READY" if link and not link.closed else "NOT_CONNECTED"}
        if result["code"] == "READY":
            result.update(task=link.task, rights=link.rights.split(","), busy=link.pending is not None)
        if admin:
            result.update(paired=self.peer, pending=self.candidate,
                          pairing_seconds=max(0, int(self.window - time.monotonic())))
        return result

    async def enroll(self, fingerprint: str, writer) -> bool:
        if self.peer:
            return self.peer == fingerprint
        remaining = self.window - time.monotonic()
        if remaining <= 0 or self.candidate:
            return False
        self.candidate = fingerprint
        self.approval = asyncio.get_running_loop().create_future()
        try:
            await write_frame(writer, "COMPARE")
            return await asyncio.wait_for(self.approval, remaining) and self.peer == fingerprint
        finally:
            self.candidate = self.approval = None
            self.window = 0.0

    async def incoming(self, reader, writer):
        self.active += 1
        link = None
        try:
            require(self.active <= 4)
            challenge = secrets.token_hex(32)
            await write_frame(writer, "D2|" + challenge)
            hello = await asyncio.wait_for(read_frame(reader, 2048), 30)
            tag, nonce, key, task, rights, signature = hello.split("|")
            require(tag == "JOIN" and HEX.fullmatch(nonce) and SHORT.fullmatch(task))
            offered = rights.split(",")
            require(set(offered) <= RIGHTS and len(offered) == len(set(offered)) and len(rights) <= 80)
            spki = unpack(key)
            remote = enc.load_der_public_key(spki)
            require(isinstance(remote, ec.EllipticCurvePublicKey) and
                    isinstance(remote.curve, ec.SECP256R1) and pubbytes(remote) == spki)
            signed = "D2|" + self.pin + "|" + challenge + "|" + hello.rsplit("|", 1)[0]
            remote.verify(unpack(signature), signed.encode("ascii"), ec.ECDSA(hashes.SHA256()))
            if not await self.enroll(digest(spki), writer):
                await write_frame(writer, "REJECTED")
                return
            # A completely authenticated reconnect supersedes a dead transport.
            if self.link:
                self.link.close()
            binding = "D2|" + self.pin + "|" + challenge + "|" + nonce + "|" + task
            link = Link(reader, writer, self.key, remote, binding, task, rights)
            self.link = link
            await write_frame(writer, "READY")
            await link.consume()
        except Exception:
            # Drop malformed, denied or disconnected peers without logging payloads or addresses.
            pass
        finally:
            self.active -= 1
            if link:
                link.close()
                if self.link is link:
                    self.link = None
            writer.close()

    async def handle(self, req: dict, admin: bool) -> dict:
        action = req.pop("action")
        if action == "status" and not req:
            return self.status(admin)
        if action == "request":
            fields(req)
            if not self.link:
                return {"code": "NOT_CONNECTED"}
            if self.link.task != req["task"]:
                return {"code": "TASK_CHANGED"}
            return await self.link.request(req)
        if action == "cancel" and set(req) == {"id", "task"} and ID.fullmatch(req["id"]) and SHORT.fullmatch(req["task"]):
            if (not self.link or self.link.task != req["task"] or not self.link.waiting or
                    self.link.waiting["id"] != req["id"]):
                return {"code": "NOT_PENDING"}
            await self.link.send("CANCEL", req["id"])
            return {"code": "CANCEL_REQUESTED"}
        if not admin:
            return {"code": "OUT_OF_SCOPE"}
        if action == "pair" and not req and not self.peer and not self.candidate:
            self.window = time.monotonic() + 180
            return {"code": "PAIRING", "seconds": 180}
        if action == "approve" and set(req) == {"fingerprint"}:
            provided = req["fingerprint"]
            if (self.approval and not self.approval.done() and time.monotonic() < self.window and
                    HEX.fullmatch(provided) and secrets.compare_digest(self.candidate, provided)):
                exclusive(self.peer_path, provided.encode("ascii"))
                self.peer = provided
                self.approval.set_result(True)
                return {"code": "PAIRED"}
            return {"code": "DENIED"}
        if action == "forget" and not req:
            self.window = 0.0
            if self.approval and not self.approval.done():
                self.approval.set_result(False)
            if self.link:
                self.link.close()
            self.peer_path.unlink(missing_ok=True)
            self.peer = None
            return {"code": "FORGOTTEN"}
        if action == "stop" and not req:
            asyncio.get_running_loop().call_later(0.2, self.stop.set)
            return {"code": "STOPPING"}
        return {"code": "DENIED"}

    async def local(self, reader, writer, admin):
        try:
            try:
                msg = await asyncio.wait_for(read_frame(reader, MAX * 4), 5)
                result = await self.handle(parse_json(msg), admin)
            except Exception:
                result = {"code": "BAD_REQUEST"}
            await write_frame(writer, json.dumps(result), MAX * 4)
        except Exception:
            pass
        finally:
            writer.close()

    async def serve(self):
        tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        tls.minimum_version = ssl.TLSVersion.TLSv1_3
        tls.num_tickets = 0
        tls.load_cert_chain(self.state / "host.pem", self.state / "private.pem")
        async with contextlib.AsyncExitStack() as stack:
            tcp = await asyncio.start_server(self.incoming, self.addr, self.port, ssl=tls,
                                             ssl_handshake_timeout=15, backlog=8, limit=MAX)
            await stack.enter_async_context(tcp)
            for admin, name in ((False, "agent.sock"), (True, "control.sock")):
                path = self.state / name
                require(not path.exists() or path.is_socket())
                server = await asyncio.start_unix_server(
                    lambda r, w, a=admin: self.local(r, w, a), path=path, limit=MAX*4)
                path.chmod(0o600)
                stack.callback(path.unlink, missing_ok=True)
                await stack.enter_async_context(server)
            try:
                await self.stop.wait()
            finally:
                if self.link:
                    self.link.close()


async def rpc(state: Path, message: dict, *, admin=False) -> dict:
    check_dir(state)
    path = state / ("control.sock" if admin else "agent.sock")
    attr = path.lstat()
    require(stat.S_ISSOCK(attr.st_mode) and attr.st_uid == os.getuid() and attr.st_mode & 0o077 == 0)
    reader, writer = await asyncio.open_unix_connection(path, limit=MAX*4)
    try:
        await write_frame(writer, json.dumps(message), MAX*4)
        return json.loads(await asyncio.wait_for(read_frame(reader, MAX*4), 100))
    finally:
        writer.close()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--state", type=Path, default=DEFAULT)
    sub = parser.add_subparsers(dest="action", required=True)
    init = sub.add_parser("init")
    init.add_argument("--listen", default="127.0.0.1")
    init.add_argument("--port", type=int, default=9443)
    for action in ("serve", "pair", "status", "forget", "request", "stop"):
        sub.add_parser(action)
    sub.add_parser("approve").add_argument("fingerprint")
    cancel = sub.add_parser("cancel")
    cancel.add_argument("task")
    cancel.add_argument("id")
    args = parser.parse_args()
    state = args.state
    if args.action == "init":
        print(initialize(state, args.listen, args.port))
    elif args.action == "serve":
        asyncio.run(Host(state).serve())
    else:
        req = {"action": args.action}
        if args.action == "approve":
            req["fingerprint"] = args.fingerprint
        elif args.action == "cancel":
            req["id"], req["task"] = args.id, args.task
        elif args.action == "request":
            raw = sys.stdin.buffer.read(MAX*4 + 1)
            require(len(raw) <= MAX*4)
            incoming = parse_json(raw.decode("utf-8"))
            fields(incoming)
            req.update(incoming)
        print(json.dumps(asyncio.run(rpc(state, req, admin=args.action not in ("request", "cancel")))))


if __name__ == "__main__":
    os.umask(0o077)
    try:
        main()
    except KeyboardInterrupt:
        pass
    except Exception:
        sys.exit("DotLab: invalid input, private directory, binding or connection unavailable.")
