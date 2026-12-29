> 以下保留旧版资料。助手 beta06 起提供可选回填，beta08 恢复离线拼音。现行范围见[当前状态](../00-project/CURRENT_STATUS.md)。

---

以下为旧版输入法历史记录，仅用于追溯。

# 固定版本与复用

- Vertick 的 WeikeInputMethodService 同时包含输入、语音、剪贴和历史。新服务仅实现编辑生命周期与按键协调。保留 RimeNative ABI、预编译表与英文基础表，改编 RimePinyinDecoder 和 QWERTY 几何。SecureSecretStore 改用独立命名空间，加入配置 ID 的 GCM 附加认证。删除原有语音、在线字典、统计、剪贴历史和更新逻辑。
- 上游的 SOURCE_LOCK 和 THIRD_PARTY_NOTICES 为历史材料。归档未含可独立构建的全部 librime 依赖。第三方实际版本看项目根的 third_party/locks.json、tools/upstream.py 和 tools/native.ps1。未编入 octagram、预测、Lua。
- HanakoAI 审计关注 ScreenCaptureBackends、ShizukuShellService、ProjectionPermissionActivity、BubbleStateMachine、AutomationParsing 和 AutomationAgentNode。采用双后端与状态分离思路。独立实现固定操作、描述符管道、一次结构化请求、本地规则。不复用 AGPL 业务代码、提示词、图标、AIDL 或测试。
- 基础工程采用模块化 Vertick 派生，可保留成熟输入链路并缩小权限面。以 Hanako 为底座缺少系统 IME，直接合并会引入重复会话、存储与网络依赖，完全自建增加中文输入和手势维护成本。

上游提交链接见 [Vertick](https://github.com/BurgerK1ng16/Vertick-IME/tree/83fa884584e207f734a781209932c73da0206914)、[HanakoAI](https://github.com/zyf2007/HanakoAI/tree/a9144287364606b8a88aa19b0f4d99bb26f70a86)。许可文本见根目录及 third_party/licenses。
