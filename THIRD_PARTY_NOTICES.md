# 墨语输入法 · 0.1.0-alpha03

本工程按 GPL-3.0-or-later 提供。保留 Vertick contributors 2026 的著作权及 NOTICE。2026-12-16 修改包名与配置、精简全拼、重写编辑会话、独立问答和截图。
上游 https://github.com/BurgerK1ng16/Vertick-IME/tree/83fa884584e207f734a781209932c73da0206914 。保留 RimeNative ABI、词表与预构建数据，改编解码器、键盘布局和加密存储。原上游的组件清单仅作溯源。

* Trime JNI (Rime community, GPL-3.0-or-later) 及 librime (BSD-3-Clause) 由本工程重建。未启用 Lua、predict 或 octagram 插件。依赖 Boost、OpenCC、snappy、glog、leveldb、marisa-trie、yaml-cpp 和 NDK 运行库。详见 third_party/vertick/third_party/librime/SOURCE_LOCK.md 及 tools/native.ps1。
* iDvel/Rime-Ice 中文基础词表及 en.dict.yaml 来自上述 Vertick 版本。详见 third_party/dictionaries、third_party/vertick/dictionaries 及词表文件头。未启用用户学习。
* Shizuku-API 13.1.5 (MIT)，管理器需另装。HanakoAI 只参考设计。
* OkHttp、Okio、AndroidX、Material Components、Kotlin、协程及序列化库等，版本见随包 SBOM，主要许可 Apache-2.0。
* adaptech-cz/Tesseract4Android 4.9.0、Tesseract、tesseract-ocr/tessdata_fast 4.1.0（chi_sim、eng）使用 Apache-2.0。另附 Leptonica、图像编解码库许可备查。

本地试验版附源码、许可文本及构建脚本。发布前仍需逐项复核 OCR AAR 内静态链接组件、模型与词表来源以及传递依赖的 NOTICE。
