# Verification record · 验证记录

All samples are fictional. No personal vault, physical handset, user account data, public listener, production relay or device credential was used. The test environment ran Linux, Android platform tools and CPU-only official Android emulator images. The emulators had no SIM, routable network or real account. APK installation and file inspection here refer exclusively to those disposable images.

## Which result proves what?

| Level | Observation | Limit |
| --- | --- | --- |
| Host checks | 31 note groups, 14 workspace groups, 30 receipt comparisons. 100 initial writes and 100 replays verified on temporary files. | No SAF, Android UI or phone speed claim. |
| Android framework | 124 JUnit cases across Robolectric API 29, 34, 35, 36 with 40 pinned inputs. | Synthetic provider and lifecycle models. |
| Protocol | Real TLS 1.3 on isolated loopback, Java peer, Python companion and real MCP Python SDK over stdio. | Protocol tests use a fixture key and JVM file store. |
| Android guest | Stock file picker, external storage provider, installed app, Android Keystore and actual file descriptors. | Software virtualization with an adjusted guest clock. No physical device. |
| Tool entry | Installed Codex CLI 0.172.0-alpha.2 app-server with a temporary read-only thread and direct MCP tool calls. Separate host requests initiated by the cloud test task. | No inference run, user profile change, phone-to-internet connection or validation of another client's tools. |
| Obsidian | Real Linux desktop client opened matching samples. Android URL generation, signature recognition and display are separate checks. | Desktop used an isolated copy of the guest file. It did not operate on the phone's inode. |
| Physical acceptance | Pending on vendor devices, including vivo and Honor. | No device-specific performance, battery, availability, or confirmed mobile deep-link claim. |

The code references, acceptance steps and scope are in [BUILD](BUILD.md), [BRIDGE](BRIDGE.md), [the checklist](ACCEPTANCE.txt) and [SECURITY](../SECURITY.md). Raw emulator captures, logs, host profiles and third-party binaries are intentionally excluded.

## Signed Pilot APK

We hashed the installed APK in place on Android 10, 15 and 16 emulators. All three matched SHA-256 `f4b85b3a95c5e84fad0dceffd2d26b90e1a17ca3e0d5b22f32338b1cd13a1d8b`, version code 2, version name `0.2.0-alpha.1`. Android 10 updated a previous QA build with the same temporary Pilot signature. Android 15 and 16 installed Pilot from scratch. These procedures did not replace the older offline app.

### Android 16, system share and picker

The emulator received a plain-text SEND with the synthetic proposal. Cold startup took 4,899 guest ms. The system UI temporarily stopped responding while the guest was starting up. Once it responded, Android's storage picker showed the separate `Documents/DotLab` children, including `DotTest`, `DotTest-02`, `云端试写-03` and the unselected control. The outer test vault retained its metadata. We selected only the empty numbered child. Android recorded the read and write bits for `primary:Documents/DotLab/DotTest-02` with persistence explicitly selected.

The local button wrote and reopened `Idea-A7K4N6P9.md` in 2,806 guest ms. The repeat reported a verified replay in 634 guest ms. Between them and again after the repeat, independent inspection of the selected folder found just that one entry, the same inode, timestamp, 51 bytes and sample digest. The two inspection records were byte-identical.

After the Android client launch test below, we added just one hidden directory with a synthetic `.obsidian/app.json` inside the selected folder. A new replay took 160 guest ms. The target's identity, timestamp and digest remained unchanged. The new metadata file also kept its original digest.

### Android 15, temporary access and Chinese path

The text share cold start took 4,771 guest ms. In the same synthetic layout we selected only `Documents/DotLab/云端试写-03` for reading and creating files, with the remember option off. The write and readback of `Idea-A7K4N6P8.md` took 373 guest ms, the verified replay 131 guest ms. Independent inspections were byte-identical and found just one file, with unchanged inode, timestamp and 51-byte content. The outer vault's hidden configuration and the unselected sibling control kept their original hashes. This tests the directory and encoding independently of a vendor's picker.

The Android URI table showed activity-owned read and write rights, no global or persisted modes, and both bits still eligible for persistence. Eligibility alone does not establish persistence. This differs from the temporary-mode flags observed on the Android 10 guest. After explicit revocation of the temporary Android 15 and remembered Android 16 choices, neither system listed a Pilot URI grant. Independent checks confirmed the notes, metadata and sibling controls retained their pre-revocation state.

### Android 10 and the installed Codex CLI

The cold text share took 1,655 guest ms. The previously chosen `云端试写-03` child was still visible, with read and create rights. Confirming the same ID took 227 guest ms. The app reported a verified replay. Independent observation matched the 12 pre-existing filenames, original 51 bytes, inode, timestamp and digest from before the update.

A new on-screen confirmation granted LIST, READ, CREATE, REVISE, PROBE and BUILD for five guest minutes, foreground only. The private companion used a lab-only loopback mapping. The actual Codex CLI app-server invoked the stdio MCP tools under a temporary profile, with no model turn. Host wall time from issuing the confirmation tap to launching the CLI was 17,801 ms, including operator delay. The status check including CLI startup took 4,078 ms. The first Android operation, the environment probe, took 1,349 ms. These figures include software emulation.

All 19 calls including status had the expected outcomes in a total of 40,942 ms of measured call intervals. The CLI read the 51-byte note, rejected an outside path, created `Green.md` in 3,308 ms, replayed in 1,357 ms, rejected ID and name collisions and independently read it in 706 ms. The right and wrong title tests passed and failed as expected. A build and revision each succeeded and replayed. Another revision from the claimed base and a stale digest were refused. A final read still matched the source.

| Independent guest file inspection | Bytes | SHA-256 |
| --- | ---: | --- |
| `Green.md` | 21 | `deb365225ffeb3fe47391c16165adf980095290e603285a8825651ea4508479a` |
| `Green-vREVGRN02.md` | 17 | `73f3132b4426eaf295b7ec3f024d347f633bdf38844699bf0a9c0837102bfd8f` |
| `Green-MAKE0003.html` | 118 | `09278efb89c2dbc886a2c660b47dfd127fb288470056fd8efa32bbabae767e92` |

Each target occurred once. The HTML's title, heading and paragraph matched an independent parser check. A control file in an unselected sibling retained its digest.

### Acceptance scripts on the signed APK

The following calls also used the Android 10 guest. All 15 operations returned the expected result. A separate read of each guest file matched the exact 35-byte Markdown and 141-byte HTML. Independent HTML parsing verified the page title, heading and paragraph. There was one output per sample.

| Host script and sample | First CREATE / READ in ms | Elapsed host ms |
| --- | ---: | ---: |
| Companion check, `PILOTA02` | 2,109 / 2,642 | 16,923 |
| Codex CLI app-server, `CODEX002` | 8,935 / 1,054 | 28,979 |
| New CLI process, same `CODEX002` | 1,861 / 2,014 | 18,581 |

Each command checks CREATE, READ, the same CREATE, TEST and BUILD in order. Both CREATE calls and BUILD reported `REPLAY_VERIFIED` in the third row. Script intervals start at the status call, excluding CLI profile setup.

### Cloud task in the same isolated environment

A direct companion client in the cloud test task ran 13 checks (28,014 ms summed request time) and 12 more boundary checks (18,147 ms). All expected results matched. There was no network route to an external handset or service.

- `CloudOrbit.txt` took 4,934 host ms to create, 2,075 ms for a separate read and 1,736 ms to verify on replay. An independent Android file read confirmed 40 bytes and SHA-256 `ff6082b48cfa912d23b88745966a46db45b51db8dd2b2f4dd7bcc8468b3720da`. Reuse of the ID with different bytes and a new ID for the existing name both failed. One file remained with unchanged identity and modification time.
- An independent editor appended a line to `Edited.md` between reading and revising it. The stale request failed with `STALE_BASE`, did not create a new revision and did not change the editor's file. A subsequent read returned the updated version.
- A wrong task, sibling read and creation, hidden or nested paths, extra extensions, generated output reads, embeds, front matter, links and direction-control characters were refused. Without the respective permissions, SHARE and OBSIDIAN were refused even with a valid file version. The sibling control retained its hash. An allowed read still worked.
- A wrong cancellation ID failed. Cancelling the live read yielded `CANCEL_REQUESTED`, then `CANCELLED` without text. With the companion stopped the no-file command failed closed and the phone showed a limited retry. Restarting with the same identity reconnected to the very same task. An identical create returned `REPLAY_VERIFIED`, leaving five calls.
- Five more reads succeeded. After the task's 64 admitted requests, the next read ended the connection. The phone displayed `SESSION_LIMIT`. The host received `UNCERTAIN` without data and a subsequent read returned `NOT_CONNECTED`. This is a conservative transport error. The host cannot infer a write outcome from it. Inspect before retrying.

### Android 10 recovery after the connected task

After enabling encrypted draft recovery, we returned Home, sent critical and complete memory trim signals and killed the background process. We confirmed its absence before launching again. The new process started cold in 2,283 guest ms. It showed the proposal, selected child, and a historical receipt with a warning that it had not reread the file. The companion stayed disconnected. The independent inspection from before the kill and after recovery matched, including filenames and target inode, timestamp, size and digest. Confirming a fresh read took 99 guest ms.

We chose **撤回目录并退出，保留加密提案**. Android no longer recorded a Pilot URI permission. A warm return took 326 guest ms. The draft was still present, the directory was marked revoked and file actions were disabled.

### No-file task

With the folder revoked, the phone allowed just PROBE. Both `bridge/check.py --probe` and `tests/codex_smoke.py --probe` passed (2,735 and 8,691 host ms respectively). The tool reported Android API 29, at least 1 GiB free on the app-private volume, SAF mode `none`, Android Runtime, the Markdown-to-HTML subset and two title checks. The Android system table still showed no Pilot directory grant. Five direct calls to LIST, READ, CREATE, OBSIDIAN and SHARE all returned `OUT_OF_SCOPE` without data. The approved task differed from the previous one.

We returned Home. The host could no longer read and the Recents preview hid the contents. Selecting the card returned to an inactive task with the directory still revoked and the proposal present. Forgetting on Android cleared the paired address. The host independently confirmed removal and shutdown. Explicit **结束试写并清除提案** then returned to the launcher. A package-only shell intent did not resolve. The launcher component reported by Android opened in 281 guest ms and showed a blank proposal.

## Regression controls

**Old public artifact.** Re-downloaded `v0.1.0-alpha.1` and checked SHA-256 `3c7747ddf4416fee0ab90fb90f783a5acf718ea28b3974137935552d8d8ee73b` and Android v3 signature. Its signer fingerprint was `864d74a8e2903717d7e186b305f70f927196c25d3597b0999e94c9d647da5039`. The one-off certificate was valid during testing, but the old private key was not retained. The separate Pilot package preserves the older installation.

- Android 10 emulator, stock system picker. The old APK accepted `primary:DotLab/DotTest-02` and wrote the 51-byte sample in 410 guest ms. Its source and release allowed a few fixed parent/child combinations. A suffix alone cannot explain all picker refusals. A different provider, parent, document ID, permission result or device behavior is still possible.
- Keeping the same old sample, adding only an empty `.obsidian` made old verification stop. The independent bytes, inode and modification time were unchanged. This reproduces one old directory-wide check. It cannot identify the cause of a particular device incident.
- The old share test reached the app in 2,402 guest ms. After Home, Recents showed no recent item. Launcher return took 233 guest ms and the proposal was blank without an explicit end. Pilot separates the transient share receiver from the launcher task and keeps the live proposal through ordinary return.

**Pilot development builds.** The following are staged regression results, distinct from checks of the final signed APK. QA builds shared a disposable certificate. The private fault injection build is excluded from this repository and release.

| Controlled Android 10 test | Result |
| --- | --- |
| Share, Home, Recents, launcher and Activity recreation | One cold share took 2,498 guest ms. The card was retained with protected preview. Returning and two configuration-driven recreations kept the proposal. |
| Nested synthetic path | A new note in `Other/Nested` took 349 guest ms. Adding `.obsidian` then repeating took 85 guest ms without changing bytes. |
| One outer synthetic vault with normal metadata | `DotTest` 244/122 guest ms and `云端试写-03` 244/95 guest ms for initial write/replay. `DotTest-02` was written in 228 guest ms and independently rechecked. The existing outer vault configuration remained present. No access to an unselected sibling was granted. |
| Memory pressure and process death | Critical/complete trim notifications and an explicit background process kill changed the PID. Encrypted opt-in draft and remembered mode returned. A 2,280 guest ms cold return did no automatic write. Manual recheck took 92 guest ms. A separate remembered read-only restart rechecked in 70 guest ms. This simulates pressure plus a real kill, not a measured OS low-memory kill. |
| Process death during a write | A private test variant stopped its own process after syncing six bytes. The normal build returned `MISMATCH` for the same ID. The six bytes were not changed or replaced. |
| Grant narrowing and revocation | The Android picker could offer both modes. After the private picker handed off read-only access, Android's URI table showed only read. Temporary mode had zero retained flags. Remembered read-only stored only read. Explicit revocation removed the Pilot entry. A stale grant without a matching local decision was refused. |
| Network interruption and authorization | An early transport EOF reconnected under the same lifetime. The read-only task rejected create, list, probe and app suggestion. A missing prior task and a mismatched task could not take over. A cancelled read returned no body. Home stopped foreground-only work. An opt-in visible foreground service supported a separate background request. |
| Optional app proposals | The client received `PENDING_USER`. No background launch. A declined proposal never reached a receiver. After explicit preview and selection the permissionless fixture accepted one exact sample and rejected a different sample. Missing Obsidian returned `APP_UNAVAILABLE` and a subsequent file read succeeded. |

Every 51-byte sample body above matched SHA-256 `a2679b49c70cbbbb88b60b9ba4f392567f5f90b7c9ebdb3956be8dd829f9cb6d`. The identifier is in the filename. It is not prepended to the body.

## Idle traffic

The signed Android 10 APK stayed in the foreground on a PROBE-only task. During 111,938 host ms after setup, the observer on the loopback mapping counted two heartbeats and two verified replies, 256 bytes sent and 433 bytes received at the companion TCP socket, with TLS overhead. No file probes, reconnects or data requests were issued. One Android memory snapshot during this trial showed 42,306 KiB total proportional set size and zero swap. This is a single x86 emulator snapshot, not a measurement of peak memory or handset power.

The Linux host and the JVM test peer using the application's channel class stayed connected for two idle intervals after enrollment. A lab observer counted verified replies, signed sequence numbers and host Linux TCP_INFO socket counters. The first PING and PONG completed after 45,210 ms, the second after 90,367 ms total. The socket sent 254 bytes and received 364 bytes after the baseline, including TLS records. There were no file requests, file polling or reconnects. This single loopback observation excludes enrollment, IP headers and radio behavior. It is not a battery measurement or a fixed traffic guarantee. Offline mode has no connection or heartbeat.

## Directory capacity regression

A synthetic provider returned 96 direct entries, including a metadata directory. A pre-fix check in each of the four framework configurations observed one unwanted create call before the over-capacity result. This could leave an empty file. The code now checks capacity both before reserving an ID and before asking the provider to create a document. A pre-existing name is checked without opening the existing file. After the change, both the proposal and create-only workspace checks made zero provider creates and reserved no ID at capacity. With one free slot, the same request succeeded once. A replay at capacity rechecked that file. A new ID for the same name stopped without opening the original. Unrelated external changes can still race a provider operation.

**System provider check on Android 16.** We added 94 disposable text files to the child containing the first sample and its hidden configuration directory. Receiving the second proposal left the original pending until a local choice. At 96 entries the new write stopped with `DIRECTORY_TOO_LARGE`. Independent inspection found no target. After moving one filler out, the same request created and reread `Idea-B2D6M8V4.md` in 3,866 guest ms. Rechecking it at 96 entries took 1,711 guest ms. The two independent inspection records matched, including the 51-byte content, inode and modification time. Finally an independent editor appended eight bytes to just this second sample. The next recheck returned `MISMATCH`. The edited 59 bytes, original 51-byte note and hidden configuration file each retained their respective hashes. A changed note and a changed directory therefore produced different results.

## Preflight on an earlier signed test build

This controlled run used the build just before the directory capacity check was tightened. The installed APK digest matched that test artifact. It shared the disposable Pilot signer and a previously enrolled host with the earlier QA builds. It coexisted with the old offline package.

- An incoming text share took 2,517 guest ms cold. With a saved choice and no matching OS grant, both folder access and execution were disabled. Explicit revocation exited the task and cleared the proposal. A subsequent warm share took 502 guest ms. The host profile remained paired with **no active task**.
- In the picker the outer synthetic vault retained its metadata and other test children. Only `云端试写-03` was selected and remembered for reading and creation. The system URI table showed both modes for the one child. A manual recheck took 153 guest ms. Before and after, independent inspection found exactly one identical 51-byte file with matching inode and modification time.
- Offline, through the Android **项目** UI, the app reported its API level, a storage bucket, rights, runtime and supported tests. It created `Demo.md`, tested the saved source and produced one HTML page. Independent reads established 21 and 118 bytes respectively. SHA-256 values were `deb365225ffeb3fe47391c16165adf980095290e603285a8825651ea4508479a` and `09278efb89c2dbc886a2c660b47dfd127fb288470056fd8efa32bbabae767e92`. An independent parser confirmed the expected title, level-one heading and paragraph.

### Preflight CLI run

A five-minute, foreground-only grant covered LIST, READ, CREATE, REVISE, PROBE and BUILD. The Android app's grant clock used guest time. The companion and client measured host wall time. The user-facing authorization dialog was confirmed in the emulator after checking the certificate, folder and selected scope. No device-side inputs were needed between file operations.

All 19 tool invocations returned the expected result. The checks included two deliberately wrong writes, an invalid path, a wrong title, a second revision of an already claimed base and a stale digest. Independent inspection then found one `Blue.md` (21 bytes), one `Blue-vREVBLUE2.md` (17 bytes) and one `Blue-MAKE0002.html` (118 bytes), matching the returned digests. The original and an unselected sibling stayed unchanged. The HTML passed a separate parser check.

| Host observation during the run | ms |
| --- | ---: |
| From issuing the final on-device confirmation to starting the CLI after seeing READY, including operator delay | 22,945 |
| CLI launch and status | 16,319 |
| Environment probe, first phone operation | 4,738 |
| First sample read | 5,290 |
| First project creation | 12,899 |
| Identical replay | 2,401 |
| Independent project READ | 3,971 |
| Sum of all 19 call intervals including status | 157,997 |

Two other emulators were booting concurrently. The slower wall times relative to the earlier trial below are observations across different runs. They do not isolate a cause. These measurements are not a phone or model-latency benchmark. Screen-on power, Doze, cellular networking and vendor task management remain unmeasured.

### Shipped acceptance commands

Both commands in [BRIDGE.md](BRIDGE.md) were run against this preflight build, including the optional build. Each command performed a create, a separate READ, an identical create, an in-memory test and an HTML build. Independent inspection and parsing found exactly one expected 35-byte source and one 141-byte HTML output per sample. Neither command required an inference request.

| Execution path and sample | First CREATE / READ in ms | Five operations | Elapsed host ms |
| --- | ---: | --- | ---: |
| Companion check, `PILOTA01` | 12,472 / 5,610 | All expected | 40,140 |
| Codex CLI app-server, `CODEX001` | 8,039 / 2,715 | All expected | 45,200 |
| Fresh CLI process, same `CODEX001` | 6,557 / 5,147 | All expected, including both creates and the build reporting `REPLAY_VERIFIED` | 36,477 |

Elapsed time starts at the status check inside the script. The CLI variant excludes initial app-server setup. All tests used virtual devices and lab-only traffic.

### Cloud task, authority and interruptions

The cloud task, running in the same test environment, sent 13 direct requests via the paired companion. A separate check made 12 more requests under the same scope. The Android guest actually wrote and reopened the files. No external device, Dot tool or ChatGPT voice session was connected.

- A new 40-byte `CloudPilot.txt` took 14,203 host ms to create, 6,268 ms to read and 4,111 ms to recheck. Independent reads, file identity, timestamps and SHA-256 `ff6082b48cfa912d23b88745966a46db45b51db8dd2b2f4dd7bcc8468b3720da` matched. A reused ID with a different body and a different ID for the same file failed.
- A wrong task, sibling read and create, link markup, hidden names, nested references, second extensions, trailing space, front matter, embeds and directional controls were rejected. OBSIDIAN and SHARE both returned `OUT_OF_SCOPE` even with a valid source version. A subsequent allowed READ succeeded.
- A separate editor appended one line to the disposable `Change.md` after the initial read. A revision based on the old version returned `STALE_BASE`. No new revision appeared. A new read saw the independent edit and a different version. The unselected sibling still matched its original digest.
- Cancelling the wrong ID returned `NOT_PENDING`. Cancelling the correct in-flight read produced `CANCEL_REQUESTED` and then `CANCELLED` without a body. While the host was stopped, the MCP adapter returned `HOST_UNAVAILABLE`. Restarting it with the same identity restored the same unexpired task. The phone displayed six calls left during the interruption and five after an identical request returned `REPLAY_VERIFIED`. There was no new budget.
- On Home, the default foreground-only task ended. A new host read returned `NOT_CONNECTED`. Recents retained a card with a blank preview. Returning kept the proposal and previous receipt. The host still could not read.
- After encrypted draft recovery was explicitly enabled, critical and complete memory trim signals followed by a background process kill produced a new process. Cold launcher return took 2,116 guest ms. The proposal and historical receipt returned with a warning that there had been no new file read. Independent inspection before user input confirmed the same 12 files, unchanged target identity and bytes. A manual recheck took 128 guest ms. With Obsidian missing, a subsequent open action rechecked the note in 135 guest ms and returned `APP_UNAVAILABLE`.
- A separate emulator shutdown shortly after a remembered read-only choice left no matching OS grant on the next start. The app refused to restore access. AOSP Android 10 [schedules delayed grant persistence](https://android.googlesource.com/platform/frameworks/base/+/android-10.0.0_r47/services/core/java/com/android/server/uri/UriGrantsManagerService.java). These observations do not establish why that particular grant was absent.

### Normal restart control

With the remembered read plus create grant in the system table for over 90 guest seconds, the Android 10 guest was restarted normally. Its boot count increased. The persisted modes survived, with no activity-owned grant needed. An independent comparison found the same 12 names and the original 51-byte sample, inode, timestamp and digest. The first launcher attempt timed out. Native crash logs showed a render-thread crash in the system UI and launcher before Pilot started. The system server and Pilot both had the same top three emulator graphics frames, starting in `libOpenglSystemCommon.so` at `HostConnection::gl2Encoder`. The system restarted its Android runtime. This attempt counts as a failed launch in this environment.

After the Android runtime recovered, the next launcher attempt succeeded in 1,856 guest ms. Pilot showed the remembered Chinese child with read and create access. The draft had expired across boot by design, and the companion reported `NOT_CONNECTED`. No write had been initiated. Sending the same proposal and confirming it rechecked the 51-byte file in 495 guest ms. Independent inspection again matched all 12 filenames and the target's inode, modification time and SHA-256. The OS grant had both persisted bits and no activity-owned bits.

## Earlier full private tool trial

An Android emulator initiated the pinned connection via a **lab-only loopback mapping** to a private companion on the same isolated machine. No incoming phone port or external relay was used. A local Codex CLI client invoked its MCP server via stdio. An early trial stopped after three discovery calls. The subsequent complete sequence matched all 19 expected outcomes, including deliberate refusals. The sum of the 19 observed host intervals was 20,551 ms. This includes a 2,072 ms startup/status call, 193 ms environment probe, 1,959 ms first creation, 633 ms replay and 759 ms independent read. The intervals exclude the human pairing and selection steps.

The matching READ returned the actual saved Markdown. An independent file inspection found a 21-byte source, a 17-byte revision and a 118-byte HTML output. The source was preserved. Parsing the output confirmed the expected title, heading and text. A wrong title failed, a competing revision failed, replayed writes produced no extra versions, and a stale base was rejected. A separate cloud-task request created and re-read 21 bytes while the optional notification was visible. Both sibling read and sibling write failed. A separately hashed sibling stayed unchanged. Virtual hardware and clocks make these timings unsuitable for predicting phone latency.

## URI and real-client check

The [official Android 1.16.2 APK](https://github.com/obsidianmd/obsidian-releases/releases/tag/v1.16.2) had SHA-256 `aaf65feb8b1b2dc0f7766c24b9e8490a8e45acb654be3b4943b34f83314b534c`. Its certificate SHA-256 `bd3bd52f4427b5ab7f8059d071a35e3de943c646546d32313da5f1cac254b7e4` matched the earlier 1.15.1 signer. Unknown signatures fail closed. No third-party binary is redistributed.

**Android dispatch.** In the Android 16 emulator we verified the installed official APK hash and confirmed its process was absent. Legacy read and write permissions were false, all-files access was in its default state, and no new storage access was enabled. After the 51-byte replay, we kept the vault field set to `DotLab` and used Pilot's **在 Obsidian 打开** button. The system recorded an ACTION_VIEW request to `md.obsidian/.MainActivity`, started its process and showed the activity as resumed. Its received Intent contained the first URI below, byte-for-byte identical to the desktop client's copied value. The decoded parameters were `vault=DotLab` and `file=DotTest-02/Idea-A7K4N6P9`. This proves dispatch and activity launch. The emulator had no configured shared vault in the Android client. Correct note display on mobile is still unverified.

**Chinese path.** The same button on the Android 15 guest started the official client with the second URI. Android recorded its main activity as top resumed. The exact received value matched **Copy Obsidian URL** byte for byte, including the percent-encoded UTF-8 characters and slash. Decoding gave `vault=DotLab` and `file=云端试写-03/Idea-A7K4N6P8`.

**Android display.** Both Android 15 and 16 displayed black surfaces. Both official app processes ended with SIGTRAP in the system WebView library `libwebviewchromium.so`. Pilot returned with `OPEN_DISPATCHED` and a prompt to check title and text. Its file rechecks immediately before the Intents took 128 and 130 guest ms respectively. Earlier Android 15 launcher controls also encountered WebView renderer crashes. These are failed display tests on software emulators. The cause on physical devices cannot be inferred. We did not grant special access or bypass WebView protections.

**Desktop display.** Two files independently read from guest storage were copied into the matching layout of an offline disposable vault in official Obsidian desktop 1.16.2. Each was opened manually. **Copy Obsidian URL for current file** produced these exact values.

```text
obsidian://open?vault=DotLab&file=DotTest-02%2FIdea-A7K4N6P9
obsidian://open?vault=DotLab&file=%E4%BA%91%E7%AB%AF%E8%AF%95%E5%86%99-03%2FIdea-A7K4N6P8
```

For each, the active file was first changed to a distinct start page. Opening the copied URL selected the correct relative file. The active document, visible breadcrumb, title marker and rendered text were checked. The desktop also accepted the numbered file with a terminal `.md`. The Android generator matches the two copied strings exactly in the four framework configurations. The client needs a unique pre-opened vault name. A path derived from an ambiguous or missing ancestor is refused.

## Reproducibility and limits

Tests exercise bearer-free mutual enrollment, wrong pin and wrong phone, task changes, signed sequence checks, operation permissions, invalid paths, bounded data, cancellation, busy and aborted requests, connection loss, replay after a verified result and revocation. They do not validate user identity across processes of a shared host account. The controlled tests cover fixed tools and synthetic files. There is no real Dot voice-to-phone or ChatGPT mobile-to-phone tool call, arbitrary code execution, third-party message send or protected media test.

**中文结论**　桌面 Obsidian 的两条复制链接都能回到目标笔记。Android 15 和 16 模拟器分别验证了中文和编号子目录的链接。真实客户端收到相同链接并进入前台，随后在系统 WebView 中崩溃，未显示目标笔记。手机上的实际显示、四个客户端各自的连通性、品牌后台管理与耗电都必须独立验收。已有旧版结果不能代替本版真机记录。
