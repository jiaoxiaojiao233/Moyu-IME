# 墨蛟输入法助手工程指引

接续工作依次阅读[当前状态与对应验收](00-project/CURRENT_STATUS.md)、[路线图](00-project/ROADMAP.md)。在仓库根目录运行 `python tools/handoff.py`，按[协作说明](00-project/COLLABORATION.md)核对任务和改动范围。

- [公开版重构范围](00-project/PRODUCT_REQUIREMENTS.md)、[架构决策](adr/README.md)、[历史版本](00-project/HISTORY.md)
- [溯源](01-research/UPSTREAM_LOCK.md) 和 [审计与复用](01-research/REUSE_MATRIX.md)
- [边界与数据流](02-architecture/OVERVIEW.md)、[输入](02-architecture/EDITOR_TARGET.md)、[模型](02-architecture/AI_PROTOCOL.md)、[平台能力](02-architecture/CAPTURE_BACKENDS.md)
- [构建](03-development/BUILD.md)、[JNI 重建](03-development/NATIVE_BUILD.md)、[测试](04-testing/TEST_PLAN.md)、[设备](04-testing/DEVICE_MATRIX.md)
- [签名](05-delivery/SIGNING.md)、[交付限制](05-delivery/KNOWN_ISSUES.md)、[任务记录](progress/)

状态页只保留当前结论和证据链接，历史写入独立记录。出现影响用户、权限、协议或 ABI 的修改时新增 ADR，注明触发条件和可回退路径。
