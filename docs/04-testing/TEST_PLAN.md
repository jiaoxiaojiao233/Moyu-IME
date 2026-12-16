# 可重复测试

只使用专用、无个人资料的 Moyu_API35、Moyu_API36.1、Moyu_API37 AVD。启用硬件键盘时显示软件键盘。tools/emulator.ps1 会重新安装 Debug 并选择为默认输入法，勿在日常设备运行。

```powershell
.\tools\emulator.ps1 -Serial emulator-5582 -Check ime
.\tools\emulator.ps1 -Serial emulator-5582 -Check ocr
```

|Check|前置及范围|
|---|---|
|ime|ARM64 或支持转译的 Google APIs 镜像，空桌面启动。验证 50 次 AI 隔离与 30 次独立输入。|
|ocr|带 -PocrEmulator 的 x86_64 调试包，用合成图，不能用此版本验收 Rime。|
|projection|屏幕仅保留合成测试页。手动阅读提示并完成系统授权。|
|shizuku|先在同一 Debug 包本地测试页主动授权并成功取帧，再做 30 次测试。|
|chain|官方 Shizuku 授权、空模型库和悬浮权限。会覆盖该模拟器的剪贴板，只走测试 APK 的响应拦截器。|
|scan|与 chain 同样的空库及截图授权，采用 x86_64 测试包，仅校验 OCR 请求。|

测试执行器不打包至 Release。切换 ABI 前关闭旧应用进程。API 35 同进程测试如遇系统等待绑定，请先安装并启用签名版，运行 ime 检查时脚本会切换独立输入法并在宿主就绪后切回 Debug。设备验证另见 DEVICE_MATRIX。下一轮补足快速删除和选区、SSE 长响应与取消 100 次、悬浮开关 200 次、截图 200 次、多图 50 组、旋转 100 次、锁屏 30 次、异常退出 20 次和长期运行。
