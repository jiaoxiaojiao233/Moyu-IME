# 构建

Windows 使用 JDK 17，JAVA_HOME 指向 JDK，ANDROID_HOME 指向 Android SDK。安装 platforms;android-37.0、build-tools;36.0.0、platform-tools。首次 Gradle 构建需要能访问 Google Maven、Maven Central 和 Gradle 分发站。已自带 JNI、词表、OCR AAR 与模型。日常构建无需 NDK 或网络下载模型。

```powershell
.\gradlew.bat clean testDebugUnitTest lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
.\gradlew.bat :app:assembleRelease :app:inventory
```

AGP 9.2.0 内置 Kotlin，Wrapper 9.4.1。模块产物通常在 app/build/outputs/apk。Windows 非 ASCII 工作目录会重定向到用户 Gradle 缓存中的 moyu-build/<路径哈希>。inventory 输出 release/artifacts.txt 标识 app 构建目录，打包后移除该绝对路径。Debug 包名 dev.moyu.ime.debug，正式构建 dev.moyu.ime。未配置密钥时只能得到未签名 Release。

发布使用 tools/release.ps1。需要干净的本地 Git 提交、Python 3、签名文件和原生源码归档缓存。普通 Git 克隆先运行 python tools/upstream.py --native 与 tools/native.ps1 补齐缓存。源码 ZIP 解压即可运行 Gradle，重新制作源码 ZIP 需要先将工程初始化到 Git。CI 定义在 .github/workflows/build.yml，尚未推送或执行远程任务。
