# 截图资源所有权

CaptureActivity 非导出。ShizukuBackend 检查包、Binder、授权和 shell UID，最多两轮绑定。SnapshotService 校验调用 UID，只执行固定单次系统截图。PNG 通过可靠文件描述符管道返回，上限 32 MiB，限制解码像素数和时间。每次结束主动解绑。禁止增加任意 shell 参数。

系统投影先警告、系统授权，得到令牌后才启动 mediaProjection 前台服务。先注册回调，令牌创建一个 VirtualDisplay。每次用户操作才接入 ImageReader，处理行填充、回调和 resize。单图结束即释放，多图等待时移除 Surface 并设置 60 秒停止。异常不切换后端。

先获得有效单帧再裁剪。最多五张压缩图，单次最多 16 MiB。独立进程用管道传入应用，主进程验证来源、计数、长度、模式和配置一致性。ResultReceiver 使用系统基类句柄跨进程传递。预览启用 FLAG_SECURE，空白检测仅能拦截明显空帧。测试页只做本机预览。任何受保护内容泄露均视为发布阻断。
