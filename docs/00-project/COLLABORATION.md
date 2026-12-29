# 跨对话与并行开发

## 接手一个工作区

1. 读[当前状态](CURRENT_STATUS.md)和[路线图](ROADMAP.md)。在根目录执行下面三条命令。以用户本次目标为准，之前的待办仅供参考。

~~~powershell
python tools/handoff.py
git status --short --branch
git diff HEAD --stat
~~~

2. 对照工作区与 HEAD 的版本、已有修改、未跟踪文件及活动卡。查看涉及的具体差异，未跟踪文件须另读。记录起点。已有改动不代表可代为提交或撤销。没有 Git 的源码包只能检查目录内容，不能据此判定发布来源。
3. 本地多个对话只有指向**同一工作目录**才能直接共享未提交的代码和卡片。另开 worktree、克隆或换机前，先核对目标提交是否含所需源码、资源与交接记录。基线未同步时继续使用原目录分工，或在获准后移交明确范围的变更。禁止用全量暂存、重置、清理或覆盖用户文件来拉齐状态。

## 谁改哪些文件

|任务|主要落点|复查接口或证据|
|---|---|---|
|问答、设置、选文|app 下 MainActivity、AssistantActivity、AssistantPanel|MoyuApp.kt 的 Coordinator、core、[选文回归](../04-testing/ASSISTANT_BETA06.md)|
|回填、键位、拼音|app 下 ime/、keyboard/|[输入边界](../02-architecture/EDITOR_TARGET.md)、JNI、SmokeRunner 的 insert 和 keyboardLayout|
|模型、凭据、策略|ai/、core/|[协议](../02-architecture/AI_PROTOCOL.md)、模块 JVM 测试|
|截图、OCR、投影|capture/|[资源生命周期](../02-architecture/CAPTURE_BACKENDS.md)、MoyuApp、[整页直提](../04-testing/ASSISTANT_BETA05.md)|
|悬浮球与只读回答|overlay/|core 契约、[只读回归](../04-testing/ASSISTANT_BETA04.md)|
|独立工具|probe/ 或 exam/|各自的 README、构建和验证，分开交付|

并行时先指定一位集成人。由其统一处理跨模块接口、Manifest、Gradle、SmokeRunner、当前状态和已知问题等共享文件，或明确把某个文件交给一人。其他人只改分配的路径，接口变动先写清调用方、参数和兼容要求。同一工作区的最终构建由集成人串行执行，避免互相清理输出、改默认输入法或抢占设备。

## 一项未完工作一张卡

单次完成的串行任务直接记录结果即可。并行写入前或中途交接时，将[模板](../progress/TEMPLATE.md)复制到 `docs/progress/active/YYYY-MM-DD-简短任务名.md`，目录不存在时创建。填写所有字段，保留全角冒号。写入范围为仓库相对路径，多个用 `|` 分隔，目录涵盖子项。无需登记卡片自身。无验证时填“未运行”和原因。

- 登记后及实际写入前再次执行 `python tools/handoff.py`。若范围重叠，先协调或缩小范围，继续独立部分。检查只比较本目录中已登记的路径，忽略大小写，不提供文件锁或跨机器同步。
- 离开时写明已做、未做、失败点和下一条可执行操作。待接手或阻塞仍保留范围。接手人核实原任务已移交、检查实际差异后更新同一张卡，不凭时间推断无人使用。
- 完成后将自己的卡移到 `docs/progress/`，写明完成结果和证据。集成人复核最终差异、运行[构建和测试](../03-development/BUILD.md)，同步[已知问题](../05-delivery/KNOWN_ISSUES.md)和当前状态。日期记录可引用专项报告，无需粘贴日志。仅用合成数据，禁止写入凭据、题目、截图和对话原文。

## 检查范围

脚本使用 Python 3.9+ 标准库，只读运行。版本或模块缺失、入口链接失效、任务卡字段不全或路径重叠返回非零。未提交内容及 Git 不可用会提示，需人工核对。无卡片只表示无人登记。脚本不判断修改归属或设备测试结果。

版本变更时同步当前状态首行的版本名和 versionCode，保留“验证记录”链接，指向标题含对应版本名的独立报告。未验收时在报告明确写“待验证”。旧状态归入[历史](HISTORY.md)。只修文档或工具时保留应用版本，另记工程验证。
