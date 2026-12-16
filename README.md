# 墨语输入法

面向 Android 15–17、ARM64 的中文全拼与主动 AI 问答输入法。当前版本 0.1.0-beta01，优先保留备用输入法。

[下载公测 APK](https://github.com/jiaoxiaojiao233/Moyu-IME/releases/download/v0.1.0-beta01/Moyu-v0.1.0-beta01-arm64-release.apk) · [Release、完整源码与校验文件](https://github.com/jiaoxiaojiao233/Moyu-IME/releases/tag/v0.1.0-beta01)

可以同签名覆盖安装 alpha03，无需卸载。需要离线原生依赖源码时，请下载 Release 附带的 `Moyu-v0.1.0-beta01-source.zip`；GitHub 自动生成的源码 ZIP 不含被 Git 忽略的原生归档缓存。克隆仓库后构建请按[构建说明](docs/03-development/BUILD.md)准备缓存。

beta01 修复 AI 窗口焦点与粘贴，新增真实可编辑输入框和系统选区操作。可同签名覆盖 alpha03，适用于公测和长期实际使用测试；操作与反馈见[公测说明](docs/05-delivery/公测与长期测试说明.md)，本版证据见[测试报告](docs/04-testing/BETA01_TEST_REPORT.md)。

## 开始使用

1. 安装签名 APK，打开墨语，在系统中启用并选择输入法。保留原输入法作为回退。
2. 首页「试用键盘」输入 nihao，点候选「你好」。普通输入无需配置网络、Shizuku 或悬浮权限。
3. 「管理模型」中填写 HTTPS 地址、模型 ID、API Key，按需测试和保存。首页阅读并开启发送说明。
4. 工具栏 AI 和悬浮球使用同一紧凑问答面板。长回答可滚动阅读，竖屏可手动展开。开启悬浮球后，单击问答、双击剪贴提问、长按截图。可在偏好设置里重新分配。
5. 首次截图可先用「截图识别」里的本地测试页。请先阅读[隐私与模型设置](docs/05-delivery/API配置与隐私说明.md)。

键盘长按、候选展开、滑动光标及偏好默认值见[键盘操作说明](docs/05-delivery/键盘操作说明.md)。[ColorOS 17 复测清单](docs/05-delivery/ColorOS17真机复测清单.md)全部等待真机执行，不代表已经通过。

## 工程入口

[构建](docs/03-development/BUILD.md) · [原生依赖](docs/03-development/NATIVE_BUILD.md) · [版本状态](docs/00-project/CURRENT_STATUS.md) · [验收证据](docs/04-testing/TEST_RESULTS.md) · [已知问题](docs/05-delivery/KNOWN_ISSUES.md) · [文档索引](docs/README.md)

本项目继承 Vertick-IME 部分实现，使用 GPL-3.0-or-later。详见 LICENSE、NOTICE 和 THIRD_PARTY_NOTICES.md。HanakoAI 仅作交互参考。
