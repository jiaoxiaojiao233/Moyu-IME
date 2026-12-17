# 墨蛟输入法助手工程指引

接续工作依次阅读 [当前状态](00-project/CURRENT_STATUS.md)、[里程碑](00-project/ROADMAP.md)、[验收记录](04-testing/ASSISTANT_BETA01.md)。变更前按任务查阅以下材料。

- [范围](00-project/PRODUCT_REQUIREMENTS.md) 和 [决策](adr/README.md)
- [溯源](01-research/UPSTREAM_LOCK.md) 和 [审计与复用](01-research/REUSE_MATRIX.md)
- [边界与数据流](02-architecture/OVERVIEW.md)、[输入](02-architecture/EDITOR_TARGET.md)、[模型](02-architecture/AI_PROTOCOL.md)、[平台能力](02-architecture/CAPTURE_BACKENDS.md)
- [构建](03-development/BUILD.md)、[历史 JNI](03-development/NATIVE_BUILD.md)、[测试](04-testing/TEST_PLAN.md)、[设备](04-testing/DEVICE_MATRIX.md)
- [签名](05-delivery/SIGNING.md)、[交付限制](05-delivery/KNOWN_ISSUES.md)、[变更证据](progress/2026-12-16.md)

每轮保留紧凑状态，避免复制问答和日志。把新证据写进日期记录。出现影响用户、权限、协议或 ABI 的修改时新增 ADR，注明触发条件和可回退路径。
