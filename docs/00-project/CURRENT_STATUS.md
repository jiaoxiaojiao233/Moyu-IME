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
