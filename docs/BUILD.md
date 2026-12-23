# Reproduce and verify · 构建与校验

## Identity

| Item | Pinned value |
| --- | --- |
| Release tag | `v0.1.0-alpha.1` |
| Package | `lab.dotbridge` · `0.1.0-test` · code 1 |
| Android | min 29, target and compile 35 |
| Signed test APK | `DotLab-v0.1.0-alpha.1.apk` · 53,712 bytes |
| APK SHA-256 | `3c7747ddf4416fee0ab90fb90f783a5acf718ea28b3974137935552d8d8ee73b` |
| Certificate SHA-256 | `864d74a8e2903717d7e186b305f70f927196c25d3597b0999e94c9d647da5039` |
| Unsigned APK SHA-256 | `ca50fcb05bb39aaaf859ac2b6218616a59ae0baa4a72534d4fe67610e87ea9b2` |

The self-signed test certificate lists a validity interval of 19 December 2026 to 19 March 2027 (UTC). Its common name is `DotLab local test only`.

The [release metadata](../release/alpha.json) keeps the tag and Android version distinct. The signed APK is the unchanged test build used on both emulators. Its one-off private key was not retained. Future builds use a different signer and cannot replace this installation in place. Check files against a trusted copy of the pinned values. A checksum fetched with a file is insufficient by itself to establish origin.

## Linux build

Use a full Git checkout of the tag. Requirements are Bash, coreutils, a JDK 21 on `PATH`, Python 3.11+, Android SDK Platform 35 revision 2 and Build Tools 35.0.0. Set `ANDROID_HOME` to the installed SDK. The Linux checks cover the platform JAR, aapt2, zipalign and the D8 and apksigner JARs. SDK tools are available from [Android Developers](https://developer.android.com/tools/sdkmanager). Respect the applicable license terms.

```bash
# Only if the SDK components are absent
sdkmanager 'platforms;android-35' 'build-tools;35.0.0'

# Offline after prerequisites are installed
bash tools/ci.sh --alpha
python3 -I tools/attribution.py
```

`tools/ci.sh --alpha` runs the host suite, validates selected SDK inputs, builds twice in distinct temporary directories, compares both APKs and checks the pinned unsigned digest. On Linux x86-64 the same unsigned digest was obtained with Amazon Corretto 21.0.13.1.2 and Debian OpenJDK 21.0.13+9. Other tool versions may change bytes. Java source order, ZIP order, compression, timestamps and alignment are fixed by [the build script](../tools/build.sh).

```bash
bash tools/test.sh                 # host file and receipt tests only
bash tools/build.sh --unsigned     # out/DotLab-unsigned.apk, no signing key
bash tools/build.sh                # also out/DotLab-test.apk, new disposable signer
```

The regular local build creates a temporary 3072-bit RSA test key, signs, validates and removes the key on normal exit. Do not distribute that new file as the pinned alpha. An abrupt process termination can interrupt cleanup. Keep `out/` private and out of source control. No Gradle, signing service or app dependencies are needed.

For [Robolectric](../tests/framework/README.md), explicitly download and verify the pinned public test artifacts once. The second command uses the prepared offline repository. If you already have it, skip preparation and supply `--repo` with the repository location.

```bash
python3 -B tests/framework/run.py --prepare
python3 -B tests/framework/run.py
```

## Verify the downloaded assets

Download all five assets to a fresh directory, for example `out/download`. From the project root, after the unsigned build, run the following.

```bash
(cd out/download && sha256sum -c SHA256SUMS.txt)
python3 -I tools/verify_apk.py out/download/DotLab-v0.1.0-alpha.1.apk
```

The verifier checks the full signed SHA-256, Android v3 signature and single certificate using [apksigner](https://developer.android.com/tools/apksigner). It also checks package, SDK values, flags, alignment, absence of declared permissions, unique ZIP entries and byte equality of the manifest, DEX, icon and resources against the unsigned rebuild. Only the signature-related entries may be added. The test certificate establishes continuity with this file. It makes no claim about the signer's legal identity.

## 中文操作提示

Linux 下先准备 JDK 21、Python 3.11+、Android SDK 35 修订版 2 和构建工具 35.0.0，设置 `ANDROID_HOME`。在预发行标签的完整 Git 检出目录运行 `bash tools/ci.sh --alpha`，即可离线执行本地测试并连续构建两次。运行 `python3 -I tools/attribution.py` 检查历史署名。可选框架测试的首次下载需另行执行。

安装前把五个发行附件放进空的 `out/download`，按上方命令检查清单、签名证书和实际载荷。原 APK 保留了模拟器实测时的内部版本。可重复得到的是未签名 APK。自行构建的测试签名每次都会变化，不能当作本次发布件。签名不同请勿强行覆盖安装。
