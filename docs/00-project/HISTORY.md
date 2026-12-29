# 历史状态与旧里程碑（截至助手 beta11）

原记录按当时版本保留，包含已被后续版本取代的结论。接手请读[当前状态](CURRENT_STATUS.md)和[路线图](ROADMAP.md)。

墨蛟输入法助手 0.2.0-beta11（code 15）增加六种悬浮窗配色、长回答分段插入，修复中文空组合回车重复入队。API 35/37 模拟器验证两种 899 限制、回车与签名升级。[验证记录](../04-testing/ASSISTANT_BETA11.md)。

墨蛟输入法助手 0.2.0-beta10（code 14）本地包位于 release/assistant-beta10。增加快捷设置磁贴、长按退格与选区保护。API 35/37 模拟器做过回填和磁贴测试，API 37 的 SystemUI 曾崩溃。[验证记录](../04-testing/ASSISTANT_BETA10.md)。

墨蛟输入法助手 0.2.0-beta09（code 13）本地包位于 release/assistant-beta09。输入法窗口允许系统截图，去除空闲标题和提示，键位避让系统导航控件。API 35/37 手势与三键导航专项通过，ColorOS 真机待验。[验证记录](../04-testing/ASSISTANT_BETA09.md)。

墨蛟输入法助手 0.2.0-beta08（code 12）本地包位于 release/assistant-beta08。紧凑布局复用原 Vertick/Rime 离线拼音核心，回答工具栏使用有名称的图标。API 37 Debug、签名版候选测试通过，ColorOS 真机待验。[验证记录](../04-testing/ASSISTANT_BETA08.md)。

墨蛟输入法助手 0.2.0-beta07（code 11）本地包位于 release/assistant-beta07。可选回填输入法加入不联网的基础字母、数字和标点键位，并将回填动作集中到回答工具栏。22 项单测及 API 37 模拟器输入和回填通过。[验证记录](../04-testing/ASSISTANT_BETA07.md)。

墨蛟输入法助手 0.2.0-beta06（code 10）已本地打包至 release/assistant-beta06。新增可选「墨蛟文字回填」，手动启用和切换，确认后在光标处插入当前回答或上次截图解析。选文入口也可回传上次截图解析。API 35/37 模拟器验证不改剪贴板及切回键盘。ColorOS 待验。[验证记录](../04-testing/ASSISTANT_BETA06.md)。

墨蛟输入法助手 0.2.0-beta05（code 9）已本地打包至 release/assistant-beta05。已授权的 Shizuku 单图整页直提走绑定服务，API 37 模拟器验证了图片及 OCR 提交时宿主焦点保持。ColorOS 真机待验。[验证记录](../04-testing/ASSISTANT_BETA05.md)。

墨蛟输入法助手 0.2.0-beta04（code 8）本地测试包位于 release/assistant-beta04。新增不抢焦点只读回答浮层，选文回传隔离剪贴板操作。无输入法服务。22 项单测、Debug/Release、Lint 通过；API 35/37 只读/选文专项、API 37 截图链通过。ColorOS 和第三方宿主待验。[验证记录](../04-testing/ASSISTANT_BETA04.md)。

墨蛟输入法助手 0.2.0-beta03（code 7）已本地打包至 release/assistant-beta03。常态悬浮球无文字，所有附着状态固定 FLAG_SECURE。22 项单测、五模块 Lint 和 Debug/Release 构建通过，API 37 chain 及覆盖安装通过。ColorOS 真机待验。[验证记录](../04-testing/ASSISTANT_BETA03.md)。

# 墨蛟输入法助手 0.2.0-beta02 · code 6

本地真机测试包位于 release/assistant-beta02，尚未公开发布。调整悬浮球和设置窗口保护，增加单帧检查与本次运行内的诊断。22 项单测、五模块 Lint、Debug 和签名 Release 构建、API 37 模拟器专项见[测试记录](../04-testing/ASSISTANT_BETA02.md)。待 ColorOS 17 真机确认。

# 墨蛟输入法助手 0.2.0-beta01 · code 5

已移除自研 IME，发布路径 release/assistant-beta01。保留包名与签名，升级前切换到其他键盘。悬浮球、独立面板、复制返回、选文回传及按需快捷提交已实现。15 项 JVM、五模块 Lint 零错误、三版模拟器 QA 已完成，API 35 曾超时。已在 ColorOS 17 真机上完成测试（用户反馈）。[GitHub 公测发布](https://github.com/jiaoxiaojiao233/Moyu-IME/releases/tag/v0.2.0-beta01)。

[重构计划](墨蛟输入法助手_重构计划书.md) · [测试报告](../04-testing/ASSISTANT_BETA01.md)

---

以下为历史版本记录。

# v0.1.0-beta01 · 2026-12-17

- GitHub 公开仓库与公测下载入口：https://github.com/jiaoxiaojiao233/Moyu-IME ，版本 v0.1.0-beta01 标记为预发布；仓库上传说明见 docs/05-delivery/GITHUB_RELEASE.md。

- 当前公测包 0.1.0-beta01 / code4，release/beta01；同包名与签名覆盖 alpha03，保留所有旧版 APK。独立探针与用户原有未提交修改不纳入输入法发布。
- 修复键盘 AI 焦点：QuestionWindow + QuestionEditText/QuestionEditorTarget，宿主失去窗口焦点、问题有真实光标和原生选区；关闭恢复宿主。同一键盘/Rime复用，公开窗口API，不使用隐藏接口。
- 两入口增加明确「粘贴」，键盘 AI 支持系统粘贴/部分选区/复制/剪切；组合后粘贴一次，不自动读取或提问，问题不会写入宿主。返回、换目标、结束输入/重建视图清理草稿和窗口。
- 29项JVM、六模块Lint（0错误/47警告）和 Debug/测试APK/R8 Release通过；三版模拟器 focus/qa/keyboard/panel通过，API37另有100次独立问答、engine/touch/settings。最终Release在API35覆盖alpha03保留主题/震动，并验证真实AI焦点、中文和宿主恢复。
- 完整证据见 [beta01报告](../04-testing/BETA01_TEST_REPORT.md)，长期使用与合成反馈见 [公测说明](../05-delivery/公测与长期测试说明.md)。无本版ColorOS17真机或多天稳定性达标结论；截图/OCR/录屏共存仍按专项清单，既有证据不自动升级为本版通过。

以下保留 alpha 与既有接续历史。

# v0.1.0-alpha03 · 2026-12-16

- 版本 0.1.0-alpha03 / versionCode 3；沿用 dev.moyu.ime 和原签名。交付目录 release/alpha03，保留 alpha01/02。独立录屏探针及其 settings.gradle 修改保留在工作区，不纳入输入法源码归档或 APK。
- 已完成普通输入链路、分段选词/完整结束、候选展开、组合光标、延迟选区回调、512 有界事件队列、多指/长按/退格/空格滑动、编辑面板、字段适配、大小写及 16 项键盘设置。普通输入离线，用户学习关闭，JNI ABI 不变。
- 29 项 JVM 测试通过；三版专用模拟器完成 JNI、触摸、设置、字段、AI 隔离和拦截问答。双入口面板尺寸保持；API37 已完成 100 次独立问答输入及关闭，具体版本/次数/失败边界见 [alpha03 报告](../04-testing/ALPHA03_TEST_REPORT.md)。不把程序化输入当作物理触摸。
- 最终签名 APK 的 alpha02→alpha03 覆盖安装已在 API35/36.1 实测，同 appId，深色主题与震动开/关偏好保留；API37 另验证 R8 中文上屏。模型/凭据本次未专门设置做升级测试；存储结构和密钥身份未改变。
- 新增 [键盘操作说明](../05-delivery/键盘操作说明.md)、[ColorOS17 真机复测清单](../05-delivery/ColorOS17真机复测清单.md)。无真机连接，不能确认长期主力使用、帧延迟、WebView/Compose、厂商权限、截图/录屏共存或 16 KB ARM64 运行全部通过。

以下保留先前接续记录。

# 接续状态 · 2026-12-16

- 墨语输入法 v0.1.0-alpha02，签名包 release/alpha02/Moyu-v0.1.0-alpha02-arm64-release.apk。保留 alpha01，未对外发布。
- G7 双入口共用 AssistantPanel。API 37 模拟器实测空闲面板约 93 dp，长回答竖屏默认 171 dp，宽横屏 93 dp。尺寸不含键盘，详见 [测试记录](../04-testing/TEST_RESULTS.md)。
- 15 项单测无失败。已回归 50 次编辑隔离、30 次独立中文输入和模拟问答插入。用户反馈改版前 ColorOS 17 真机功能正常，本次面板需在相同设备复测。
- 下一步按 [设备矩阵](../04-testing/DEVICE_MATRIX.md) 验证大字体、分屏、其他默认键盘和旋转，再补录屏共存、安全窗口、原生 16 KB、获准模型质量与长期压测。真实密钥只从设置页录入。

---

# 0.2 路线图

已完成助手拆分、配置迁移、系统键盘协作、选文、复制返回及本地打包。已在 ColorOS 17 真机上完成测试（用户反馈）。下一步补充机型与专项记录，继续跟踪第三方键盘、OCR、录屏共存和稳定性。停止自研全功能键盘路线。beta06 加入可选文字回填。beta08 为可选键盘恢复原有离线拼音核心，维持紧凑界面和确认回填。beta09 优化键盘空闲界面与系统导航避让，移除输入法窗口自身的防截图标记。

---

以下为旧版输入法历史记录，仅用于追溯。

# 里程碑看板

beta01 已修复键盘 AI 的真实焦点/剪贴板编辑，增加三版模拟器专项与同签名升级验证，交付长期公测包。下一道验收优先 ColorOS17 的焦点恢复、原生菜单、横屏/分屏与多天日常输入；应用设置重设计和其他新功能继续后置。

alpha03 已完成 G5 的普通输入、分段组合、按需候选展开、触摸/编辑和键盘偏好迭代，并补实际 JNI 与三版模拟器回归。G5 尚需复杂编辑器、ColorOS17 手指输入与端到端性能验收；其余阶段的历史验收门槛不因本版构建而自动通过。下一版本优先修复真机反馈、完善无障碍、WebView/Compose、长时稳定和帧时间测试；应用设置全面重设计后置。

下表沿用批准计划的单人预算，未按本轮编程时间折算剩余工期。

|阶段|预算（人日）|本阶段已交付|下一道验收条件|
|---|---:|---|---|
|G0|3–4|工具链、源码锁、六模块、JNI 重建、CI 定义|第二台构建机复核原生依赖|
|G1|4–6|中文候选与隔离、独立问答回归|ColorOS 游戏与横屏恢复、错误上屏 0|
|G2|4–6|ADB 截图、两版模拟器及录制文件测试|ColorOS、系统和第三方录屏含音频、安全窗口|
|G3|3–5|投影授权、单帧、回调、预览|多图超时、旋转、锁屏、单应用分享|
|G4|4–6|三入口拦截与本机协议测试|获准的真实文本与视觉请求各至少一条|
|G5|8–12|全拼、英文、数字符号、字段与主题|长句分段、复杂编辑器和触摸性能|
|G6|6–9|流式、题型、OCR、凭据、会话|真机 OCR 基准、150 道人工题、模型拒答|
|G7|6–9|双入口紧凑面板、球、手势、框选、排序、诊断|ROM 权限、边缘适配、多图内存与回收|
|G8|6–9|APK、R8、签名、静态对齐与本地归档|持续压测、16 KB 设备、许可证、正式版验收|

五个高风险原型均有可执行入口。模拟器证据足以继续独立模块开发，未满足正式版门槛。已有上一版 ColorOS 17 正常使用反馈，后续复测新面板和专项矩阵，失败则保留明确降级，优先修复数据错误、隐私和输入阻塞。
