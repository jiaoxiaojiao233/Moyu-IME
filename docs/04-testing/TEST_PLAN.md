# 可重复测试

只使用专用、无个人资料的 Moyu_API35、Moyu_API36.1、Moyu_API37 AVD。启用硬件键盘时显示软件键盘。tools/emulator.ps1 会重新安装 Debug 并选择为默认输入法，勿在日常设备运行。

```powershell
.\tools\emulator.ps1 -Serial emulator-5582 -Check ime
.\tools\emulator.ps1 -Serial emulator-5582 -Check ocr
```

|Check|前置及范围|
|---|---|
|focus|beta01：AI 编辑框/窗口真实焦点、宿主失焦与恢复、显式及系统粘贴、选区复制/剪切/替换、组合后粘贴、30 次焦点往返、返回键和目标切换清理。|
|ime|ARM64 或支持转译的 Google APIs 镜像，空桌面启动。验证 50 次 AI 隔离与 30 次独立输入。|
|engine|实际 Rime JNI：全拼/简拼、分段选择、连续删除、内部光标、过期候选、原文、1000 次所有权切换及 300 次热候选耗时。|
|keyboard|真实 IME 和合成 EditText：候选展开/原文、收起恢复组合、大小写、编辑、Emoji、字段类型、200 次语言切换及 200 次 AI 模式切换。|
|touch|附着 View 的程序化 MotionEvent，多指、计时器、取消、空格、长按、数值布局和尺寸。不是物理触摸/帧延迟测试。|
|settings|实际 DataStore 保存全部 16 项设置、恢复默认及验证不改变其他设置。|
|panel / qa|两入口紧凑面板尺寸/遮挡；一次拦截模型请求、中文提问和手动插入。|
|ocr|带 -PocrEmulator 的 x86_64 调试包，用合成图，不能用此版本验收 Rime。|
|projection|屏幕仅保留合成测试页。手动阅读提示并完成系统授权。|
|shizuku|先在同一 Debug 包本地测试页主动授权并成功取帧，再做 30 次测试。|
|chain|官方 Shizuku 授权、空模型库和悬浮权限。会覆盖该模拟器的剪贴板，只走测试 APK 的响应拦截器。|
|scan|与 chain 同样的空库及截图授权，采用 x86_64 测试包，仅校验 OCR 请求。|

测试执行器不打包至 Release。手动执行仪器测试可加 `-e opens 100`，将 ime 的独立问答输入次数提高到 100；不是物理点击计数。切换 ABI 前关闭旧应用进程。API 35 同进程测试如遇系统等待绑定，请先安装并启用签名版，运行 ime 检查时脚本会切换独立输入法并在宿主就绪后切回 Debug。设备验证另见 DEVICE_MATRIX。后续补足 SSE 长响应与取消、真实悬浮手势、截图/多图、旋转、锁屏、异常退出和长期运行。
