> beta08 恢复原本已构建的 ARM64 原生库及词库。以下说明用于核对来源及重建；普通 APK 构建使用锁定的本地二进制。

---

以下为旧版输入法历史记录，仅用于追溯。

# ARM64 输入引擎重建

1. SDK 安装 ndk;28.2.13676358 和 cmake;3.22.1。Python 安装 requests。工作目录选英文短路径，工程外 MOYU_NATIVE 可指定全新目录，默认在用户目录下 moyu-native-83fa8845。
2. 从工程根启动 python tools/upstream.py --native。仅解压锁定 zip，补齐上游缺少的 librime 头文件、glog、yaml-cpp、leveldb、marisa-trie、googletest。--import 用于维护者重新导入，会覆盖定制文件，普通构建不要传。
3. 从同一根目录运行 .\tools\native.ps1。检查 Boost 1.89.0 归档 SHA256 与 third_party/locks.json 相符。CMake 操作的是外部源码副本。去除三种插件的模块引用，只构建 rime-static 与 JNI，编译使用 Android 35 的 ARM64 目标。剥离后的库位于 MOYU_NATIVE/out/librime_jni.so。
4. 与 keyboard/src/main/jniLibs/arm64-v8a/librime_jni.so 比对。换库时同步更新锁、验证 com.osfans.trime.core 的类名及构造器，运行候选测试、检查设备日志与 ELF。当前 4,619,440 字节库为本机重建，未以原项目二进制作为正式包。
5. 配套 Vertick 源码归档 .work/v.zip 中的 app/src/main/assets/rime 含原始词典和方案。当前分发沿用上游预构建表。运行时 schema 已禁用 user_dict。更新词库时还要提升 PinyinEngine 的资源目录版本，以免沿用旧部署结果。

源码交付包附 .work 内七个固定归档及 Boost。其他依赖清单见 SBOM 和第三方声明。未证明跨机器字节级重现。
