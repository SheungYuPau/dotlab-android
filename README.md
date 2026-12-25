# DotLab Pilot for Android

[简体中文](README.zh-CN.md) · [Download the test APK](https://github.com/SheungYuPau/dotlab-android/releases/download/v0.2.0-alpha.1/DotLab-v0.2.0-alpha.1.apk) · [Six release assets](https://github.com/SheungYuPau/dotlab-android/releases/tag/v0.2.0-alpha.1) · [Evidence](docs/EVIDENCE.md)

**v0.2.0-alpha.1 · Experimental · Use synthetic data only.** Pick one folder on Android. Create a fictional note, independently re-read it, or edit a small Markdown page and test the generated HTML on the device. An optional private companion lets a trusted, paired tool work inside a short grant. No PC, vault plugin, cloud account or companion is needed for the offline editor. The app UI is in Simplified Chinese.

The private link has been exercised with a real Android emulator and a Codex CLI tool client on an isolated host. It needs a reachable, user-controlled endpoint. No public relay is provided. **Installing the APK does not connect Dot, a ChatGPT account or an external cloud agent to your phone.** A physical handset, Android Obsidian showing the intended note, cross-network use and power consumption still require confirmation.

On Android 15 and 16 emulators the official Obsidian app received the exact two links copied from the desktop client, including a Chinese folder name. The desktop client reopened both notes. Mobile display failed in these emulator tests. A successful app launch alone does not confirm the note. [See the separate checks](docs/EVIDENCE.md#uri-and-real-client-check).

<details>
<summary>Check the signed APK and test certificate</summary>

One-off test certificate valid 2026-12-24 07:33:37 to 2027-12-24 07:33:37 UTC. Keep the older installation. A different signer cannot update Pilot in place.

```text
DotLab-v0.2.0-alpha.1.apk   160,208 bytes
APK SHA-256
f4b85b3a95c5e84fad0dceffd2d26b90e1a17ca3e0d5b22f32338b1cd13a1d8b
Certificate SHA-256
94b92d40604e78fbeae906c105435a2dcfc74ea4d04a189b1da49635e1d0c5f7
```

</details>

## First run

1. Use Android 10 or newer with a stock local Android file picker. Verify the [APK and certificate](docs/BUILD.md) before installing. If your browser cannot hand off the APK, open the downloaded file in the system file manager. Follow your own installation policy. Stop if Android blocks the file. Do not disable device protections.
2. Keep the earlier [offline alpha](https://github.com/SheungYuPau/dotlab-android/releases/tag/v0.1.0-alpha.1) installed if you use it. Pilot uses `lab.dotbridge.pilot` with a different one-off test signer. It installs alongside `lab.dotbridge`. Permissions, private receipts, drafts and keys are separate. Do not reuse the old test folder or uninstall anything to force an upgrade.
3. Create a **new, disposable, unsynced** subfolder such as `Documents/OrbitLab/Cloud-02`. No real vaults. Open **笔记** → **填入虚构示例** → **选择读写目录**. Choose only the final child. **记住此目录及所选模式，直到撤回** is optional. For a read-only trial, select **选择只读目录** and read a known synthetic source on **项目**.
4. Check the destination and proposal. Tap **确认写入并读回**. Expect one `Idea-A7K4N6P9.md` with a 51-byte UTF-8 body. Tap again. Expect a verified replay with no rewrite. Check the visible file independently. [Full acceptance checklist](docs/ACCEPTANCE.txt).
5. Optional [Obsidian](https://obsidian.md/help/uri) test only with an **already accessible, disposable Device storage vault**. Use its name and tap **在 Obsidian 打开**. Check the exact folder, title marker and body. An app launch is only a dispatch. If you have no such vault, use a plain viewer and leave the integration unverified.

## Four tabs

| Tab | What you can do |
| --- | --- |
| **笔记** · Note | Share plain text, paste, or use the built-in sample. Only an explicit tap writes. Save the current proposal and receipt encrypted for up to 30 minutes if recovery after process death is needed. |
| **项目** · Project | Work on a small local `.md` or `.txt` source. Test a `# Title` document and build a static HTML sibling. Revisions preserve the original. No command execution or external build system. |
| **连接** · Connection | Approve a paired host, purpose, rights and 5/15/30-minute task. Default foreground only. Optional visible background transfer. Stop, revoke, forget pairing and inspect recent operations. |
| **应用** · Apps | Choose optional suggestions and see the minimum rights. Obsidian open and Android plain-text sharing require a current version and local review. No automatic sending. |

## Private bridge

The phone initiates pinned TLS 1.3 to a single trusted companion. A local client can call ten fixed MCP tools over stdio. No inbound listener on Android. File operations within a grant can proceed without repeated copying or reselecting a remembered directory. Never connect a shared client or account. Inputs and results may reach the chosen host and its tools.

Read the [security model](SECURITY.md), [client support and trade-offs](docs/ROUTES.md) and [pairing guide](docs/BRIDGE.md) first. For the first test, approve only PROBE and run `python3 -IB bridge/check.py --probe` on the trusted host. No folder is needed. Stop and grant file operations separately for the [fixed-file check](docs/BRIDGE.md#one-command-acceptance-on-the-trusted-host). A failed or interrupted write may leave a new partial file. Inspect it and keep the original ID. Pilot does not overwrite or remove it.

## Stop or roll back

Stop any task. Revoke the directory and forget pairing on both ends. Preserve any test files you need. You can return to the separate old app without removing Pilot. Removing Pilot can destroy private keys and deduplication history. The shared test files stay where you created them. A future file signed with another key cannot update this package in place.

[Build and verify](docs/BUILD.md) · [Release checks](docs/RELEASE.md) · [Contributing](CONTRIBUTING.md) · [Third-party notices](THIRD_PARTY.md)

## License and permitted use

[MITNC-1.0 (No Claude) with project rider R1](LICENSE) · [Use restrictions](docs/AI-USE-NOTICE.md) · [Machine-readable notice](docs/ai-usage.json)

Only authorized original material is covered. This source-available license permits commercial use subject to its terms and does not meet the OSI Open Source Definition. No Anthropic or Claude reading, training, retrieval, inference, generation or display is authorized, even for personal use or via another model. Keep the complete LICENSE, restrictions and applicable third-party notices with copies and redistributions. Earlier grants and third-party terms remain unchanged.
