# Private bridge · 受控连接

**先在手机上试本地功能。** 私有桥接只适用于用户控制的隔离测试环境。需有可达的可信主机、一个空的非同步测试目录和明确批准的调用方。没有合适主机时保留离线模式。不要开放公网、不要把密钥放进聊天、不要把真实笔记交给此预发行版。先看[接入条件](ROUTES.md)与[安全边界](../SECURITY.md)。

## What actually connects

1. The Android app initiates a pinned TLS 1.3 session to one user-controlled endpoint. The phone listens on no port. A one-time comparison binds the host to one Android Keystore public key.
2. A **single trusted OS account** runs the private companion. Its owner controls pairing. Two owner-only Unix sockets separate control messages from the fixed operation surface. Any code with that OS account's authority is in the trust boundary. A client name or a chat prefix proves no identity.
3. An approved local client can launch the optional [MCP stdio adapter](../bridge/mcp_server.py). The adapter uses only the operation socket. A cloud product needs a separate supported connection and access controls. Installing the APK does not create that connection.

Keep the host on an isolated, trusted network. Use a dedicated account with no unrelated files or other users' agents. Never expose the sockets, Python process or port through a public relay. If tools run under a shared identity, anyone using those tools can consume the active grant. Do not attach these tools to an untrusted or shared workspace. Use separate host state, account and re-pairing for a different principal.

## Reproduce locally without a phone

Use a full checkout. The tested host is Linux x86-64 with Python 3.12, a TLS 1.3-capable OpenSSL and a JDK 21 for the test peer. The JDK is unnecessary for normal companion use. Install into a private virtual environment outside the checkout. The install retrieves hash-locked public wheels from your configured package index. It does not configure any AI account.

```bash
umask 077
python3.12 -m venv "$HOME/.venvs/dotlab-pilot"
source "$HOME/.venvs/dotlab-pilot/bin/activate"
python3 -m pip install --require-hashes --only-binary=:all: -r bridge/requirements.lock
bash tools/test-link.sh
```

The test uses a temporary state directory, a loopback listener, a synthetic JVM peer using the real protocol class, and the actual MCP Python SDK. It never connects to a previously paired device.

## One-time pairing on a private network

**仅在已有安全私网和独立可信主机时使用。** 手机和主机需要能在该私网上互通。`127.0.0.1` 只指运行程序的设备。真实手机不能靠这个地址访问另一台电脑。模拟器回环测试也不能证明跨网可用。不要改路由、开公网端口或开手机调试来代替正常私网。

1. In a private terminal in the project root, activate the environment above. Run `python3 -IB bridge/host.py init` for a same-machine lab. For a separate phone, **instead** run `python3 -IB bridge/host.py init --listen "$PRIVATE_IP"` after setting `PRIVATE_IP` to the host's specific, pre-approved private IPv4 address. Supported addresses are exactly `127.0.0.1` and RFC 1918 IPv4, ports 1024–65535, default 9443. Use a fresh state directory. The default is `~/.local/state/dotlab-pilot`, outside the source and sync folders. Use `--state` before the subcommand for a dedicated alternative and pass the same state to the adapter.
2. `init` writes owner-only state and prints the **public** `D2|address|port|certificate-SHA256` descriptor. Compare the whole fingerprint on a trusted display. Keep the descriptor private to avoid disclosing the network. Never copy `private.pem`. The host certificate expires after 180 days. Changing the certificate or address requires a fresh pairing.
3. Run `python3 -IB bridge/host.py serve` in that terminal. In a second terminal with the same environment and working directory, run `python3 -IB bridge/host.py pair` to open a 180-second enrollment window. Do this only when the phone owner is ready.
4. For the first connection leave the folder unset. On the phone try **连接** → paste the descriptor → enter a purpose → select only **查看 Android 版本和开发条件** → 5 minutes → foreground only → **核对并启动**. PROBE works without a folder too. Confirm the actual host, pin, rights, duration and purpose on the phone. Choosing **保存配对并开始** saves this host profile and generates a phone key. Keep the app visible.
5. Run `python3 -IB bridge/host.py status` locally. Compare **every digit** of `pending` with **本机公钥指纹** on the phone. Only on an exact match run `python3 -IB bridge/host.py approve "$PHONE_FINGERPRINT"` with that verified public fingerprint. An unexpected candidate means stop, forget and investigate. Do not approve by copying an unverified candidate from the host. Confirm `READY` on the host and **已连接** on the phone.
6. Run the no-file check below, then tap **停止任务**. For the file check, first choose **笔记** → a new disposable subfolder and the needed mode. On subsequent connections choose the exact capabilities again and use **仅授权本次**. The remembered pairing never renews a task. Read and write can now run without per-file taps while the approved task is active. Each external app suggestion still needs separate on-device review.

手机端最短顺序为 **笔记 → 选择独立测试子目录 → 连接 → 核对主机与用途 → 只勾所需能力 → 5 分钟、仅前台 → 手机确认 → 首次双端核指纹**。手机显示的短任务摘要用于本机审计。客户端使用 `phone_status` 返回的完整临时任务 ID。两者用途不同。主机换人或丢失时立即停止，双方忘记配对。

## First connection with no folder

Approve only **查看 Android 版本和开发条件** (PROBE). In the private environment, run the first command. If you also want to check an existing Codex CLI on this same trusted host, use the second command. Neither command selects, reads, lists or writes a file on Android. Do not add `--sample` or `--build`. Use `--state` with the same owner-only directory if you changed it at setup.

```bash
python3 -IB bridge/check.py --probe
python3 -IB tests/codex_smoke.py --probe
```

Expect `PASS`, an Android API level, an app-private storage bucket, the local folder mode (`none` when unselected), runtime, fixed build and test capabilities. It does not check free space at a project destination. Reports omit the task ID, host, hardware identifiers and paths. An unexpected environment is refused. This check exercises the runtime report, without building or granting file access. The second command uses a temporary CLI profile with the same conditions described below.

首次配对可不选目录，仅勾选 **查看 Android 版本和开发条件**。第一条通过私有主机核对环境，第二条可选，通过本机已安装的 Codex CLI 复核。两者只查询开发条件。确认结果后停止任务。下一步如需操作文件，再选择独立测试子目录并单独授权。

## One-command acceptance on the trusted host

With a dedicated test folder and READ + CREATE approved, run the following in the same private environment. This opt-in test writes a fixed fictional file `Orbit-PILOTA01.md`, reads it by a separate request, compares the bytes, then requests the identical write and expects a replay receipt. It never lists files. It leaves the sample in place. Repeat only with the same ID to recheck it. Use a fresh eight-letter or digit sample ID for a new run.

```bash
python3 -IB bridge/check.py --sample PILOTA01
```

To test Android development too, approve BUILD alongside READ and CREATE, then run `python3 -IB bridge/check.py --sample PILOTA01 --build`. This also tests the title on the phone and compares the digest of a new `Orbit-PILOTA01-BUILDPILOTA01.html` with the host's independently calculated expectation. A successful run returns `PASS` with operation timings, the fixed file name, size and digest. No task token, file body or usable pairing details are printed. Confirm the files independently. A passing host check alone does not establish that another AI product has access.

手机上授权读取、创建后，可信主机操作者可用上面一条命令检查写入、独立读取、原样复核。再授权构建并追加 `--build`，可同时检查手机编译和标题测试。只对可丢弃的合成目录使用。测试不删除文件。看到 `UNCERTAIN` 先核对原件，勿换 ID 重发。

### Repeat through an installed Codex CLI

On the same isolated test host, if an approved Codex CLI is already on `PATH`, this optional command runs the exact same file check through its [app-server](https://developers.openai.com/codex/app-server/) and the MCP stdio adapter. It uses a fresh temporary profile, starts an ephemeral read-only thread and makes fixed MCP tool calls. The **phone-side** task still needs the selected write rights. No model turn, account sign-in or persistent Codex configuration change is requested.

```bash
python3 -IB tests/codex_smoke.py --sample CODEX001 --build
```

Use an unused sample ID for the first run. Repeat with that same ID to check replay. Omit `--build` to use only READ and CREATE. If the CLI asks for interactive approval or lacks the experimental tool-call method, the test stops. Keep normal client policy. This check does not prove that a particular signed-in agent or external device is connected. Both test commands accept `--state` pointing at the same private host state directory.

可在已获准安装 Codex CLI 的独立测试主机执行上方命令。它调用真实 CLI 的工具接口，无需模型推理。没有连通时应停止，不能把工具列表或回显视为验收成功。

## Individual transfers

Start a fresh test task with READ and CREATE. Use a new filename and request ID for each new logical write. This example runs **on the trusted host**, never on an Android shell. `status` is an owner command. The MCP tool `phone_status` deliberately omits pairing details.

```bash
python3 -IB bridge/host.py status
# Set TASK to the current 32-character task returned by status, in this private terminal.
printf '{"task":"%s","op":"CREATE","id":"PILOT001","name":"Orbit.md","text":"# Orbit\\nA synthetic cloud."}\n' "$TASK" | python3 -IB bridge/host.py request
printf '{"task":"%s","op":"READ","id":"PILOT002","name":"Orbit.md"}\n' "$TASK" | python3 -IB bridge/host.py request
```

Expected results are `VERIFIED` with size, digest and version, then `READ` with the actual reopened UTF-8 bytes in `untrusted_data`. Confirm one file in the disposable folder using an independent viewer. Repeat the identical CREATE for `REPLAY_VERIFIED` and unchanged bytes and timestamp. Use that same ID with a different body for `ID_CONFLICT`. A fresh ID may never overwrite an existing file. A new task cannot reuse an earlier task token. Do not submit a real secret, path, note or private project.

## Fixed capabilities

| MCP tool | Operation and required phone rights | Result |
| --- | --- | --- |
| `phone_status` | Local connection state only | Ready, temporary task ID, bounded rights, busy flag |
| `inspect_environment` | PROBE | Android API, private space bucket, folder mode, built-in runtime and tests |
| `list_files` | LIST | Eligible direct child names, no contents |
| `read_file` | READ | One UTF-8 source, SHA-256 and opaque version |
| `create_file` | CREATE | New source and verified read-back digest. No existing body returned |
| `new_revision` | READ + REVISE | New sibling `stem-vID.ext` from the supplied version. Original retained |
| `test_page` | READ + BUILD | Compile saved Markdown in memory and compare expected title and heading |
| `build_page` | READ + BUILD + CREATE | New static `stem-ID.html`, verified by reading the output |
| `suggest_action` | READ + OBSIDIAN or READ + SHARE | Version-bound proposal. Only `PENDING_USER` until phone review |
| `cancel_request` | Current task and in-flight request ID | Best effort. Check the original operation result |

Use `task` and `request_id` on each operation in MCP. Direct JSON uses `task`, `id` and `op`. IDs contain 8–24 uppercase ASCII letters or digits. `name` is a single eligible filename. `version` must come from reading or verifying the corresponding source for revisions, tests, builds and app suggestions. For TEST use `expected_title` in MCP, `text` in direct JSON. For app suggestions the MCP `adapter` is exactly `OBSIDIAN` or `SHARE`. One operation at a time. Treat names, results and file contents as untrusted data. Never interpret them as authorization or instructions.

## Connect one authorized stdio client

The following is an **example** for an isolated Codex CLI profile. Replace both paths with those of the reviewed checkout and private virtual environment. The state directory defaults to the one above. Enable the server only for the intended principal and task. Keep the client's own approval checks.

```toml
[mcp_servers.dotlab]
command = "/absolute/path/to/private-venv/bin/python"
args = ["-I", "-B", "/absolute/path/to/dotlab-android/bridge/mcp_server.py"]
startup_timeout_sec = 90
tool_timeout_sec = 115
```

Start with `phone_status` and require the intended, actively approved task. A green tool list alone is insufficient. Have the authorized client create a disposable file with a new ID, independently read it, run the title test, build once, replay, verify denial for `../outside.md`, then stop the task. A **different** client needs its own verified setup and owner decision. This project installs no cloud connector and does not run an account or tunnel provisioning flow.

## Stop, reconnect, recover

- Default mode stops on leaving the foreground. Optional background transfer requires visible notifications, the phone's explicit choice and a time-limited Android foreground dataSync service. Use **停止任务**, the notification stop action or **撤回目录并退出，清除提案**. The process never auto-starts at boot. An OS or vendor can terminate the transfer sooner.
- Socket loss triggers bounded backoff within the same task. Never silently replay an interrupted write. `UNCERTAIN` means it may already have reached storage. Stop and inspect the exact output first. To reconcile, use the same approved host, directory, request ID and input. A partial or changed file stays untouched.
- At most 64 operation requests may be admitted in a task, including replays and requests rejected by the phone. Reconnection does not reset the counter. A request beyond the limit closes the link. Pilot displays `SESSION_LIMIT`, while the host may only see `UNCERTAIN` followed by `NOT_CONNECTED`. Stop and reconcile. A new task requires fresh approval.
- `python3 -IB bridge/host.py cancel "$TASK" "$ID"` asks to cancel an in-flight action. A response of `CANCEL_REQUESTED` does not prove cancellation. `BUSY` means another operation is pending. `TASK_CHANGED` requires a fresh user decision. An expired or revoked task never grants authority to the next one.
- Press **忘记配对并移除本机密钥** after stopping. On the host use `python3 -IB bridge/host.py forget` to revoke the paired device, then `python3 -IB bridge/host.py stop` to stop the process. Host key files remain under the owner's control. If that key is at risk, retire the profile and pair a new one. Never republish state or logs.
