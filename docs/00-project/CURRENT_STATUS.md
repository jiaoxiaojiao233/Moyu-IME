# 墨蛟输入法助手 · 0.2.0-beta12（versionCode 16）

[路线图](ROADMAP.md) · [协作与交接](COLLABORATION.md) · [验证记录](../04-testing/ASSISTANT_BETA12.md) · [已知问题](../05-delivery/KNOWN_ISSUES.md) · [版本历史](HISTORY.md)

## 接手先核对版本

- 开发基线以本目录所在工作区的 `app/build.gradle` 和实际源码为准。运行 `python tools/handoff.py` 查看 HEAD、未提交范围、模块与进行中的任务。历史上曾出现 HEAD 为 beta01、工作区已到 beta09 的情况。新克隆或 worktree 只带已提交文件。
- [公测版 0.2.0-beta12](../05-delivery/GITHUB_RELEASE.md) 提供签名 APK 和完整源码包。原本地测试包保留在 `release/assistant-beta12/`，发布构建另存于 `release/github-beta12/`。
- 助手由 app、core、ai、capture、overlay、keyboard 组成。独立工具不纳入本版源码与验收范围。

## 当前行为与边界

- 常规问答用用户当前键盘。beta06 起可手动启用「墨蛟文字回填」，beta08 恢复紧凑离线拼音。禁止自动切换、监听或联网处理普通输入。详见[输入边界](../02-architecture/EDITOR_TARGET.md)。
- 普通选字不触发回填提示。主动预览才区分非空选区与未知光标，只有有效单光标可确认插入。选文替换走独立的 PROCESS_TEXT 入口。
- 长按退格连续删除。中文模式空组合回车只交给编辑器一次，有组合时提交原始拼音。长回答可翻段预览，默认确认后依次回填全文，也可勾选「仅插本段」。
- 在「管理悬浮球」或「外观设置」选择六种预设或自定义悬浮窗颜色。通过 RGB 滑块或六位色值调整，应用后保留最近一款自定义色。「管理悬浮球」还可添加「墨蛟」快捷设置磁贴。
- beta09 调整键位避让，允许系统截取输入法窗口。其他窗口按各自设置处理。截图仍须主动触发。

## 验证与后续

[beta12 记录](../04-testing/ASSISTANT_BETA12.md)覆盖 JVM、构建、API 35/37 模拟器自定义配色与签名升级。下一步在 ColorOS 17 真机复测不透明度、配色和原反馈输入框。原生 ARM64 与长时稳定性仍待验。

最近一次工程交接见[协作检查与验证](../progress/2026-12-29-handoff.md)。待接续任务由 `docs/progress/active/*.md` 登记，空目录仅表示没有登记。
