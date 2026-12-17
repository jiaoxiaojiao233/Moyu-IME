# 墨蛟输入法助手
先读 docs/00-project/CURRENT_STATUS.md 和 ROADMAP.md，再按需读架构与测试记录。
Android 15–17，优先 ColorOS 17。GPL-3.0-or-later，Vertick 来源见 third_party。HanakoAI 只参考设计，不导入其代码、资源或测试。
普通输入由用户当前键盘负责，助手不得接管或联网处理普通输入。禁止监听日常输入、剪贴板或屏幕，禁止在主线程做网络或重型任务。仅处理用户主动提交的内容。
不要写入真实凭据、题目、截图或聊天记录。保留 JNI 类 ABI，禁止隐藏 API 和绕过系统保护。
使用 JDK 17 与 Gradle Wrapper。每次改动后运行对应测试及 assembleDebug，维护状态、已知问题和验证证据。设备未连接或缺少授权时不得标通过。
