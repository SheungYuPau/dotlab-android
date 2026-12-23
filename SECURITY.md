# Safety and limits · 安全边界

**Use a fictional sentence in an isolated, unsynced folder.** 只使用虚构样例和独立、不同步的空测试目录。不要输入真实信息。应用无法判断一段文字是否真正虚构。

## What a tap authorizes

- A single exported launcher activity accepts one plain-text share or manual input. The source label, eight uppercase letters or digits and a short `虚构：` sentence are validated locally. The text cannot supply a path, executable command, URI or app target. A matching label never authenticates a sender. There is no automatic return path.
- The Android [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files) grants tree access to the selected directory and its descendants. Only select the empty test child. The app requests local read and write access without taking a persistent grant. A picker selection alone never initiates writing. End the session when done.
- The test accepts only the system external-storage provider and a short list of exact opaque document IDs. Eligible children are `DotTest`, `DotTest-02` and `DotTest-03` directly under `DotLab` in Documents or at the primary storage root. Provider aliases bind separately. Unknown IDs, private storage, arbitrary nesting and other providers fail closed. A restriction in Android or a vendor picker is a reason to stop.
- Per request, the app checks that the target is empty, reserves the ID exclusively, creates the derived name and checks the new document is the sole, empty, writable child. It appends once, closes, reopens independently and verifies exact bytes and end of file. Existing files are never accepted as new work. A repeat with the same binding only reopens the registered document.
- The local SQLite journal keeps SHA-256 digests of the ID, request binding and document handle plus a progress bit. Digests of guessable data are not secret. There is no app database of note text or saved tree URI. Text remains in the selected file, may be visible on screen and may be retained by the source, keyboard, clipboard or OS. Only a tap copies a receipt. A receipt is a consistency check, not proof of a device, sender or screen.
- An optional second tap rechecks the same file, checks foreground focus, package `md.obsidian` and its pinned signing certificate, then dispatches a fixed `obsidian://open` URI. It passes the vault name and relative filename. No Android file grant or note body is sent to Obsidian. The target app has its own settings and privileges. Use only an existing disposable Device storage vault. Never grant wider access to complete this test.

## Recovery · 出错处理

| Status | What to do · 建议 |
| --- | --- |
| `VERIFIED` / `REPLAY_VERIFIED` / `RECOVERED` | First read-back, read-only replay or verified recovery. 首写后读回、只读复核或中断后读回成功。 |
| `BAD_REQUEST` / `APPROVAL_REQUIRED` | Check the exact line and confirm in the foreground. 核对格式，回到前台亲自确认。 |
| `TARGET_DENIED` / `ACCESS_DENIED` | Stop or reselect the same supported child. 只重选原有合规子目录，不扩大权限。 |
| `NOT_EMPTY` / `ID_CONFLICT` | Check the input, provider route, destination and ID. 不覆盖，核对原编号、正文、来源和目录。 |
| `UNCERTAIN` / `IO_ERROR` / `JOURNAL_ERROR` | Inspect first. A file may already exist. 可能留下文件，先手工检查，不清除记录重试。 |
| `MISMATCH` / `MISSING_OR_MOVED` / `NOT_VERIFIED` | Do not recreate the note. 无法确认文件，停止，勿自动重建。 |
| `OPEN_DISPATCHED` | Inspect the screen. 仅已发起打开，仍需亲眼确认。 |
| `APP_UNAVAILABLE` / `APP_UNTRUSTED` / `OPEN_DENIED` | Keep the file result. Do not bypass checks. 保留文件验收结果，不绕过安装来源、签名或系统限制。 |

SAF and SQLite cannot commit atomically together. An interruption can leave an empty, partial or renamed artifact. A competing writer, reused document ID or change after the last check can defeat a file-identity assumption. The app never attempts automatic cleanup. The replay journal is scoped to this installation and disappears on data clear or uninstall. Verify the active preview before every approval, especially when reusing an existing activity.

系统的目录选择会覆盖选中目录及下级内容，务必只选空测试子目录。选择后还需点按才会写入。多个应用不要同时编辑该目录。中断后可能有空文件或半份文件。以实际文件为准，不要换编号盲目再写。系统重建页面或收到新分享后，重新核对预览和目录。应用不保存长期目录授权，卸载或清数据会清掉去重记录。备份、同步、输入法和外部应用的行为不受本应用控制。

## Reporting

Use synthetic examples and minimal status codes. Keep anything sensitive out of public issues. Use GitHub private vulnerability reporting if the repository offers it. Otherwise ask for a private reporting channel without posting details. Please do not include real notes, account data, device identifiers, screenshots, signing material or personal paths.

反馈时只用合成样例和状态码。公开区不贴真实笔记、账号、设备标识、路径、密钥或截图。需要保密的细节请先确认可用的私密渠道。
