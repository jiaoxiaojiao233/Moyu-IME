# 墨蛟输入法助手架构

app 组装 core、ai、overlay 和 capture，后三者依赖 core。MoyuApp 的进程内面板计数通知悬浮球显隐。原生 EditText 交由当前 IME，透明 Activity 使用系统边界和动画，过窄时可滚动。球不可聚焦，按系统边界和用户预留调整停靠位置。

首页、悬浮球和主动截图共用 Coordinator。Assistant.copy 返回写入结果。主动剪贴板入口先打开前台窗口，只在双击且显式开启时允许安全预填内容直接提交。选文 Activity 接收 text/plain 的 PROCESS_TEXT，使用独立 Coordinator，不自动复制，关闭即取消。只读或无调用方时不返回替换。图片管道和模型协议不变。

应用 ID、签名、DataStore moyu、密钥别名与加密格式不变。仅淘汰旧键盘键和 rime-v2，保留 theme。Rime JNI 历史见 v0.1.0-beta01，当前只分发 OCR 等运行库。
