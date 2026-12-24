# Build and verify · 构建与校验

| Identity | v0.2.0-alpha.1 |
| --- | --- |
| Package | `lab.dotbridge.pilot` · version `0.2.0-alpha.1` · code 2 |
| Android | minimum API 29, compile and target 35 |
| Signed test APK | `DotLab-v0.2.0-alpha.1.apk` · 160,208 bytes |
| APK SHA-256 | `f4b85b3a95c5e84fad0dceffd2d26b90e1a17ca3e0d5b22f32338b1cd13a1d8b` |
| Signer certificate SHA-256 | `94b92d40604e78fbeae906c105435a2dcfc74ea4d04a189b1da49635e1d0c5f7` |
| Unsigned SHA-256 | `8be7d33dfa1afe95ab4f23c87646f98120dd8e2b8749581acb9e4d36fa35b5a6` |

The one-off test certificate `CN=DotLab local test only` is valid from 2026-12-24 07:33:37 UTC through 2027-12-24 07:33:37 UTC. The private key is excluded from distribution and is not retained for updates. These checks verify the identity of the artifact, without asserting the publisher's legal identity. The old `lab.dotbridge` package and this Pilot have distinct signers. They can coexist. Never uninstall to force an update. No signing continuity is promised for another Pilot build.

## Reproduce the unsigned APK

Use Linux x86-64 with Bash, coreutils, JDK 21, Python 3.11+, Android SDK Platform 35 revision 2 and Android Build Tools 35.0.0. Set `ANDROID_HOME` to the installed SDK and put JDK 21 on `PATH`. See [SDK Manager](https://developer.android.com/tools/sdkmanager) and respect the upstream terms. The build uses only platform APIs. It does not use Gradle, a hosted signing service or an application library.

```bash
# Only if the Android inputs are missing
sdkmanager 'platforms;android-35' 'build-tools;35.0.0'

# From the reviewed source tree, offline once the build inputs are installed
bash tools/ci.sh --alpha
# In a full clone with history
python3 -I -B tools/attribution.py
```

The [build script](../tools/build.sh) fixes input order, timestamp, ZIP layout and alignment. The alpha check runs the tests, verifies [selected SDK inputs](../release/sdk-linux.sha256), rebuilds in two fresh temporary directories, compares the results byte-for-byte and checks the pinned unsigned digest. The local release build used Corretto 21.0.13.1.2. Other tool versions can change the output.

```bash
bash tools/test.sh                 # Core and receipt tests only
bash tools/build.sh --unsigned     # out/DotLab-unsigned.apk
bash tools/build.sh                # Also signs out/DotLab-test.apk with a new temporary key
bash tools/build.sh --receiver     # Optional synthetic receiver for an isolated emulator
```

Use the last command only for the [receiver fixture](../tests/receiver). It requests no permissions and checks a fixed fictional text. The build does not install anything. Both local signing modes generate a new disposable RSA test key and remove it on normal exit. An interrupted invocation can leave sensitive files. Keep `out/` private. Local test signatures differ from the approved APK.

## Optional tests

For [Robolectric](../tests/framework/README.md), fetch the 40 pinned public inputs once, then run the offline framework suite. The first step requires internet access. With an existing test repository skip preparation and pass its path via `--repo`.

```bash
python3 -B tests/framework/run.py --prepare
python3 -B tests/framework/run.py
```

For TLS, device binding, cancellation and MCP stdio, follow the [private companion environment instructions](BRIDGE.md#reproduce-locally-without-a-phone). Run `bash tools/test-link.sh` in that isolated Python 3.12 environment. None of the above commands connects to a user's Android device.

## Check all six assets

Save the six release attachments together under `out/download/` in a clean checkout. The deterministic source ZIP contains only reviewed, regular UTF-8 Git blobs. GitHub's auto-generated source archives are separate. Start with a trusted copy of [the manifest](../release/alpha.json) or these pinned values. Checksums fetched from the same place as the APK alone cannot establish origin.

```bash
(cd out/download && sha256sum -c SHA256SUMS.txt)
python3 -I -B tools/verify_apk.py out/download/DotLab-v0.2.0-alpha.1.apk
```

The verifier checks SHA-256, alignment, Android v3 signature and sole certificate with [apksigner](https://developer.android.com/tools/apksigner). It checks the package, versions, four permissions, exported and private components, limited queries and safety flags. It rejects unexpected ZIP entries and compares the manifest, DEX, icon and resources with the unsigned rebuild. Only signature metadata may be added.

## 中文操作提示

先核对表中的包名、安装包摘要、证书摘要和有效期。用 JDK 21、Python 3.11+、Android SDK 35 修订版 2 与构建工具 35.0.0，在项目根目录运行 `bash tools/ci.sh --alpha`。可复现的是未签名文件。自行签名不具备相同安装身份。下载六个附件后用上方两条命令检查清单、签名和应用内容。源码压缩包不包含 Git 历史，核验署名、标签和发行记录需要完整 Git 克隆。可选私有主机需要单独准备 Python 3.12 和锁定依赖。

本次测试证书从 2026 年 12 月 24 日至 2027 年 12 月 24 日有效。请保留旧版，不要尝试跨签名覆盖安装。不要向任何人发送私钥、配对信息或设备日志。
