# 可选 Android 框架回归

只供想复核 Android 层的开发者使用。安装应用、构建 APK 和核心自动化测试都不需要本目录中的依赖。这里不调用 adb，不操作手机，不请求权限。

- 用 Robolectric 4.16.1 的 SDK 29、34、35、36 模拟 API 行为。JUnit 4.13.2，JDK 21，Python 3.11+，编译使用 Android SDK Platform 35。四个配置共 124 个用例，模拟 API、实际模拟器与物理设备测试单独报告。
- `FrameTest` 覆盖纯文本分享、样式转纯文本、夹带 URI、多项或不一致内容、取消、提供方、授权标志、目录标签、页面重建和新分享需再确认、未点击时不写入、SQLite 重开与唯一登记、只读与临时授权裁减、草稿有效期与失效逻辑、任务撤销和会话过期。
- `ProviderTest` 注册仅存在于测试进程内的虚构 DocumentsProvider，验证树 URI、目录元数据、独立文件描述符读写、满目录写入前拒绝、同名冲突不打开原件、名字变动、访问撤回、内容变化和只读重放。临时文件是真实的。模拟的提供方和授权不代表 ROM 上的系统服务。
- `dependencies.sha256` 列出 36 个测试运行依赖和 4 个模拟 SDK。测试首次下载合计约 0.9 GB。只用已准备好的依赖时可离线运行。依赖不进入 APK，不随源码分发。

若已按清单准备好本地 Maven 布局的目录，运行下列命令，将下方最后一项替换为自己的测试依赖目录。

```bash
python3 -B tests/framework/run.py --repo /path/to/verified-test-repo
```

若要明确选择从 Maven Central 和 Google Maven 取得这些公开测试依赖，可在项目根目录分两步执行。准备步骤只取缺少的清单项，核对摘要后退出。测试步骤强制 Robolectric 使用本地依赖，不下载额外组件。

```bash
python3 -B tests/framework/run.py --prepare
python3 -B tests/framework/run.py
```

测试在临时 JVM 内为 Robolectric 的文件描述符模拟打开 `java.base/java.io` 反射访问。此参数不影响系统、手机、APK 或正式构建。不要求改变 Android 存储权限。模拟结果不能替代系统文件选择器、真实安装的 App、实际语音或手机电量测试。
