# DotLab 安卓试写

[English](README.md) · [手机验收单](docs/ACCEPTANCE.txt) · [构建与校验](docs/BUILD.md) · [测试证据](docs/EVIDENCE.md)

用一条虚构想法，检查手机能否在你选定的空目录里创建一份 Markdown 笔记。DotLab 写完会关闭文件，再重新打开，逐字节比对。重复同一请求时只读复核。

**预发行 v0.1.0-alpha.1**

面向 Android 10 及以上版本（API 29+），中文界面。包名 `lab.dotbridge`，系统显示 `0.1.0-test`，版本码 1。预发行沿用做过模拟器验证的同一份测试签名 APK，未配置正式版签名，不保证后续覆盖安装。

[下载测试 APK](https://github.com/SheungYuPau/dotlab-android/releases/download/v0.1.0-alpha.1/DotLab-v0.1.0-alpha.1.apk) · [预发行页和校验清单](https://github.com/SheungYuPau/dotlab-android/releases/tag/v0.1.0-alpha.1)

### 安装前

只使用预发行页的签名包。先核对下方文件 SHA-256 和[签名证书](docs/BUILD.md)。保持系统安全防护开启。如系统允许从选定来源安装，由本人确认，装完撤回该来源的安装权限。遇到签名冲突或系统拦截就停下。无需 root、调试、账号、联网或“所有文件”权限。

```text
3c7747ddf4416fee0ab90fb90f783a5acf718ea28b3974137935552d8d8ee73b
```

### 写入一条样例

1. 在设备共享存储准备独立、不同步、可丢弃的 `Documents/DotLab/DotTest`。只选空的 `DotTest` 子目录。避开真实笔记、库根和 Obsidian 的 App storage。
2. 把下面整行粘贴到 **试写 · DotLab**，或通过系统分享纯文本。每次都要看清预览中的编号和正文。收到分享只会显示提案。

```text
dot A7K4N6P9 虚构：月球图书馆每周三借出一朵云。
```

3. 点 **选择 DotTest 子目录**，在系统选择器里仅授予这个子目录读写权。核准界面显示的位置，再点 **确认写入并读回**。`Idea-A7K4N6P9.md` 里只写从 `虚构：` 开始的 51 字节正文。
4. 点 **复核原请求（不重写）**。应得到 `REPLAY_VERIFIED`，且仅有一份原样文件。退出后重试，使用原请求，从相同入口重选原子目录。
5. 只有 Obsidian 已能访问同一个一次性 Device storage 测试库 `DotLab` 时，才点 **在 Obsidian 打开同一条**。亲眼核对库名、标题编号和完整正文。需要增加权限就跳过。

`dot`、`chat`、`codex` 都是输入标签，不能证明来源。提案由人分享或粘贴，回执由人选择是否复制。没有自动交接、后台遥控、账号接入或远程回传。[安全边界与出错处理](SECURITY.md)

### 已测范围和卸载

Android 10 和 14 模拟器上的文件写读和重放通过。其中一次已启动官方 Obsidian 活动，未看到目标笔记。真机存储、目标笔记实际显示、语音到文件的完整流程和耗电仍待验证。部分系统提供方可能返回本版不支持的目录标识。

点 **结束本次试写** 退出。卸载应用会移除本地去重记录，已写入的共享测试文件会保留。先核对，再由本人仅清理测试材料。清空应用数据或重新安装后，原有去重记录会丢失。

[贡献规则](CONTRIBUTING.md) · [MIT 许可](LICENSE) · [依赖说明](THIRD_PARTY.md) · [发行流程](docs/RELEASE.md)
