# What can reach the phone? · 哪些入口现在可用

**手机本地项目可以独立运行。远程操作需要已配对、手机可达且用户控制的主机。** 本仓库没有开通云转发服务，也不需要某一台个人电脑。没有安全的网络路径时请保持离线。以下核对截至 2026-12-24，产品功能会随账号、工作区、地区、客户端和版本变化。

## Four clients, four separate checks

| 入口 | 可验证的最小路径 | 本次证据与尚缺条件 |
| --- | --- | --- |
| Dot 通话 | 先生成虚构提案。若通话明确提供已连接的工具，再让它调用 `phone_status`。 | 当前没有已配对的 DotLab 工具。口述、文字和手机分享只证明人工交接。没有证明通话可以发起授权文件请求。 |
| 普通 ChatGPT | 官方帮助明确将自定义 MCP 的连接步骤限定在网页端。Business 的管理员或所有者、Enterprise/Edu 中获准的成员可按工作区策略操作。 | 本项目未配置。手机聊天和 Live 能否用到已连接的具体工具，需在各自入口验收。不能把一处写权限推给另一处。 |
| 本地 Codex | 单一可信账户在主机上运行 [stdio 适配器](BRIDGE.md)，CLI 调用明确批准的工具。 | 在隔离 Linux 主机上使用真实 Codex CLI 的 app-server 接口，走完 MCP 调用和 Android 模拟器文件往返。没有调用付费模型，没有在用户电脑或手机上运行 CLI。 |
| 云 Codex | 任务环境能访问获准的私有主机时，可以发受控请求。另一条候选路径是产品支持的 Secure MCP Tunnel。 | 云任务内通过同一隔离实验环境的主机发请求，Android 模拟器用回环映射主动连接。没有到外部手机的路由，也没有跨账号或跨互联网验收。 |

Available features are scoped to the calling product. The [ChatGPT custom MCP guide](https://help.openai.com/en/articles/12584461-connecting-custom-mcp-servers-in-chatgpt) describes supported workspaces, web setup, approvals and administrative controls. [ChatGPT Voice](https://help.openai.com/en/articles/20001274-chatgpt-voice) describes Live with eligible plugins. The custom MCP FAQ specifies web-only connection setup. Visibility of a plugin in one client is insufficient evidence of read or write access from another. Neither page attests to a specific account's available actions. [Codex MCP](https://developers.openai.com/codex/mcp/) describes local stdio. The [app-server reference](https://developers.openai.com/codex/app-server/) describes the client interface. [Cloud internet settings](https://developers.openai.com/codex/cloud/internet-access/) do not establish a private route to a handset.

### Moving from a lab to a real endpoint

1. Start with [a no-file probe](BRIDGE.md#first-connection-with-no-folder). Then use the [fixed-file check](BRIDGE.md#one-command-acceptance-on-the-trusted-host) on an already reachable private host. Verify an independent read and inspect the phone file. This isolates the phone and transport from AI client setup.
2. If the product and workspace support it, [Secure MCP Tunnels](https://developers.openai.com/api/docs/guides/secure-mcp-tunnels) can connect a private stdio server to an approved OpenAI context over outbound HTTPS. The private machine still needs a route to the phone. Creating or editing a tunnel requires Platform Tunnels `Read + Manage`. Running the client or selecting a tunnel for an app requires `Read + Use`. Workspace app access is separate. A tunnel supports private testing and cannot serve as a public plugin submission endpoint. The owner must decide on data flow, costs, principals and tool policy before any such setup. No tunnel, token, public listener, firewall change, new workspace or external transport is part of this release.
3. Use one authorized principal per host profile. Do not connect a shared multi-user account to the same operation socket. A new client must independently list the tools, observe the right live task, create a different synthetic file, read it back, repeat the write, fail an outside-scope operation and lose access on stop. Capture both phone-side and client-side evidence. A product confirmation may still be required. A label such as `dot` is never authentication.

## Why a narrow Android client?

The same acceptance case for every option is a new disposable note under a chosen child directory, an independent byte-for-byte read, no duplicate or overwrite on a replay, rejection outside the child, then opening precisely that note with explicit user control.

| Option | Documented or observed fit | Decision |
| --- | --- | --- |
| Share sheet or plain deep link | Convenient for an explicit handoff or opening a known file. A link alone cannot prove a write, version or independent read. | Retain as optional UI. |
| [Android Remote Control MCP v1.14.0](https://github.com/danielealbano/android-remote-control-mcp/tree/v1.14.0) | Reviewed the versioned source and settings. It includes selectable tools, local SAF locations, per-location write and delete switches, bearer and OAuth options, and a server on Android. The general write handler returns a status. Independent replay, version and byte equality would need separate enforcement. | No phone installation or tunnel test. Its many optional controls are useful for broader tasks. They exceed this particular test's scope. |
| A small change to that project | The file handler/provider split is useful. A complete change here would also touch session authority, transport direction, lifecycle, journal, review UI and tests. The published tunnel is tied to upstream signed builds. A fork must preserve upstream GPL terms and attribution. | No fork and no upstream code in the APK. |
| This independent pilot | Android's folder picker, a small create-only journal, offline page tests, an outbound authenticated client and two optional foreground actions. | Controlled emulator evidence in [EVIDENCE.md](EVIDENCE.md). No general screen reader, remote command runner or app inventory. |

Upstream references used for the review include [file handlers](https://github.com/danielealbano/android-remote-control-mcp/blob/v1.14.0/app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/mcp/tools/FileTools.kt), [location policy](https://github.com/danielealbano/android-remote-control-mcp/blob/v1.14.0/app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/data/model/StorageLocation.kt), [authentication choices](https://github.com/danielealbano/android-remote-control-mcp/blob/v1.14.0/app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/mcp/auth/BearerTokenAuth.kt), [permission settings](https://github.com/danielealbano/android-remote-control-mcp/blob/v1.14.0/app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/screens/settings/PermissionsSettingsScreen.kt) and [license](https://github.com/danielealbano/android-remote-control-mcp/blob/v1.14.0/LICENSE.md). Optional controls do not imply every permission is mandatory for file use.

## Without a PC · 不依赖电脑

**当前可做**　在手机的项目页用自选测试目录读写受限文本、保留旧版本、把单篇 Markdown 编译到静态 HTML 并测试标题。编译、解析、文件重开与摘要计算都在 Android 进程中执行。设备探查只提供 Android API 级别、应用私有卷可用空间档位、目录模式和内置测试能力。不会读取完整应用清单、设备标识或真实项目路径。

**当前做不到**　没有验证手机上的任意仓库编译、Gradle、Node、Python、原生 Codex CLI、跨网无主机远控或全天后台运行。[Termux 的 RUN_COMMAND 接口](https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent)要求专门权限和外部应用执行开关，授权范围远大于一次固定构建。Pilot 不申请此权限，不开启外部命令，也不依赖 Termux。未来如有具体编译器需求，先单独验证固定工具、隔离输入、资源限额和可审阅产物。云端测试结果必须标明运行位置。

**主机选择**　联网服务可以放在已有、本人可控的私有 Linux 主机。Linux x86-64 上已实跑。另按 CPython 3.12、Linux ARM64、glibc 2.34 的目标下载了[锁定清单](../bridge/requirements.lock)中 29 个 wheel，全部哈希匹配。该结果只证明依赖可取得，未验证 ARM 主机运行与功耗。对照 PyPI 的同版本文件和清单哈希，`cffi`、`cryptography`、`pydantic-core`、`rpds-py` 均没有通用 wheel 或 Android ARM64 wheel。不能直接把这套 Linux 二进制安装步骤套到 Termux。没有安装手机软件、改动路由或部署服务器。

## App actions · 应用动作边界

### 唤起与选择

启动器、最近任务和纯文本分享是本版入口。设备已提供且本人选择的入口优先。唤起应用本身不授予文件或任务权限。

| 入口 | 核实结果 | 适用边界 |
| --- | --- | --- |
| 系统助手或实体键 | Android 10 起的 [RoleManager](https://developer.android.com/reference/android/app/role/RoleManager#ROLE_ASSISTANT) 提供助手角色与可用性查询。 | 是否开放给某个候选、长按键映射、地区和 ROM 差异需真机确认。Pilot 没有注册助手，不拦截电源键，不改变现有助手。 |
| 快捷设置 | Android 支持 [Quick Settings tile](https://developer.android.com/develop/ui/views/quicksettings-tiles)。[Obsidian Android](https://obsidian.md/help/android) 自有“打开指定笔记”等磁贴与启动器快捷方式。 | 现成笔记入口可对照验证已打开的测试库。它没有替 Pilot 建立 AI 授权。Pilot 本身还没有磁贴。 |
| 侧边入口、浮窗 | 优先由本人将现有应用加入设备已提供的侧边栏。 | 未核实具体 ROM 的侧边栏。Pilot 不占用悬浮窗口、不要求后台常驻。 |

### 操作边界

- **应用**页按需检查 [Obsidian](https://obsidian.md/help/android) 签名，按已有文件推荐最少能力。候选可单选、全选或清空。只有本次明确勾选的建议权加读取权才允许主机提议，逐条等待手机确认。文件分享通过 [Android Sharesheet](https://developer.android.com/training/sharing/send) 交付纯文本。选择接收应用可能当即交付全文。不要在第三方账户上试发。
- [Obsidian URI](https://obsidian.md/help/uri) 只发送库名和相对文件名。已有共享 Device storage 测试库可以做同篇验收。App storage 的私有笔记不在 SAF 范围。没有合适的测试库就只核对普通文件。Obsidian 官方说明其 Device storage 模式会请求“所有文件”访问。若尚未具备相应访问条件，跳过此项，不为测试新增权限。Pilot 不申请“所有文件”。
- [媒体搜索 Intent](https://developer.android.com/guide/components/intents-common#Music) 的实际处理取决于接收方。尚未核验网易云音乐和 YouTube Music 的应用内搜索、播放或账号权限。微信只考虑未来的草稿预览，任何真实发送另需本人授权及平台确认。本版没有上述专用适配。
- [ChatGPT 语音帮助](https://help.openai.com/en/articles/20001274-chatgpt-voice)将 Live 视频与屏幕分享列为按客户端、版本及方案开放的功能。本人主动分享当次画面不等于授予点击或文件权限。
- 屏幕内容、媒体分析、实际点击是三种不同能力。本版均未实现。B 站、Plex、YouTube 的画面和受保护内容没有验收。将来若评估 [MediaProjection](https://developer.android.com/media/grow/media-projection)，需由本人按次主动选择并保留系统停止控制。遵守受保护内容限制。不依赖[无障碍服务](https://developer.android.com/guide/topics/ui/accessibility/service)，不自动恢复被系统关闭的权限。
