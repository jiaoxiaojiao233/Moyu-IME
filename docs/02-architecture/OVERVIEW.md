# 依赖和数据流

```mermaid
flowchart TB
    app --> keyboard & ai & overlay & capture & core
    keyboard & ai & overlay & capture --> core
```

app 的 MoyuApp 按需组装 Coordinator。core 定义 Assistant、QuestionInput、AnswerState、Profile、Settings 与密钥存储。keyboard 只通过 core 发出操作。ai 不接触 InputConnection。overlay 负责窗口、手势和状态显示。capture 不接触模型密钥。单 UID 下的进程隔离旨在限制内存与故障传播。

```mermaid
flowchart LR
    V[按键] --> S[EditorSession]
    S --> H[宿主连接]
    S --> L[AI 内存输入]
    L -->|提问或追问| Q[Coordinator]
    B[悬浮球] --> A[独立问答]
    A --> Q
    B -->|明确操作| C[剪贴板检查]
    C --> Q
    B --> T[独立截图进程]
    T -->|仅一次取帧| P[裁剪与多图]
    P --> O[本地 OCR]
    O -->|文字管道| Q
    P -->|图片管道| Q
    Q --> N[ChatClient]
    N --> D[Answers 本地校验]
    D --> U[回答面板与球]
    D -->|按策略和冲突检查| X[剪贴板]
    U -->|手动插入和宿主校验| H
```

主进程管理活动请求及 UI，输入事件和异步回调都有代次。截图进程内放置授权、投影服务、Shizuku Provider、图像处理和 OCR。第三个服务由 Shizuku 按需管理。状态路径为就绪 → 获取内容 → 连接与流式更新 → 校验 → 展示、失败或取消。截图期间自己的球暂时不可见，可通过系统返回取消。
