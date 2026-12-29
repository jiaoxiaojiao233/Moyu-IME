# 墨蛟输入法助手 · 0.2.0-beta12

GPL-3.0-or-later。保留 Vertick contributors 2026 的著作权及 NOTICE。
凭据存储改编自 https://github.com/BurgerK1ng16/Vertick-IME/tree/83fa884584e207f734a781209932c73da0206914 ，修改命名空间并绑定档案 ID。
0.2.0-beta08 的离线拼音复用旧版 Vertick 派生输入适配层、Trime JNI 与 librime，及基于 Rime-Ice 的维刻拼音词库。保留原 JNI 类名。当前随包二进制和词库散列见 third_party/locks.json；构建说明见 docs/03-development/NATIVE_BUILD.md，依赖来源见 third_party/vertick，输入适配版本来源见本项目 24dddab。Trime 与 Rime-Ice 为 GPL-3.0-or-later，librime 为 BSD-3-Clause。

* Shizuku-API 13.1.5 (MIT)，管理器需另装。HanakoAI 只参考设计。
* OkHttp、Okio、AndroidX、Material Components、Kotlin、协程及序列化库等，版本见完整源码包中的 SBOM.json，主要许可 Apache-2.0。
* adaptech-cz/Tesseract4Android 4.9.0、Tesseract、tesseract-ocr/tessdata_fast 4.1.0（chi_sim、eng）使用 Apache-2.0。另附 Leptonica、图像编解码库许可备查。

公测版完整源码包附许可文本及构建脚本。仍需逐项复核 OCR AAR 内静态链接组件、模型来源以及传递依赖的 NOTICE。
