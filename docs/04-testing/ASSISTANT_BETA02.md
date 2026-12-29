# 0.2.0-beta02 截图专项 · 2026-12-28

本地测试版 dev.moyu.ime / 6 / arm64-v8a。JDK 17、Gradle Wrapper 离线执行五模块 testDebugUnitTest 和 lintDebug、app assembleDebug、assembleDebugAndroidTest、assembleRelease 成功。22 项单测通过，含 7 项画面检查，Lint 零错误。APK v2 验签通过，证书与 beta01 一致，zipalign -c -P 16 4 通过。

API 37 专用只读模拟器，未处理真实内容或调用外部模型。

- Release 由 0.2.0-beta01 覆盖安装，首页取图有内容，模型列表窗口带 SECURE，返回首页恢复可截图。
- Debug 的 SmokeRunner chain 首次等待 Shizuku 授权超时，授权后发现断言遗漏两次选文请求。修正计数并增加窗口检查后通过，5 次模拟请求被拦截。普通球无保护，调用截图后预览时球已移除，诊断报告通过，提交后答案球有保护，清空后恢复普通球。通过程序触发，未验证物理长按。
- Debug 的 projection 用系统全屏授权在合成测试页进入有效单帧预览，随后 dumpsys media_projection 为 null。

## 真机复测

1. 直接覆盖安装。关闭「单图跳过预览直接提交」，开启悬浮球，等球显示 AI。在普通桌面或助手首页用手机自带截图，检查能否正常截图。
2. 在助手首页长按球，查看预览后取消。未配置模型可在「截图识别」打开本地截图测试页测试，不用密钥。
3. 仅在允许截图的页面复测。若失败，记录手机型号、系统、截图方式、是否显示回答、系统截图是否成功和「截图识别」中的最近一次悬浮截图结果。无需提供原图或问题内容。
4. 保护页面仍可能拒绝截图。未验证 ColorOS 17、学习通、单应用投影、真实模型、原生 ARM64 OCR 和长期稳定性。
