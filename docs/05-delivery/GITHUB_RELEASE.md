# 墨蛟输入法助手 v0.2.0-beta12

[GitHub 预发布及 SHA-256](https://github.com/jiaoxiaojiao233/Moyu-IME/releases/tag/v0.2.0-beta12) · [配置与功能指南](../../README.md) · [验证范围](../04-testing/ASSISTANT_BETA12.md)

- `MojiaoAssistant-v0.2.0-beta12-arm64-release.apk` 适用于 Android 15–17 ARM64，包名 `dev.moyu.ime`，versionCode 16。
- `MojiaoAssistant-v0.2.0-beta12-source.zip` 附标签源码、七份原生依赖 ZIP、Boost 源码、许可证与 SBOM.json。GitHub 自动生成的源码快照不含额外依赖归档。独立应用和本机签名文件均不随包提供。
- 在 PowerShell 里运行 `Get-FileHash -Algorithm SHA256 .\文件名`，将文件名替换为下载的实际名称，比对本版发布页的校验值。

---

# 墨蛟输入法助手 v0.2.0-beta01

[预发布页面](https://github.com/jiaoxiaojiao233/Moyu-IME/releases/tag/v0.2.0-beta01) · [APK](https://github.com/jiaoxiaojiao233/Moyu-IME/releases/download/v0.2.0-beta01/MojiaoAssistant-v0.2.0-beta01-arm64-release.apk)

升级前先选择其他键盘。同包名同签名，版本代码 5。已在 ColorOS 17 真机上完成测试（用户反馈）。

APK SHA-256 为 `ac31ba84a5d236c88d4586fb55bfea07875b0c3d76269296e7795cbae65bcb2d`。源码包与其他附件见 SHA256SUMS.txt。

---

以下为旧版输入法历史记录，仅用于追溯。

# GitHub 仓库与公测发布

仓库：https://github.com/jiaoxiaojiao233/Moyu-IME

公测版本：https://github.com/jiaoxiaojiao233/Moyu-IME/releases/tag/v0.1.0-beta01

beta01 为预发布版本。沿用原包名和签名，APK versionCode=4。Release 标签对应原完整源码归档提交 `592fe1e3c5f5a6ef2e6c1e55aa72b34bb8e03c8a`；APK 记录的业务源码提交为 `24dddabffa79b41cfcd8f0f7ce369e1c875ce7f3`。两者仅差文档和验证证据；后续仓库首页链接更新不会改变已签名 APK。

- APK SHA256：`7d133ae3ba035ad5d5263ff0aef65c72f88bd6cb9e1d31926fbc8379167bdf41`
- 完整源码 ZIP SHA256：`d6a06292f298cf15eabbdb7f13fab573cf896efe6804d2ba758163359c2175c4`

GitHub 附件中的 SHA256SUMS.txt 仅列该次上传的附件，便于下载后核验；原本地 release/beta01/SHA256SUMS.txt 保留完整交付目录校验。源码 ZIP 附带原生源码归档缓存、测试记录及构建说明；GitHub 自动生成的 Source code 不包含忽略的缓存。

签名文件、真实凭据、未提交的独立录屏探针及其本地 settings.gradle 修改不随仓库上传。发布记录保留测试边界，未将模拟器结果表述为 ColorOS17 真机或多天稳定性通过。公测问题请使用合成文字和[反馈模板](公测与长期测试说明.md)，不要提交真实密钥、聊天或输入历史。
