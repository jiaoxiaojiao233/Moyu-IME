# 构建墨蛟输入法助手

配置 JAVA_HOME 为 JDK 17、ANDROID_HOME 为 Android SDK，安装 platforms;android-37.0、build-tools;36.0.0 和 platform-tools。OCR AAR 与识别数据在仓库内。首次构建需下载 Gradle 及 Maven 依赖。

~~~powershell
.\gradlew.bat testDebugUnitTest lintDebug :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:inventory
.\tools\emulator.ps1 -Serial emulator-5560 -Check qa
~~~

仅使用空白专用 Moyu_API 系列模拟器和系统键盘。检查脚本不切换输入法。中文路径的实际输出目录见 release/artifacts.txt。正式包 dev.moyu.ime，调试包增加 .debug。未配置签名时 Release 未签名。

在不含探针的干净源码提交上执行 tools/release.ps1。要求原本机签名和 Python 3。输出 release/assistant-beta01，含 APK、源码、SBOM、签名和校验记录。保留旧目录。打包脚本只归档 Git 提交，源码 ZIP 可直接构建，重新归档需 Git。无需旧词库、Boost 或 Rime 构建缓存。
