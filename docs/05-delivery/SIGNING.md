# 本地签名与归档

本机密钥为独立 RSA 3072，用户目录 .android/moyu/moyu.p12。口令由同目录 signing.properties 提供，Windows ACL 限当前用户。两个文件均在 Git 与交付物以外。请将二者作为敏感凭据分开加密备份。丢失会影响同包名升级。没有向外部上传密钥或 APK。

在新签名环境中需要创建全新身份时，可运行 tools/signing.ps1。脚本拒绝覆盖原密钥。不要为同包名升级重新生成身份。

发布检查包括干净 Git、授权和隐私、原生锁、单测、Lint、R8、apksigner、zipalign -c -P 16 4、五个 ELF、安装与回归、源码归档校验、NOTICE 复核、SBOM 和校验和。打包输入仅 Git HEAD 以及 third_party/locks.json 所列本地依赖。版本发布前在 app/build.gradle 同步调整 versionCode 与 versionName。
