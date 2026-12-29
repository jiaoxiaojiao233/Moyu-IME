# 墨蛟输入法助手 0.2.0-beta03 · 2026-12-28

本地真机测试版 dev.moyu.ime / versionCode 7 / arm64-v8a。

## 改动

常态悬浮球无文字，保留原圆球、触控区域和手势。通过无障碍描述「墨蛟悬浮球」保持可识别。忙碌状态和答案显示照常。悬浮球参数从初始化起固定 FLAG_SECURE，状态更新不清除。截图阶段移除窗口的逻辑沿用 beta02。问答面板与截图预览已有的保护保持；普通设置页策略沿用 beta02，未扩展到全部 App 页面。监考自测未改。

FLAG_SECURE 是 Android 自有窗口保护，不能保证屏幕监控完全看不到应用，也不能保证投影不被终止、系统截图仍可用或无切屏事件。ColorOS 之前因悬浮球保护拒绝系统截图的现象可能恢复。参见 https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_SECURE 。

## 验证

JDK 17、Gradle Wrapper 离线执行五业务模块 testDebugUnitTest 和 lintDebug，app assembleDebug、assembleDebugAndroidTest、assembleRelease，全部构建成功。22 项单测通过，Lint 0 错误 / 34 警告。v2 验签、zipalign -c -P 16 4 检查通过，签名证书与 beta02 一致。

API 37 专用只读模拟器，合成内容及模型拦截。第一次 chain 等待 Shizuku 授权未及时完成，未进入预览。授权后重跑通过，5 次模拟调用被拦截，没有外部模型请求。检查常态无字且带 SECURE、答案球带 SECURE、9.5 秒后回到无字安全球、清空后仍无字安全球，截图预览时球已从 WindowManager 移除。Release beta02 到 beta03 覆盖安装成功。

未验证 ColorOS 真机、Android 15/16、真实模型和厂商监控。该证据是窗口标志及业务链路检查，未将标志断言等同为所有监控环境不可见。

## 真机复测

覆盖安装，不需要卸载。常态应显示原有圆球背景且无 AI 字样，单击、双击和长按动作保持。普通测试内容下检查状态与答案，等待回到无文字球。若系统截图拒绝或投影停止，记录停止提示及机型系统，避免将其理解为已实现所有监控隐藏。
