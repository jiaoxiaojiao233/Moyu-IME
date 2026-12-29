[当前状态与对应报告](../00-project/CURRENT_STATUS.md) · [助手历史版 beta01 测试报告](ASSISTANT_BETA01.md)

---

以下为历史版本记录。

# 墨语 0.1.0-beta01 · 2026-12-17

Android15/16.1/17 专用模拟器的 focus、qa、keyboard、panel 检查通过，原生 AI 编辑框和宿主窗口的真实焦点有断言。29 项 JVM 单测通过；六模块 Lint 0 错误、47 警告。API37 另完成 50 次 AI 往返与 100 次独立问答创建/输入/关闭，以及 engine/touch/settings。最终 R8 包在 API35 从 alpha03 覆盖安装，设置保留，并验证 AI 中文输入与焦点恢复。完整条件、边界和原始报告见 [beta01 测试报告](BETA01_TEST_REPORT.md)，交付验证在 release/beta01/VERIFY.txt。无本版真机及连续多天稳定性结论。

# 墨语 0.1.0-alpha03 · 2026-12-16

本版 29 项 JVM 单测与六模块 Lint（0 错误、46 警告）通过，Android15/16.1/17 三版专用模拟器完成 Rime JNI、触摸、设置、大小写、编辑、字段、AI 隔离、面板与拦截问答验证。完整的测试条件、逐项范围、性能及失败复测见 [alpha03 自动化测试报告](ALPHA03_TEST_REPORT.md)。签名、对齐、原生/词库及交付校验见 release/alpha03/VERIFY.txt。无真机通过结论。

# 墨语 0.1.0-alpha02 面板回归 · 2026-12-16

用户反馈调整前版本已完成 ColorOS 17 真机验证，各项功能正常。未提供具体型号、系统补丁和分项数据。以下新版结果来自 API 37 专用模拟器，未在用户手机上操作。

同一台 720×1500、300 dpi 模拟器，使用墨语 Debug 为默认输入法。通过 tools/emulator.ps1 的 -Check panel 分别打开键盘 AI 和悬浮球对应的 AssistantActivity，用合成长文本测量实际布局。检查面板底部不越过按键区、顶部在屏内，比较两处控件与高度。未模拟厂商后台启动权限或实际悬浮球手势。

|方向|键盘 AI|独立问答|
|---|---|---|
|竖屏，空闲 / 长回答 / 手动展开|93 / 171 / 289 dp|93 / 171 / 289 dp|
|宽横屏，空闲 / 右侧滚动长回答|93 / 93 dp|93 / 93 dp|

尺寸按密度取整，仅含面板，不计候选栏、键盘、系统栏和外边距。竖屏核验折叠和请求中停止按钮，横屏核验滚动能力。

- qa 检查通过。中文拼音提问，拦截 1 次模拟请求，确认追问、重试、插入操作可见，手动插入完整回答。未调用外部模型。
- ime 检查通过。50 次键盘内往返无宿主误写，30 次独立问答打开、中文输入与关闭。
- JDK 17 离线构建 Debug、测试 APK、R8 Release 成功。单测 15 项无失败，app 的 lintDebug 为 0 错误、15 条警告。旧版全模块统计另列。
- 发布物签名、源码提交及对齐证据见 release/alpha02/VERIFY.txt。其他功能沿用下方历史记录，不据此推定新版真机已通过。

# 墨语 0.1.0-alpha01 验收记录

2026-12-16，Windows，JDK 17，AGP 9.2.0，Gradle 9.4.1。测试期间使用专用 Google APIs x86_64 模拟器、ARM64 原生库转译，720×1500、300 dpi。测试按完成时间累计，结果只适用于所列场景。签名包验证记录和散列见 release/VERIFY.txt 与 SHA256SUMS.txt。

|测试|结果和边界|
|---|---|
|编译|clean 后构建 Debug、测试 APK、R8 Release 并运行 lintDebug 与 testDebugUnitTest。修订导航区域后又增量构建通过。|
|单测|15 项通过，0 失败。EditorTest 3，AnswerTest 6，ChatTest 6。含 500 组目标切换、10,000 次内存字符提交、150 组规则断言、分片中文、拒答、截断、HTTP 异常、取消、模型列表。|
|Lint|6 模块 0 错误，47 条警告，含硬编码文案、版本更新、RTL、无障碍交互、View 构造与绘制分配等。|
|Release|三台模拟器均安装、启动、选择默认 IME，在系统设置搜索实际输入 nihao，首候选上屏为「你好」。API 37 上 R8 Release 另做一次 Shizuku 本机单帧测试。|
|Debug 编辑|API 35、36、37 各在专用宿主完成一次中文提交、50 次本地编辑往返并校验宿主未变、30 次独立问答创建、中文提交和销毁。未等同于游戏内 30 次悬浮球唤起。|
|Shizuku|官方 v13.6.0，分别从 ADB 以 shell UID 启动，授予模拟器测试包权限。API 35 与 37 各通过 30 次从本机测试页调用 UserService、解码与预览。无单手机无线配对测试。|
|并发录制|API 35 运行 adb shell screenrecord，30 次预览均成功，输出 MP4 时长 67.72 秒（计划 68 秒），OpenCV 可读取 1,082 帧。此录制不含音频，未逐帧判定冻结或黑帧。不能推断系统录屏、第三方投影或视频会议共存。|
|MediaProjection|API 35 通过系统完整屏幕授权，单次截图进入本机预览，dumpsys media_projection 已无活动投影，OCR 正确读出合成题干与英文选项。此场景使用带原生 x86_64 OCR 的 Debug 包。|
|三入口|API 37 Debug 的 chain 路径测试同进程键盘提问和插入、宿主退后台后默认输入法剪贴板提问和复制、Shizuku 图像预览提交。三次均走 OkHttp 拦截器，每入口一次，使用虚构响应。验证了 Keystore 读写与悬浮前台服务开关。未测试所有手势。|
|OCR 入口|API 37 原生 x86_64 测试包 scan 路径，Shizuku 截图 → 本机 OCR → 一次拦截请求，无 JPEG data URL。|
|安全约束|无真实模型密钥、未请求付费服务。未对真实软件执行隐私内容采集。只做代码和清单审查，未完成网络抓包、受保护窗口与留存全矩阵。|

## 归档重建

签名包内记录业务代码提交 58f2366。源码归档的 Git HEAD 包含其后的测试脚本和文档。将源码 ZIP 解压到独立目录，在本机已有 JDK、SDK、签名文件和 Gradle 缓存条件下运行 gradlew.bat --offline testDebugUnitTest :app:assembleRelease。比较两个 APK 内所有解压条目，差异仅为 META-INF/version-control-info.textproto（归档没有 .git）及 assets/notices.txt 的 CRLF/LF。代码及原生库内容相同，整包 SHA-256 不同。没有独立机器上的可复现性结论。

## 调试中出现的失败

API 35 测试进程重启时曾出现 PHASE_SERVER_WAIT_IME，先切换独立 Release，等测试宿主获得焦点再选回 Debug 后，tools/emulator.ps1 完整重测通过。首轮 MockWebServer 主机名与仅测试允许的 localhost 不符，修正测试 URL。跨进程匿名 ResultReceiver 曾导致 BadParcelableException，改用框架基类句柄后链路重测通过。初次自动化测试误将另一进程的视图当作本进程视图，后改为仅测试 APK 内的 UiAutomation 操作本应用的合成页。设备权限通过标准系统对话框处理。

API 35 转译 ARM64 的 Tesseract 初始化发生 SIGSEGV，堆栈位于原生歧义表解析与 sscanf。换为原生 x86_64 测试包通过。当前对 x86_64 设备运行 ARM64 OCR 加入限制，API 37 Release 测试页操作后返回设置，未观察到新崩溃。需在原生 ARM64 设备测试，不能据此确认所有 ROM 行为。
