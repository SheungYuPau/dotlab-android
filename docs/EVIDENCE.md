# Verification record · 核验记录

This record refers to the exact signed bytes pinned in [alpha.json](../release/alpha.json). It separates test levels so a system launch cannot be mistaken for a note appearing on screen. Only fictional fixtures were used.

| Layer | Observation | Limit |
| --- | --- | --- |
| Host JVM | 31 groups passed. The 32 concurrent proposals made one file and one write. Reopening a journal and replaying changed no file. | Local temporary files, no Android system. |
| Receipt comparison | Nine valid and eight invalid cases passed. | Does not authenticate a device or caller. |
| Android framework | 56/56 passed on Robolectric 4.16.1 across simulated APIs 29, 34, 35 and 36. All 40 inputs were hash checked. | Synthetic provider and grants, real temporary file descriptors. |
| Android 10 and 14 emulators | Prior runs installed the exact candidate. Each passed one initial SAF write and one same-page replay, with one 51-byte file and unchanged modification time on replay. Independent file reads matched the fixture. | Two isolated software emulators, one sample per case. No physical-device result. |
| Optional adapter | Missing app returned `APP_UNAVAILABLE`. On API 29, an explicit `ACTION_VIEW` reached the official activity. | Splash then blank. No matching title or body was observed. The stock file viewer could not open Markdown there. |
| Packaging recheck | Two Linux JDK 21 distributions produced the same unsigned APK. Signature, pinned APK and certificate, manifest and four payload entries were checked again. A fresh test-signed build was rejected as a substitute. | The original signing key is disposable. Only the unsigned build is reproducible. |

The emulator observations were reused after comparing the full signed APK digest. No emulator was treated as a physical handset. Version labels refer to the [tag and package separately](BUILD.md). Warm host tests use the OS temp directory and are unsuitable for predicting phone latency or battery use.

### File evidence

The expected read-back is 51 bytes of UTF-8 without a final newline. The app opens a fresh input stream and reads through EOF. The simulated provider recorded one `wa` followed by three `r` opens for the write, replay and read-only preflight. Negative cases include unapproved input, unsupported folders, attachments, permission loss, journal failure, partial writes, ID changes, altered bytes, a second file and missing or untrusted adapters.

```text
Idea-A7K4N6P9.md
a2679b49c70cbbbb88b60b9ba4f392567f5f90b7c9ebdb3956be8dd829f9cb6d
```

The API 29 emulator used the Documents home identifier. API 34 used the primary Documents identifier. On API 29, returning an existing task to the foreground once showed an old preview. A new Intent delivered to the top activity did refresh it and required reselecting the folder. When in doubt, finish and paste again. On API 34 an invalid request showed `BAD_REQUEST` and left the file unchanged.

### Timing context

| Software emulator | OS cold start | First local write and read | Same-page recheck |
| --- | ---: | ---: | ---: |
| Android 10 | 7,490 ms | 2,742 ms | 171 ms |
| Android 14 | 6,463 ms | 3,611 ms | 488 ms |

These are guest clock values from previous software-only emulator runs with virtual time adjusted for the host. From synthetic Intent injection to observing the first result, wall time including manual navigation was about 135 and 538 seconds respectively. The latter included creating folders. These sparse results exclude voice input and do not estimate user-facing phone speed.

### Optional official entry point

The signing certificate was observed on [Obsidian 1.15.1 for Android](https://github.com/obsidianmd/obsidian-releases/releases/tag/v1.15.1). The pinned value is a certificate fingerprint, distinct from the APK digest. Other stores or versions may use different signing histories. There is no automatic fallback to another app.

```text
package    md.obsidian
APK        577cd2e1289c00a6c11b230b7bc562029a116382cb2b9dea2a24b5bb7495836e
cert       bd3bd52f4427b5ab7f8059d071a35e3de943c646546d32313da5f1cac254b7e4
URI        obsidian://open?vault=DotLab&file=DotTest%2FIdea-A7K4N6P9.md
```

See [Obsidian on Android](https://obsidian.md/help/android) and [Obsidian URI](https://obsidian.md/help/uri). A separate tap is required. A screen showing the specific vault, ID and sentence remains an independent acceptance condition.

### 中文摘要

本次复核了原签名 APK、证书、权限、四项实际载荷和未签名构建。核心测试 31 组，回执 17 例，Robolectric 56 例均通过。复用的 Android 10 和 14 系统模拟器记录对应同一份签名文件，两台各有一次首写读回和一次页面内只读复核通过，文件始终只有一份。以上时间包含软件模拟器的特殊时钟条件。Android 10 上有过返回旧预览的情况，务必先核对页面。官方 Obsidian 只观察到启动和空白画面，未看到指定笔记。真机授权、文件写读与重放、目标笔记显示、手机性能和耗电仍须分别验收。
