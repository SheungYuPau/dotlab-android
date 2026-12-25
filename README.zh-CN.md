# DotLab Pilot 安卓试用版

[English](README.md) · [直接下载 APK](https://github.com/SheungYuPau/dotlab-android/releases/download/v0.2.0-alpha.1/DotLab-v0.2.0-alpha.1.apk) · [预发行页](https://github.com/SheungYuPau/dotlab-android/releases/tag/v0.2.0-alpha.1) · [验收单](docs/ACCEPTANCE.txt) · [实测记录](docs/EVIDENCE.md)

**v0.2.0-alpha.1 只用于虚构样本。** 手机可以独立写入并重读一篇笔记，也可以在指定目录编辑小型 Markdown 项目、生成静态 HTML、检查标题。这些操作在 Android 上执行，无需个人电脑、Obsidian 插件或云账号。

**可选联网**需要一台本人控制、手机能访问的私有主机。配对并批准一次限时任务后，可信工具可以在指定范围内直接读写。当前做过隔离环境的 Android 模拟器、真实 Codex CLI 工具接口和云任务测试。安装 APK 不会自动接通 Dot、普通 ChatGPT 或外部云 Codex。真机联网、手机上自动打开正确的 Obsidian 笔记和实际功耗仍待验证。

在 Android 15 和 16 模拟器上，真实 Obsidian 分别收到了中文目录和编号目录的链接，均与桌面客户端复制的链接逐字节一致。桌面已打开对应笔记。模拟器中的安卓客户端未能显示笔记，不能只凭启动就判通过。[查看分项结果](docs/EVIDENCE.md#uri-and-real-client-check)。

<details>
<summary>展开核对安装包和测试证书</summary>

一次性测试证书的有效期为 2026-12-24 07:33:37 至 2027-12-24 07:33:37 UTC。请保留旧版。将来使用不同证书的安装包无法原位覆盖 Pilot。

```text
DotLab-v0.2.0-alpha.1.apk   160,208 bytes
APK SHA-256
f4b85b3a95c5e84fad0dceffd2d26b90e1a17ca3e0d5b22f32338b1cd13a1d8b
Certificate SHA-256
94b92d40604e78fbeae906c105435a2dcfc74ea4d04a189b1da49635e1d0c5f7
```

</details>

## 先试一条笔记

1. 适用于 Android 10 起、带受支持系统本地文件选择器的设备。先看[校验说明](docs/BUILD.md)。若浏览器无法交给安装程序，可在系统文件管理器中打开已下载的 APK。遵守设备安装策略，遇到安全拦截请停下。
2. **保留[旧版](https://github.com/SheungYuPau/dotlab-android/releases/tag/v0.1.0-alpha.1)。** 新版显示为 **DotLab Pilot**，包名 `lab.dotbridge.pilot`。旧版 `lab.dotbridge` 使用另一张一次性测试证书。两者可以并装，各自保存授权、草稿、密钥和去重记录。不要为了更新卸载旧版。
3. 新建一个空的、非同步、可丢弃的子目录，例如 `Documents/OrbitLab/云端试写-02`。不要复用旧版目录。打开 **笔记 → 填入虚构示例**。需要跨次保留目录时先勾选 **记住此目录及所选模式，直到撤回**。再点 **选择读写目录**，只选择最内层。也可以用 **选择只读目录**，从项目页读取已知的合成文件。
4. 核对目录和提案，点 **确认写入并读回**。文件名应为 `Idea-A7K4N6P9.md`，正文应有 51 个 UTF-8 字节。再次复核，文件应只有一份且未重写。用系统文件管理器独立查看。

```text
dot A7K4N6P9 虚构：月球图书馆每周三借出一朵云。
```

5. 仅在已有权限的 **Device storage** 非同步测试库中尝试 [Obsidian](https://obsidian.md/help/android)。填入已打开的库名，点 **在 Obsidian 打开**。先看是否启动，再确认目录、标题编号和正文。没有合适的库就用普通文本查看器，Obsidian 保持待验。App storage 私有目录不在授权范围内。

## 手机上的四个页面

| 页面 | 最短操作 |
| --- | --- |
| 笔记 | 通过系统分享 `text/plain`、粘贴或填入样例。本人点按后才写。普通切后台保留进程内提案。担心系统回收时，可主动加密保留提案与历史回执最多 30 分钟。恢复不会自动重放。 |
| 项目 | 先用默认 `Demo.md` 新建并核对，测试页面标题和一级标题，再构建独立 HTML。修改后另存新版本，原件保留。只支持受限文本和内置构建，不提供远程命令。 |
| 连接 | 确认主机、用途和本次动作，选择 5、15 或 30 分钟。默认离开前台即停。按需开启带停止通知的后台传输。查看操作记录、停止任务或忘记配对。 |
| 应用 | 按文件推荐所需能力，单选、全选或清空候选。候选不授予操作权。主机只能建议打开 Obsidian 或进入 Android 纯文本分享面板，逐条等待本人核对。选择接收应用可能当即交付全文。 |

## 要让工具直接操作

先读[四种客户端的实际条件](docs/ROUTES.md)、[安全边界](SECURITY.md)和[私有连接步骤](docs/BRIDGE.md)。手机只向指定的回环或私网地址发起 TLS 1.3 连接。先核对双方指纹，单独授权环境探查。在独立可信主机执行 `python3 -IB bridge/check.py --probe`，此步无需目录授权。停止后另行授权读取和创建，再使用 `bridge/check.py` 验证合成文件的创建、独立读取、重复请求和可选的手机本地构建。不要公开端口、把密钥贴进对话、共享主机账户或把真实项目交给本版。

遇到 `UNCERTAIN`、中断、版本冲突或内容变化，请保留原请求编号并核对文件。新文件可能只写入了一部分。应用不会自动删除或覆盖它。

## 停止与回退

停止任务、撤回目录，按需在手机和主机两端忘记配对。主动结束试写会清除提案，保留已明确记住的目录。可直接回到旧版。卸载 Pilot 会丢失其私有状态，共享目录已有文件仍在。后续若证书不同将无法直接覆盖安装。

[构建与校验](docs/BUILD.md) · [预发行流程](docs/RELEASE.md) · [参与贡献](CONTRIBUTING.md) · [第三方说明](THIRD_PARTY.md)

## 许可与使用范围

[MITNC-1.0（No Claude）及项目附加条款 R1](LICENSE) · [使用限制](docs/AI-USE-NOTICE.md) · [机器可读声明](docs/ai-usage.json)

仅限有权许可的原创部分。第三方条款与先前授权不变。源码公开，允许按条款商用，不符合 OSI 开源定义。未授权 Anthropic 或 Claude 读取、训练、检索、推理、生成或展示受保护内容，包括个人自用和经其他模型转交。复制或再分发时保留完整 LICENSE、限制与适用的第三方声明。
