> 以下保留旧版资料。助手 beta06 起提供可选回填，beta08 恢复离线拼音。现行范围见[当前状态](../00-project/CURRENT_STATUS.md)。

---

以下为旧版输入法历史记录，仅用于追溯。

# 依赖变更准则

固定版本来源为各模块 build.gradle 与第三方哈希锁。禁止把外部整仓、私有配置或未获许可的素材引入工程。引擎更新先核对上游提交、许可证和 ABI，在干净外部目录重建再替换二进制。升级本地 AAR 需重新检查 transitive metadata、JNI 入口、arm64 和 16 KB 对齐。

Tesseract4Android 4.9.0 来自 JitPack，对应 https://github.com/adaptech-cz/Tesseract4Android/tree/4.9.0 。tessdata_fast 对应 https://github.com/tesseract-ocr/tessdata_fast/tree/4.1.0 。选用本地 AAR 和模型避免构建时依赖动态仓库。release/SBOM.json 包含 Gradle Release 运行时选择的组件和本地文件散列，未展开每个静态库内部传递依赖。

保持 Kotlin 代码模块单向依赖，生产环境禁止明文、关闭 TLS 校验和正文日志。测试拦截器只在 androidTest 创建。修改后至少执行对应单测与 assembleDebug，涉及资源、组件、AIDL 或 JNI 时加跑 R8 Release 和签名安装测试。
