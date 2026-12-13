# 消息生成链路文档

本文档描述从用户发送消息到 AI 回复完成的完整数据流，涉及的核心类与处理阶段。

## 核心类概览

| 类                          | 职责                          |
|----------------------------|-----------------------------|
| `ChatService`              | 入口与编排层，管理所有会话，对外暴露操作接口      |
| `ConversationSession`      | 单个会话的状态容器（引用计数、生成 Job、处理状态） |
| `ConversationInbox`        | 进入会话历史之前的用户输入与运行时事件队列       |
| `GenerationLoop`           | 一轮生成的适配层：系统提示、上下文、工具守卫、重试   |
| `AgentLoop` / `runAgent`   | `:ai` 中的 Step 循环与工具调用（来自 upstream） |
| `InputMessageTransformer`  | 发送给 API 前对消息列表的变换管道         |
| `OutputMessageTransformer` | 接收到流式 chunk 后对消息列表的变换管道     |

> `GenerationHandler` 已经不存在：upstream 3.3.x 把 Step 循环收进 `:ai` 的 `AgentLoop`，
> 由 `runAgent` 驱动；fork 只保留 `GenerationLoop` 作为适配层（见 `docs/AGENT.md`）。

---

## 完整生成链路

```
用户发送消息
    │
    ▼
ChatService.sendMessage()
    ├── ConversationInbox.enqueue()      // 排队，等上一轮结束后再发
    └── dispatchInbox()
            │
            ▼
        ChatService.handleMessageComplete()
            ├── 解析 assistant / model / senderName（按会话自己的 assistantId）
            ├── 校验 provider 存在且已启用，否则报错而不发请求
            ├── ChatToolFactory.createTools()  // 本轮可用工具
            ├── prepareMessagesForGeneration() // 系统提示 + 上下文压缩视图
            └── GenerationLoop.generateText()  ← Flow<GenerationChunk>
                    │
                    ▼
                runAgent() / AgentLoop   (最多 maxSteps 轮；fork 默认 32，见 ToolRuntimeLimits)
                    │
                    ├─ prepareStep()  钩子：构建 internalMessages
                    │       ├── System message（系统提示 + 记忆 + tool.systemPrompt）
                    │       ├── 上下文预算裁剪 / 压缩视图
                    │       └── InputTransformers 管道
                    │
                    ├─ 调用 Provider
                    │       ├── stream=true → providerImpl.streamText() 逐 chunk emit
                    │       └── stream=false → providerImpl.generateText() 一次返回
                    │
                    ├─ 每次收到 chunk → OutputTransformers.transforms() (实时)
                    │                  → OutputTransformers.visualTransforms() → emit
                    │
                    ├─ 生成完毕 → onGenerationFinish() → 设置 message.finishedAt
                    │
                    ├─ 检查最新消息中是否有未执行 Tool
                    │       ├── 无 Tool → break（生成结束）
                    │       ├── 有 Tool 且需要审批 → ToolApprovalState.Pending → break
                    │       └── 有 Tool 且已审批 → 执行工具（见下）
                    │
                    ├─ 本轮运行时事件（后台命令结束）→ takePendingParts()
                    │       在下一步请求模型前写进助手消息
                    │
                    ├─ 工具执行（AgentToolGuards 包装）
                    │       ├── Denied  → 输出 {"error": "denied by user"}
                    │       ├── Answered → 直接使用用户提供的答案
                    │       └── Auto / Approved → prepareToolForExecution() → execute
                    │               ├── HARDLINE 检查（HardlineCommandGuard）
                    │               ├── loop-guard：同一工具同一参数超过阈值 → loop_detected
                    │               ├── wall-clock 上限 → 超时的工具返回错误
                    │               └── 输出超 32KB → 截断并写入文件
                    │
                    └─ 将执行结果写回 messages → emit → 继续下一 Step
                            (Tool 结果内联在 ASSISTANT 消息的 parts 中，不创建 TOOL 角色消息)

    ▼
onCompletion（Flow 结束或取消）
    ├── cancelLiveUpdateNotification()
    ├── 对所有消息 finishReasoning()（兜底）
    └── 若 App 不在前台 → sendGenerationDoneNotification()

    ▼
onSuccess
    ├── saveConversation()
    ├── generateTitle()    （异步，使用 titleModel）
    └── generateSuggestion()（异步，使用 suggestionModel）
```

---

## 阶段一：用户消息预处理

**入口**：`ChatService.preprocessUserInputParts()`

对用户输入的 `UIMessagePart.Text` 执行 `Assistant.replaceRegexes(scope=USER)`，即助手配置中 `AffectScope.USER`
的正则替换规则，用于规范化或脱敏输入文本。非文本 Part（图片、文档等）不参与处理。

排队期间消息留在 `ConversationInbox`：`QueuedMessage` 是用户输入，`QueuedNotice` 是运行时事件。
`inbox.pause()`（`/stop`）之后不会自动开始新一轮，但正在进行的一轮仍会在步骤之间取走通知。

---

## 阶段二：InputMessage 变换管道

**时机**：`prepareStep()` 构建 `internalMessages` 后，发送给 API 前调用。

变换器按顺序执行（`fold`），每个变换器接收上一个的输出：

| 顺序 | 变换器                            | 说明                                       |
|----|--------------------------------|------------------------------------------|
| 1  | `TimeReminderTransformer`      | 在系统消息中注入当前时间/日期                          |
| 2  | `PromptInjectionTransformer`   | 注入 ModeInjection 和 Lorebook 触发的提示词       |
| 3  | `PlaceholderTransformer`       | 替换消息中的 `{{placeholder}}` 占位符             |
| 4  | `DocumentAsPromptTransformer`  | 将文档附件转换为文本内容注入消息                         |
| 5  | `OcrTransformer`               | 对图片 Part 执行 OCR，将识别结果附加为文本               |
| 6  | `TemplateTransformer`          | 用 Pebble 模板引擎渲染消息（可访问 time/date/role 变量） |
| 7  | `WorkspaceReminderTransformer` | 若对话关联 Workspace，注入工作区路径提示                |

`PromptInjectionTransformer` 支持四种注入位置：

- `BEFORE_SYSTEM_PROMPT` / `AFTER_SYSTEM_PROMPT` — 插入到系统消息前后
- `TOP_OF_CHAT` — 插入到第一条用户消息前
- `BOTTOM_OF_CHAT` — 插入到最后一条消息前
- `AT_DEPTH` — 从最新消息往前数第 N 条处插入

---

## 阶段三：OutputMessage 变换管道

分三个时机调用：

| 时机                  | 方法                     | 说明                             |
|---------------------|------------------------|--------------------------------|
| 流式 chunk 到达时（实时）    | `transforms()`         | 真实变换，用于内部消息存储                  |
| 流式 chunk 到达时（UI 展示） | `visualTransforms()`   | 视觉变换，不影响实际存储（如流式 think tag 转换） |
| 生成完全结束后             | `onGenerationFinish()` | 最终后处理，如 base64 图片落盘            |

当前 Output 变换器：

| 变换器                                 | transforms            | visualTransform               | onGenerationFinish |
|-------------------------------------|-----------------------|-------------------------------|--------------------|
| `ThinkTagTransformer`               | —                     | ✓（` thinking` → Reasoning Part） | ✓（最终提取）            |
| `Base64ImageToLocalFileTransformer` | —                     | —                             | ✓（base64 → 本地文件）   |
| `RegexOutputTransformer`            | ✓（助手 regex OUTPUT 替换） | —                             | —                  |

---

## 阶段四：工具系统

### 工具注册顺序

工具集合由 `ChatToolFactory.createTools()` 一次性构建，`GenerationLoop` 再为其套上守卫：

1. **Memory Tools**（`buildMemoryTools`）— `assistant.enableMemory = true` 时，支持记忆的增删改
2. **Search Tools**（`createSearchTools`）— `assistant.enableWebSearch = true` 且模型没有内置搜索时
3. **Local Tools**（`localTools.getTools(assistant.localTools)`）— 按助手配置启用：
   - `JavascriptEngine`：执行 JS 代码片段
   - `TimeInfo`：获取当前时间
   - `Clipboard`：读写剪贴板
   - `Tts`：文字转语音
   - `AskUser`：向用户提问（需审批）
   - `ScreenTime`：获取屏幕使用时间
4. **Conversation Tools**（`createConversationTools`）— `enableRecentChatsReference = true` 时，查询历史对话
5. **Workspace Tools**（`createWorkspaceToolsIfReady`）— Workspace Shell 就绪时注入，含 `workspace_shell`
6. **Skill Tools**（`createSkillTools`）— 助手启用的 Skill 列表
7. **MCP Tools** — 所有已连接 MCP 服务器的工具，命名格式 `mcp__{serverName}__{toolName}`

### 工具审批状态机

```
Auto（默认）
    │ toolDef.needsApproval() == true
    ▼
Pending ──── 用户操作 ────► Approved → 执行工具
                       ──► Denied   → 返回拒绝错误
                       ──► Answered → 使用用户提供的文本作为结果
```

审批流程由 `ChatService.handleToolApproval()` 触发，更新状态后重新进入生成；`AgentLoop` 检测到
`canResumeExecution` 的 Tool 后直接跳过本轮生成，进入工具执行阶段。

### 工具输出截断

当 Workspace Shell 工具可用且工具输出超过 **32KB** 时，输出被截断：

- 前 4KB 保留在消息中
- 完整输出写入 `filesDir/tool_outputs/{toolCallId}.txt`
- 消息中附带 shell 读取指令提示

`search_web` 不参与截断：结果体积由用户设置的结果数决定，且结果列表 UI 与引用跳转依赖完整的 JSON。

---

## 阶段五：会话生命周期管理

`ConversationSession` 使用**原子引用计数**管理内存生命周期：

- `acquire()` / `release()` — UI 页面打开/关闭时调用
- `refCount == 0 && !isGenerating` — 触发 5 秒空闲超时后，`ChatService.removeSession()` 清理 session
- `setJob()` — 设置生成 Job，完成后自动置 null 并触发空闲检查

---

## 阶段六：后台通知

| 通知类型                 | 触发条件           | Channel                                    |
|----------------------|----------------|--------------------------------------------|
| Live Update（ongoing） | 生成过程中且 App 在后台 | `CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID` |
| 生成完成                 | 生成结束且 App 在后台  | `CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID`   |

Live Update 通知内容根据当前生成状态动态更新：

- 工具执行中 → 显示工具名与输入预览
- 推理中（Reasoning）→ 显示推理内容片段
- 写回复中 → 显示文本内容片段

---

## 关键文件路径

```
ai/src/main/java/me/rerere/ai/
├── agent/
│   ├── Agent.kt                    # AgentRequest / AgentHooks / runAgent
│   └── AgentLoop.kt                # Step 循环、工具执行、审批与 resume
app/src/main/java/me/rerere/rikkahub/
├── service/
│   ├── ChatService.kt              # 编排入口
│   ├── ConversationSession.kt      # 会话状态容器
│   └── ConversationInbox.kt        # 用户输入 / 运行时事件队列
└── data/ai/
    ├── GenerationLoop.kt           # 适配层：钩子、守卫、重试
    ├── agent/
    │   ├── AgentToolGuards.kt      # 审批、hardline、loop-guard、超时、截断
    │   └── StreamGuards.kt         # 流重试、空流检测
    ├── transformers/
    │   ├── Transformer.kt          # 接口定义与扩展函数
    │   ├── PromptInjectionTransformer.kt
    │   ├── TemplateTransformer.kt
    │   ├── TimeReminderTransformer.kt
    │   ├── ThinkTagTransformer.kt
    │   ├── RegexOutputTransformer.kt
    │   ├── DocumentAsPromptTransformer.kt
    │   ├── OcrTransformer.kt
    │   ├── Base64ImageToLocalFileTransformer.kt
    │   ├── PlaceholderTransformer.kt
    │   └── WorkspaceReminderTransformer.kt
    └── tools/
        ├── ChatToolFactory.kt      # 本轮工具集合的组装
        ├── LocalTools.kt           # 本地工具注册表
        ├── SearchTools.kt
        ├── ConversationTools.kt
        ├── WorkspaceTools.kt
        ├── SkillsTools.kt
        ├── MemoryTools.kt
        └── local/                  # 各工具实现
```
