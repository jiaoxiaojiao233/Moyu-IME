# 墨蛟输入法助手架构

app 组装 core、ai、overlay、capture 和 keyboard，后四者依赖 core。probe 与 exam 独立构建。MoyuApp 的进程内面板计数通知悬浮球显隐。原生 EditText 交由当前 IME，透明 Activity 使用系统边界和动画，过窄时可滚动。球不可聚焦，按系统边界和用户预留调整停靠位置。

首页、悬浮球和主动截图共用 Coordinator。Assistant.copy 返回写入结果。主动剪贴板入口先打开前台窗口，只在双击且显式开启时允许安全预填内容直接提交。选文 Activity 接收 text/plain 的 PROCESS_TEXT，使用独立 Coordinator，不自动复制，关闭即取消。只读或无调用方时不返回替换。图片管道和模型协议不变。

应用 ID、签名身份、DataStore moyu、密钥别名和加密格式沿用。beta06 增加手动启用的 AnswerInsertService，beta08 恢复 keyboard 模块的离线拼音、ARM64 Rime JNI 与词库。普通输入只走本地链路。见[输入边界](EDITOR_TARGET.md)和[依赖锁](../../third_party/locks.json)。
