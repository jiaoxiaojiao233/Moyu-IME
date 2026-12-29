# 构建墨蛟输入法助手

配置 JAVA_HOME 为 JDK 17、ANDROID_HOME 为 Android SDK，安装 platforms;android-37.0、build-tools;36.0.0 和 platform-tools。OCR AAR、识别数据、Rime 库和词库应随完整源码提供。首次构建需下载 Gradle 及 Maven 依赖。用 `.\gradlew.bat --version` 核实启动 JVM，避免沿用系统默认 JDK 21。

## 接手与日常验证

~~~powershell
python tools/handoff.py
python -m unittest discover -s tools -p test_handoff.py
.\gradlew.bat testDebugUnitTest assembleDebug
~~~

公开源码包含助手六模块。本地另有独立应用时，根任务也会构建这些应用。按模块区分结果，仅测助手时可用 `:app:assembleDebug` 和相关模块的 `:模块名:testDebugUnitTest`。缓存齐备后可加 `--offline`。交接时标明哪些任务复用缓存。

## 扩展验证

~~~powershell
.\gradlew.bat testDebugUnitTest lintDebug :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:inventory
.\tools\emulator.ps1 -Serial emulator-5560 -Check qa
~~~

仅使用空白专用 Moyu_API 系列模拟器和系统键盘。检查脚本不切换输入法。中文路径的实际输出目录见 release/artifacts.txt。正式包 dev.moyu.ime，调试包增加 .debug。未配置签名时 Release 未签名。

当前 APK 静态校验使用 `python tools/verify.py --with-rime <APK路径>`。这一步不验证签名或设备行为。重编原生库见 [ARM64 输入引擎重建](NATIVE_BUILD.md)。

**历史打包限制**　`tools/release.ps1` 与 `tools/package_release.py` 使用 beta01 输出目录、模块列表或无键盘校验，且只归档 Git 提交。不要直接用于当前版本。后续交付须独立核对已提交源码、keyboard 资源、独立工具取舍、签名与 APK，并保留旧输出。
