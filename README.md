# DotLab for Android

[简体中文](README.zh-CN.md) · [Phone checklist](docs/ACCEPTANCE.txt) · [Build and verify](docs/BUILD.md) · [Test evidence](docs/EVIDENCE.md)

DotLab lets you review one fictional sentence, choose a disposable folder and save a Markdown note on your phone. It closes the file, opens it again and compares every byte. Repeat the same request to check the original file without writing it again.

**Experimental prerelease · v0.1.0-alpha.1**

Android 10 or newer (API 29+), Chinese interface. The Android package is `lab.dotbridge`, version `0.1.0-test` (1). The tag preserves the exact test-signed APK used for the emulator checks. There is no production signing key or in-place upgrade promise.

[Download the test APK](https://github.com/SheungYuPau/dotlab-android/releases/download/v0.1.0-alpha.1/DotLab-v0.1.0-alpha.1.apk) · [Release and checksums](https://github.com/SheungYuPau/dotlab-android/releases/tag/v0.1.0-alpha.1)

### Before installing

Use only the signed release asset. Verify the SHA-256 below and the [signing certificate](docs/BUILD.md). Keep Android protection enabled. If your device allows a one-time install from your chosen source, confirm it personally and revoke that installer permission afterwards. Stop if a signature conflict or device policy blocks installation. No root, debugging, account, network or all-files permission is needed.

```text
3c7747ddf4416fee0ab90fb90f783a5acf718ea28b3974137935552d8d8ee73b
```

### Try one note

1. Use a new, unsynced, disposable `Documents/DotLab/DotTest` in shared device storage. Never pick a vault root, a real notes folder or Obsidian App storage.
2. Paste this exact line into **试写 · DotLab**, or share it as plain text. Check the preview every time. Receiving a share only proposes an action.

```text
dot A7K4N6P9 虚构：月球图书馆每周三借出一朵云。
```

3. Tap **选择 DotTest 子目录** and grant the system picker access to just the empty `DotTest` child. Confirm the displayed destination, then tap **确认写入并读回**. Only the 51-byte sentence from `虚构：` onwards goes into `Idea-A7K4N6P9.md`.
4. Tap **复核原请求（不重写）**. Check for one unchanged file and `REPLAY_VERIFIED`. After restarting, use the identical request and select the same folder through the same picker route.
5. If the **same**, already accessible throwaway `DotLab` vault exists in Obsidian Device storage, tap **在 Obsidian 打开同一条**. Check the vault, ID in the title and exact text on screen. Skip this step if more permissions would be needed.

The app has no remote control channel, cloud client or automatic return path. The labels `dot`, `chat` and `codex` carry no authority. Share or paste manually, then copy the receipt only if you choose. [Read the safety limits and recovery instructions](SECURITY.md).

### Results and removal

File checks passed on Android 10 and 14 emulators. One emulator reached the official Obsidian activity. The note itself was never seen there. Physical-device storage, visible Obsidian content, voice-to-file handoff and battery impact remain unverified. Some Android providers return unsupported folder IDs.

To stop, tap **结束本次试写**. Uninstall DotLab to remove the app and its local replay journal. The shared test file stays on the device. Check it before manually removing only the disposable test material. Clearing app data or changing installation resets replay history.

[Contributing](CONTRIBUTING.md) · [MIT License](LICENSE) · [Dependencies](THIRD_PARTY.md) · [Release process](docs/RELEASE.md)
