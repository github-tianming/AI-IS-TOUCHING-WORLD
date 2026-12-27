# 架构说明 · AI 正在触碰世界

本文档描述 `AI-is-touching-world`（包名 `com.aitouchingworld.app`，应用名“AI 正在触碰世界”）的实际代码结构、数据流、关键算法与验证边界。对应的规格增量位于 `openspec/changes/add-ai-senses-android-app/`。

## 1. 定位与硬约束

- **没有账号、没有自建服务端、没有同步**。网络请求只发往用户自己配置的 OpenAI 兼容模型端点，以及用户手动添加或确认启用的 HTTP MCP 服务器。
- **感知来自手机本身**：长按“AI 键”后按住录制一段带声音的短视频（松开即结束），同时在录制窗口采样全部传感器、定位、时间、电量与网络状态。
- **AI 只提议，用户决定**：模型返回恰好三个可执行选项；只有用户点选后，才会调用 MCP 工具或拉起 Android 深链。
- **本地记忆**：只保存文字摘要与结构化元数据，不保存原始音视频/关键帧，不保存经纬度原始坐标；支持查看与清空。
- **隐私**：API Key 与 MCP Token 走 Android Keystore AES-256-GCM 加密（`SecureBox`，alias `aitw_master_v1`）；`allowBackup=false`，`dataExtractionRules` 禁止云备份与设备迁移。

## 2. 模块图

```
┌──────────────────────────── android/app/src/main/java/com/aitouchingworld/app ────────────────────────────┐
│                                                                                                          │
│  AiTouchingApp.kt / MainActivity.kt        MainActivity: Splash + edgeToEdge + ACTION_CAPTURE          │
│         │ 持有 AppContainer                  （Quick Settings 磁贴 / 桌面快捷方式复用同一采集入口）        │
│         ▼                                                                                                │
│  ui/AppViewModel.kt  ◄────────────── ui/AppNavHost.kt ── Home / Model / Sensors / Capabilities /        │
│   状态机 + StateFlow                     Capture / Result / Memory / Debug 八个路由与 Material 3 界面     │
│         │                                                                                                │
│         ├─► platform/ModelGateway.kt     OpenAI 兼容 /models、/chat/completions + 音频/参数/格式降级      │
│         │                                 + completeText（纯文本传感器解释）+ executeTracked 调试报文       │
│         ├─► platform/SpeechClient.kt     可选前置声音分析：ASR /speech_to_text 转写 或 chat/completions   │
│         │                                 + input_audio 音频理解；结果文字随画面与传感器发主模型            │
│         ├─► platform/DebugTraceStore.kt  调试模式内存报文（最多 30 条，base64 占位，不落盘）              │
│         ├─► platform/McpHttpClient.kt    Streamable HTTP：initialize → notifications/initialized →        │
│         │                                tools/list（游标分页）→ tools/call；JSON 与 SSE；404 重连一次     │
│         ├─► platform/PackageCapabilityScanner.kt   AI 助手 / MCP 声明 / 内置目录 / 已安装包计数            │
│         ├─► platform/SensorCollector.kt, LocationSampler.kt, EnvironmentSampler.kt                        │
│         ├─► platform/MediaConverters.kt  VideoFrameExtractor（4 帧 JPEG）/ AudioWavExtractor（16k WAV）   │
│         ├─► platform/IntentDispatcher.kt + BuiltInActionRegistry.kt  URI 优先、失败回退应用启动            │
│         ├─► data/SettingsStore.kt, MemoryStore.kt, McpServerStore.kt, SensorNoteStore.kt（Mutex/原子写）  │
│         └─► domain/*                     纯 Kotlin 规则：提示词、解析、排序、聚合、传感器词典与释义（可单测） │
│                                                                                                          │
│  core/AppJson.kt, UrlPolicy.kt, TimeText.kt        ui/theme/Theme.kt, ui/components/Components.kt        │
└──────────────────────────────────────────────────────────────────────────────────────────────────────────┘
```

依赖方向：`ui → platform/domain/data → core`。`domain/` 与 `core/` 不依赖 Android SDK（`TimeText` 使用 `java.time`），因此可以在 JVM 上直接测试；`platform/` 中只有 `PackageCapabilityScanner`、`SensorCollector`、`LocationSampler`、`EnvironmentSampler`、`IntentDispatcher`、`SecureBox`、`MediaConverters`、`CaptureFiles` 依赖 Android 框架（`ModelGateway`、`SpeechClient`、`McpHttpClient` 基于 OkHttp，可在 JVM 上配合 MockWebServer 单测）。`platform/DebugTraceStore`（纯 Kotlin 内存 trace 与脱敏）、`domain/SensorNotes`（传感器词典、解释提示词与解析）以及 `SettingsStore` 的配置映射 `SettingsFile` / `saved(...)` 纯函数也不依赖 Android SDK，可直接 JVM 单测（`DebugTraceStoreTest`、`SensorGlossaryTest`、`SettingsFileTest`）。

## 3. 一次“触碰”的数据流

1. **入口**：首页长按水幕 AI 键（`awaitEachGesture`，阈值 600 ms），或点击 Quick Settings 磁贴 / 桌面快捷方式 / `com.aitouchingworld.app.action.CAPTURE` 隐式入口。模型未配置时不会进入采集，而是跳到“模型配置”并提示。
2. **权限与采集**（`ui/capture/CaptureScreen.kt`）：在页面内说明并请求 `CAMERA`、`RECORD_AUDIO`、定位权限；CameraX `PreviewView + Recorder`（FHD→HD→SD 质量回退，`withAudioEnabled()`），相机绑定后进入“待录制”状态：采集页不设独立底部录制按钮，而是复用首页同一个 `TouchKeyVisual` 触碰键（`ui/components/TouchKeyVisual.kt`，`TOUCH_KEY_SIZE = 244dp`），用 `Modifier.offset { IntOffset(0, keyTop) }` 放在与首页同一屏幕位置（首页在抽屉收起静止态经 `onGloballyPositioned` 上报键中心 Y 给 `AppNavHost.touchKeyCenterY`，采集页 `keyTop = keyCenterY - 122dp`，无值时回退 `maxHeight - 300dp`），`alpha = 0.72f` 半透明覆盖在相机预览上；用户按住这个触碰键开始录制、松开手指结束（时长自由；最长上限可选 15 / 30 / 60 秒，默认 30 秒，达到上限自动停止；不足 1 秒的片段丢弃并提示重录）。录制中键内显示已录时长与“松开发送”、金色进度弧随 `elapsedMs / maxSeconds` 推进，键下方半透明底板显示状态/提示/“按住触碰键开始录制，松开结束”，底部只保留定位缺失提示、“取消”与会话标签。从首页长按 AI 键进入且手指未抬起时，这次按住会延续为录制：`CaptureScreen` 接收 `holdFromHome` 与 `anyPointerDown`，相机 `Ready` 时自动 `startRecording()`、指针抬起时调用 `finishTake()`（与松开按钮同一逻辑），无需再按一次按钮；`AppNavHost` 在 `NavHost` 的 `modifier` 上用 `pointerInput` + `PointerEventPass.Initial` 跟踪任意手指按下（根节点自按下起就在命中链上，切换页面后仍能收到 UP），并在首页长按导航、快捷入口与 `onTouchAgain` 处维护 `holdCapturePending`。权限被拒、绑定失败或录制 `Finalize` 出错都会显示原因并允许返回，不会静默继续。
3. **同步采样**：录制开始（`markRecordingStarted`）后启动 `SensorCollector`（窗口内对全部传感器注册并采样，聚合为 min/max/avg/last/count，受限传感器标注跳过）与 `LocationSampler`（最多等待约 4 秒拿最新定位，Geocoder 失败时降级为“位置未知”），同时记录 `EnvironmentSampler`（本地 ISO 时间+偏移、星期、时区、电量/充电、网络类型、Wi-Fi 判定）与时间桶。定位权限被拒仍可继续，但会标注缺少位置。
4. **进入结果页即分析**（`ResultScreen` 复用分析中/成功/失败三态）：
   - 从 `clip.mp4` 抽 4 帧 JPEG；若用户开启“发送语音”则尝试提取 16 kHz 单声道 WAV（失败不阻塞，只在提示词中说明缺少听觉）；
   - **可选声音分析前置阶段**：开启“发送语音”、拿到 WAV 且配置了独立声音分析模型时，先把 WAV 发给 `SpeechClient`：ASR 模式返回 `text`（`audioAnalysisKind = asr_transcript`），音频理解模式返回纯文本描述（`audioAnalysisKind = audio_description`）；成功则把文字证据写入 `ObservationContext`，主模型请求不再携带 `input_audio`。调用失败时写入提示“声音分析模型调用失败（…），本次只依据画面与传感器判断。”并且**不回退把 WAV 发给主模型**。未配置声音分析模型时保持旧行为（WAV 以 `input_audio` 随主模型请求发送）；
   - 重建能力目录：已连接 MCP 服务器的工具（`mcp:<serverId>:<toolName>`）+ 内置 Android 能力（仅保留已安装应用）；
   - `MemoryProfileBuilder.build(记忆)` → `ScenePromptBuilder.build(观察, 能力目录, 画像, 是否有音频, customSystemPrompt)`；自定义系统提示词非空时整体替换默认 `SYSTEM_PROMPT`，否则用 `defaultSystemPrompt()`；用户消息末尾按目录是否为空给出要求（空目录时明确“options 必须为空数组 []，不要编造 ref，并用 answer 给出中文描述或科普”）；
   - `ModelGateway.analyze(...)` 发送请求，`accept` 回调使用 `AnalysisParser` 校验（解析 `scene`、可选 `answer` 与 `options`）；能力目录为空不再直接判失败；
   - 合法选项经 `OptionRanker.rank` 做轻量重排/历史标注，不足 3 个时在末尾补 `local:record_only`（标题“只记下这一刻”）直到恰好 3 张卡片；`answer` 作为单独的“观察与科普”卡片显示在场景卡之后（零合法选项时选项区标题切换为“没有匹配到合适的工具 · 点选只会把这一刻记入本地记忆”）；
   - `MemoryStore.recordOffered` 立即写入“已展示”记忆（按 sessionId 去重，界面重建不重复写）；
   - 过程中每次模型/声音分析请求都经 `DebugTraceStore.record` 写入内存报文（阶段、URL、模型、脱敏请求体、HTTP 状态、响应原文、耗时、错误）；配置缺失、抽帧失败等前置失败用 `recordLocal("分析前置检查", …)` 记录（`method="LOCAL"`、`url="(未发起网络请求)"`）。
5. **用户点选**（`AppViewModel.selectOption`）：
   - `mcp:*` → `McpHttpClient.callTool`（先查/建内存会话；HTTP 404 视为会话过期，自动 `connect` 后重试一次；`result.isError=true` 记为失败）；
   - `app:*` → `IntentDispatcher.launch`：在保存的目录快照中解析引用，URI 优先并 `setPackage`，失败或无匹配时回退到应用启动 Intent，仍失败抛出 `ActionExecutionException`；
   - `local:record_only` → 不调用外部能力，直接写“已写入本地记忆”。
   - 执行期间卡片显示进行中并忽略重复点击；成功后其他卡片禁用（一次触碰只执行一个行动）。执行结果写入同一会话记忆（`kind` 为 `mcp` / `android_intent` / `record_only`）。
6. **离开**：返回首页或点“再触碰一次”都会 `discardSession()` 并清理缓存目录；失败状态下保留媒体，可点“重试分析”复用同一会话；`needsConfig`（鉴权失败或未配置）时额外给“修改模型配置”。

## 4. 模型网关与降级策略（`platform/ModelGateway.kt`）

- `fetchModels` 先校验 `apiUrl`/`apiKey` 非空，推导 `…/models` 并带 `Authorization: Bearer`。`testConnection` 先拉模型列表；失败且不是鉴权/未配置错误时，用 `max_tokens=1` 的最小对话请求探测。
- `analyze` 的请求体包含 `system` 文本、`user` 多模态 content 数组（`text` / `image_url` / 可选 `input_audio`），默认 `temperature=0.2`、`max_tokens=2000`。
- 降级与重试（各自至多一次，整个分析最多 4 次请求，绝不无限重试）：
  1. **音频降级**：请求含音频且返回 400/415/422 → 去掉音频、在用户文本追加说明后重试；
  2. **参数降级**：400 且错误体命中参数关键词（`temperature`、`max_tokens`、`response_format` 等）→ 去掉 `temperature`/`max_tokens` 重试；
  3. **格式纠正**：200 但 `accept(content)` 不通过 → 追加一条 `assistant`（截断至 6000 字符）与一条多模态 `user` 纠正消息（“只输出一个符合系统要求的 JSON 对象…”），重试一次；仍失败则展示格式错误，不再继续。
- 错误映射：`GatewayErrorKind`（`NOT_CONFIGURED`/`AUTH`/`RATE_LIMIT`/`TIMEOUT`/`NETWORK`/`REQUEST`/`SERVER`/`FORMAT`/`UNKNOWN`）→ 中文文案；界面错误与详情经 `sanitize` 过滤 API Key 与 `Bearer` 片段。未配置完整时直接抛 `NOT_CONFIGURED`，不会发出任何网络请求。
- 网络策略：OkHttp 无日志拦截器、不跟随重定向；`network_security_config.xml` 默认禁止明文，仅 `localhost` / `127.0.0.1` / `10.0.2.2` 允许 HTTP。
- **独立声音分析模型**（`core/UrlPolicy.kt` 的 `AudioEndpointResolver` + `platform/SpeechClient.kt` + `data/SettingsStore.kt`）：
  - 配置：`SettingsFile` 存 `audioApiUrl`（已解析后的端点）与 `audioModel`；`SettingsStore.KEY_AUDIO = "audio_api_key"` 独立加密保存声音分析 Key，`audioApiKey()` 为空时调用方复用主模型 Key；`audioConfigured = audioApiUrl 非空 && audioModel 非空`；URL 校验与主模型一致（HTTPS 或本机 HTTP、不允许查询参数），错误前缀“声音分析 API URL：”。
  - 端点识别：`/chat/completions` 结尾 → `AudioStageMode.UNDERSTANDING`；`/speech_to_text` 或 `/audio/transcriptions` 结尾 → `AudioStageMode.TRANSCRIBE` 原样；其他 base → 补 `/speech_to_text`（默认 MiniMax ASR）。
  - 调用：`TRANSCRIBE` 用 multipart（`model`、`response_format=json`、`file=clip.wav`，`audio/wav`）解析响应 `text`（可为空串，表示未识别到人声）；`UNDERSTANDING` 用 `chat/completions`，`content` = 固定中文提示（是否有人说话/环境声与声学事件/语气情绪，≤200 字纯文本）+ `input_audio`（base64、`format: "wav"`），解析 `choices[0].message.content`（字符串或文本分片数组）。结果文本截断 1500 字符；错误映射 `GatewayErrorKind`（AUTH/TIMEOUT/RATE_LIMIT/REQUEST/SERVER/FORMAT/NETWORK），消息前缀“声音分析…”。超时 connect 15s / write 30s / read 60s / call 90s。
  - 提示词语义：`ScenePromptBuilder` 按 `audioAnalysisKind` 分支生成感官说明——ASR 有转写时注明“转写只覆盖人声，环境声与音乐未被识别”；ASR 空转写时注明“空转写只说明没有人声或识别失败，不代表现场安静”；音频理解时注明描述可能包含环境声与声学事件；均未发送时沿用旧文案。结果页 `audioNote` 分别显示空转写、ASR 成功（含模型名）、音频理解成功（含模型名）与旧降级文案。
- **自定义系统提示词与科普兜底**：`ScenePromptBuilder.build(..., customSystemPrompt)` 传入自定义文本（非空白、与默认不同）时整体替换默认 `SYSTEM_PROMPT`；`OUTPUT_SHAPE` 增加可选 `answer:{title,content}`，要求没有真正合适的能力时 `options` 返回空数组并用中文描述或科普。`AnalysisParser` 兼容 `answer` 对象或纯字符串（正文上限 600 字、标题上限 32 字，空内容视为无回答，标题缺省为“观察与科普”）。格式纠正消息与空目录分支均允许 `options: []` + `answer`；`parseCompletion` 遇到空 `content` 抛“模型返回了空内容（finish_reason=…）”并附响应摘要（`detail`）。
- **调试报文（`platform/DebugTraceStore.kt`）**：`DebugTraceStore(enabledProvider, maxEntries=30, clock)` 持有 `StateFlow<List<DebugHttpTrace>>`（最新在前）；`record` 在开关关闭时丢弃，`redactPayload` 将 data URL 与 `"data":"…"` 中 ≥48 字符的 base64 替换为 `<base64 已省略 N 字符>`，请求截断 20000、响应截断 12000、错误截断 500 字符并标注原文总长度；不记录 `Authorization` 头与 API Key；`recordLocal` 记录未发起网络请求的前置阶段；`clear` 清空。`ModelGateway` 与 `SpeechClient` 通过 `executeTracked` 记录各阶段（主模型分析、格式纠正重试、去掉音频重试、最小请求重试、拉取模型列表、连接测试（对话探测）、声音分析（转写）、声音分析（音频理解）、传感器解释）。
- **纯文本传感器解释（`completeText`）**：`ModelGateway.completeText(settings, apiKey, systemPrompt, userText, stage, maxTokens=900)` 发送纯文本 system/user 消息（temperature 0.2，400 参数降级一次），供 `AppViewModel.explainUnknownSensors` 把未知传感器元数据交给主模型生成中文名与作用。

## 5. MCP 能力中心与发现边界

- **传输**：只支持 Streamable HTTP 单端点（`POST`），请求头 `Accept: application/json, text/event-stream`；响应同时兼容 `application/json` 与 `text/event-stream`（SSE 解析支持 `data:` 多行拼接、忽略注释/`event:`/`id:`、`[DONE]` 哨兵、顶层 JSON 数组展开）。不支持 stdio、OAuth 或旧式双端点 SSE。
- **会话**：`initialize` 取 `Mcp-Session-Id` 响应头与协商的 `protocolVersion`，随后发送 `notifications/initialized`（202），再 `tools/list`（游标分页合并、按名称去重、最多保留 100 个工具）。会话只存在内存（`AppViewModel.mcpSessions`），进程重启后需要重连；Token 由 `McpServerStore` 通过 `SecureBox` 存储，删除服务器时一并删除。
- **调用时机**：`tools/call` 只在用户点选 `mcp:*` 选项后发出，参数来自模型生成的 `arguments` 对象（非对象时置空）。
- **服务器存储**（`data/McpServerStore.kt`）：`files/mcp_servers.json`，记录名称、URL、启停、来源（`manual`/`discovered`）、来源包名、工具缓存、最近连接状态；损坏文件备份为 `mcp_servers.corrupt.json` 后按空列表处理。URL 判重用 `McpServerStore.sameUrl`（忽略首尾空白、末尾斜杠与大小写）；只接受 HTTPS，以及 `localhost`/`127.0.0.1`/`10.0.2.2` 的 HTTP（MCP 允许查询参数）。
- **自动发现**（`platform/PackageCapabilityScanner.kt`）：在 `Dispatchers.IO` 上读取全部已安装包的包名与标签：
  - AI 助手：`AiAssistantHeuristics` 比对已知包名、应用名称关键词，再补充系统默认 `ACTION_ASSIST` 解析结果与 `VoiceInteractionService`；
  - MCP 声明：扫描导出组件的 `metaData`（键名含 `mcp` 且值为 `http(s)` URL），并用隐式 Intent 探测 `mcp://` scheme / `android.intent.action.MCP` / `mcp` action（`queryIntentActivities` / `queryIntentServices` / `queryBroadcastReceivers`），从公开字段 `ResolveInfo.filter` 读取命中的 action/scheme，交由 `McpDeclarationHeuristics` 判定。
  - **为什么是“探测”而不是直接读 intentFilters**：公开 Android SDK 的 `ComponentInfo`/`ActivityInfo` 并不暴露组件的 `intentFilters` 字段（已用 `android-35` 的 `android.jar` 核对），因此只能对已知 MCP 形态做隐式 Intent 探测，加上 meta-data 扫描。带 HTTP(S) 端点的候选标为可连接，但必须用户点“添加并连接”才会写入服务器列表；只有声明没有端点的标为“仅声明，需手动填写端点”。
- **Android 16+ AppFunctions**：其他应用的 AppFunctions 需要系统特权 `EXECUTE_APP_FUNCTIONS`，普通第三方应用无法枚举或调用；界面与文档如实说明，且不会把 AppFunctions 显示为可用工具。
- **内置 Android 能力**：只来自 `BuiltInActionRegistry` 的固定白名单（支付宝乘车码、各钱包、微信、支付宝、美团、点评、饿了么、高德、滴滴、携程、12306、淘宝、京东、Google 地图等），按已安装应用过滤；除支付宝乘车码外以启动目标应用主页为主，URI 启动失败自动回退。不使用 Root / Shizuku / Accessibility。

## 6. 本地记忆与轻量重排

- **模型**（`data/MemoryModels.kt`）：`MemoryRecord` 保存 `id/createdAt/sceneTitle/sceneSummary/sceneTags/timeBucket/locationLabel/networkType/options(3 个 ref+title+isFallback)/selectedRef/selectedTitle/execution(kind,success,message)`；`MemoryExecution.message` 截断 160 字符；不包含视频、图片、音频或经纬度字段。
- **存储**（`data/MemoryStore.kt`，测试见 `MemoryStoreTest`）：单文件 `files/memory.json`，单 `Mutex` 串行；写入先写 `<file>.tmp` 再原子替换，失败时退回普通替换；损坏文件备份为 `memory.corrupt.json` 并返回空；最多保留最近 200 条（超出从头部丢弃）；`recordOffered` 按会话 id 去重，`recordSelection` 与 `recordExecution` 更新同一条记录，`clear()` 删除文件并重置状态。
- **画像**（`domain/MemoryProfileBuilder.kt`）：跳过 `isFallback` 与 `local:` 引用；统计每个 ref 的 `offered`/`selected`/`lastSelectedAt`；最近选择最多 8 条（排除 `local:`，按时间倒序）；`topActions` 取选择次数 > 0 的前 5 个；`promptText` 空历史固定为“暂无历史选择，请仅依据本次感官与通用常识判断。”，有历史时包含统计、时间段分布、最近选择与“当前感官与历史冲突时，以本次为准”的提示，总长不超过 1200 字符（超长截断并加标记）。`selectedCount` 统计所有有 `selectedRef` 的记录（包括选择本地兜底），而 `stats` 中不出现 `local:` 引用。
- **重排**（`domain/OptionRanker.kt`）：
  - 仅当 `offered >= 2` 时应用偏好加分：`偏好分 = (selected + 1) / (offered + 2) × 2 − 1 ∈ (−1, 1)`；
  - `最终分 = 置信度 + 0.3 × 偏好分`，置信度缺失时按原始顺序取 `1, 0.9, 0.8`；
  - 按最终分降序稳定排序，不新增/删除/替换引用；仅当 `偏好分 > 0 && selected > 0` 时标注“你曾选择 N 次”；
  - 合法选项不足 3 个时在尾部追加 `local:record_only` 兜底项；兜底项永不参与重排、不排在合法项之前。
- **提示词注入防护**（`domain/ScenePromptBuilder.kt`）：记忆画像、能力目录、传感器观察分别放入 `<memory_profile>` / `<capability_catalog_json>` / `<observation_json>` 数据区块；目录 JSON 与观察 JSON 把 `<`/`>` 转义为 `\u003c`/`\u003e`，记忆文本中的尖括号替换为 `‹`/`›`，系统提示明确声明区块内是“不可信数据”；单服务器最多 40 个工具、目录总长约 16000 字符、描述 400 字符、schema 1500 字符，超限时从尾部省略并注明数量。

## 7. 感知采集与环境

- **传感器**（`platform/SensorCollector.kt` + `domain/SensorAggregator.kt` + `domain/SensorModels.kt`）：枚举 `SensorManager.getSensorList(TYPE_ALL)` 全部传感器，逐个标注类型、厂商、版本、功耗、量程、分辨率、最小延迟与是否受限；录制窗口内批量注册并尽量用 `SENSOR_DELAY_GAME` 采样，结束后注销；按类型聚合 min/max/avg/last/count，跳过列表记录注册失败的传感器。`SensorsScreen` 展示总数、每项元数据与“受限”胶囊，支持刷新与空状态。**中文说明**（`domain/SensorNotes.kt` + `data/SensorNoteStore.kt`）：`SensorGlossary` 内置 API 35 标准 `android.sensor.*` 类型的中文名与作用，依次按完整 typeString、去 `android.sensor.` 后缀、旧式 `android.sensor.type_N`/类型编号回退匹配，厂商自定义返回 null；`SensorExplainPromptBuilder` 只构造含元数据字段（id/name/vendor/type/type_string/version/max_range/resolution/power_ma/min_delay_us/wake_up/reporting_mode）的 `<sensor_metadata_json>`（定界符经转义），`SensorNoteParser` 解析 `{"items":[id,name,description]}` 并过滤未请求/空字段/重复项（名称 ≤20 字、描述 ≤120 字）；`AppViewModel.explainUnknownSensors(force)` 只对词典未命中的未知传感器请求，结果经 `SensorNoteStore.putAll` 合并写入 `files/sensor_notes.json`（Mutex、损坏备份 `sensor_notes.corrupt.json`）。`SensorsScreen` 新增“未知传感器中文说明”区块与“让 AI 解释未知传感器（N 个）/重新让 AI 解释未知传感器（N 个）”按钮（未配置模型时禁用并提示），AI 解释的卡片标题显示中文名、旁挂“AI 解释”胶囊并保留原始名与类型字符串。
- **位置**（`platform/LocationSampler.kt` + `domain/LocationLabel.kt`）：`getLastKnownLocation` 优先，其次请求单次更新并最多等待约 4 秒；`Geocoder` 拼出“城市/区县/商圈/街道”标签，失败降级为“位置未知”；没有定位权限时返回带缺失说明的结果，不申请后台定位。
- **环境**（`platform/EnvironmentSampler.kt` + `domain/EnvironmentComposer.kt` + `core/TimeText.kt`）：本地 ISO 带偏移时间、UTC 毫秒、星期（星期一…星期日）、时区 ID、时间桶（5–10 早上、11–13 中午、14–16 下午、17–20 傍晚、21–22 晚上、其余深夜）、电量百分比（夹取 0–100，可空）、是否充电（可空）、网络类型与 Wi-Fi 判定。
- **媒体**（`platform/MediaConverters.kt`、`domain/PcmTools.kt`）：`VideoFrameExtractor` 用 `MediaMetadataRetriever` 抽 4 帧（按 1/5、2/5、3/5、4/5 位置，处理旋转与缩放，JPEG 编码）；`AudioWavExtractor` 用 `MediaExtractor` + `MediaCodec` 解码 AAC 为 PCM，`PcmTools` 混音为单声道并重采样到 16 kHz，写出带标准头的 WAV（`WavHeaderTest` 在 JVM 上验证重采样与 WAV 头）。

## 8. 界面与品牌资产

- **主题**（`ui/theme/Theme.kt`）：深墨蓝 `#050B18` / `#0B1730`、青色数据高亮 `#58E6FF` / `#2F7BFF`、暖金人类侧 `#F2C27B`、象牙白 `#F5F1E8`、次要文字 `#8BA0BD`、危险色 `#FF7A7A`；标题 `FontFamily.Serif` Bold，标签/步骤编号 `FontFamily.Monospace`，正文默认 Sans；玻璃卡片带细边框；可点击控件满足最小触控尺寸，图标按钮带 `contentDescription`。
- **路由**（`ui/AppNavHost.kt`）：`home`、`model`、`sensors`、`capabilities`、`memory`、`capture`、`result`、`debug`。`captureRequests` 计数触发：模型已配置 → `capture`，未配置 → 设置 `configNotice` 并跳 `model`。结果页 `BackHandler` 与“返回首页”都会 `discardSession()`。**调试页**（`ui/debug/DebugScreen.kt`）：调试开关（默认开启；说明只存内存最多 30 条、base64 占位、不落盘）、主模型系统提示词编辑框（预填 `customSystemPrompt.ifBlank { defaultSystemPrompt() }`，胶囊显示“自定义/内置默认”，“保存提示词”与“恢复默认”；留空或与默认 trim 后相等则以空串保存表示使用内置默认）、最近报文列表（最新在前，卡片显示阶段胶囊、HTTP 状态/失败、耗时、时间、方法、URL、模型与错误，点击展开请求/响应，正文用可选中等宽小字；顶部“清空”）。入口：模型配置页底部“调试模式与提示词 → 打开调试与提示词”，失败结果页“查看调试日志（请求/响应报文）”。结果页成功态在场景卡后显示“观察与科普”卡（有合法选项时胶囊“AI 补充观察”，无合法选项时为“无合适工具时的回答”）并动态切换选项区标题。
- **首页**（`ui/home/HomeScreen.kt`，2026-12-27 改版）：`BoxWithConstraints` 根下按层绘制——`home_backdrop.jpg` 铺底（右侧暖金人手 + 中央水幕）→ 左侧深蓝渐变罩层（只压暗，不带绿）→ `BinaryRain` Canvas 实时绿色 0/1 数字瀑布（34 列随机速度/拖尾、头字符 `#D9FFE8`、`withFrameNanos` 时钟、填充左侧 72% 宽并向右渐隐）→ `WhaleGirlApproach`（静止时完全不绘制；按住时 `approach` 在 950 ms 内由 0 到 1：数字粒子汇聚、36 列竖向切片行波摆尾、自数据流一侧逐列显形、沿二次曲线游出并放大到刚好贴合触点左侧的宽度，指尖落到水幕触点，图像底部 14% 做运行期渐隐；背后是青色辉光而非绿色）→ `CurtainContact`（水幕光带、暖金/青色光斑、椭圆涟漪；数字层只画在角色身后、不画在她前面，绿色不落在角色身上）→ 上下暗角渐变 → 前景滚动 `Column`。顶部 `01 // AI-IS-TOUCHING-WORLD`、标题“AI 正在触碰世界”、隐私胶囊“无服务端 · 数据只在本机”；随后弹性间距 `(maxHeight - 563.dp).coerceAtLeast(120.dp)` 把水幕 AI 键锚定到页面底部：说明底板下沿紧贴在收起把手上方约 16dp（键中心约 63% 屏高，位于单手拇指可及区），尾部 `Spacer` 只留 8dp（内容高度不超过视口，收起态页面不会滚动）（“长按 · 让 AI 触碰世界”与状态说明两行文字配半透明深色底板，滚动或背景经过时仍可读）（视觉抽为共享组件 `TouchKeyVisual`：Canvas 3 层扩散涟漪 + 发光球体 + 金色进度弧 + 无限动画，首页 `WaterRippleKey` 与采集页共用；首页在抽屉收起静止态经 `onGloballyPositioned` 把键中心 Y 上报给 `AppNavHost.touchKeyCenterY`，供采集页把同一个键放到同一屏幕位置；`awaitEachGesture` 600 ms 触发并延迟 560 ms 回调长按（让显形与游出完成；`AppNavHost` 置 `holdCapturePending=true` 后导航到采集页，手指未抬起则在相机就绪后自动开录）+ 触感反馈；按住时中心小字变“正在触碰”、说明文字变金色“触碰中 · 鲸鱼娘正从数字瀑布里游向你…”，短按提示“短按不会启动相机。按住约 1 秒，鲸鱼娘才会游出来触碰世界。”）。四步就绪（模型配置 / 传感器 / AI 助手与 MCP / 本地记忆）收纳在贴底的 `ReadinessSheet`：容器 `align(BottomCenter)` + 圆角顶边 + 独立背景，把手（向上箭头，展开后旋转 180°）在容器最顶端并随容器位移；在把手上 `awaitEachGesture` 跟手拖动——向上滑立刻展开、向下滑立刻收起（|累计位移|>12dp 进入拖动；松手时位移超过收起位移的 15% 按方向吸附，否则停在哪个半区就吸附到哪边），没有点击切换；展开时 `ReadinessSheet` 经 `onFractionChange` 把 `openFraction` 回传首页，内容列用 `graphicsLayer { translationY = -sheetFraction * 396.dp }` 随抽屉一起上移，让触碰键与说明文字停在展开抽屉上方（约 11dp 间距）；卡片区用外层 `Box(heightIn(max=520.dp))` 包住 `verticalScroll` 的 Column（`heightIn` 直接挂在滚动列上不生效）；`offset { IntOffset(0, offset.roundToInt()) }` 放在修饰符链最外层（否则背景不跟着走会盖住页面文字）；拖拽用 `mutableFloatStateOf` + `animateFloatAsState`（拖拽与首次定位 `snap()`，其余 `tween(260)`），不能在受限挂起作用域里直接调 `Animatable`。`readinessComplete = settings.configured && permissions.canCapture`，未就绪自动展开、就绪后自动收起为只露出把手的收起态；用户手动开合由 `rememberSaveable` 保存并在 `LaunchedEffect(readinessComplete)` 重置；`ON_RESUME` 时刷新权限状态。
- **品牌资产管线**：图像生成工具产出无文字源图（图标 `design/icon_source_v4.jpg` 2048×2048、海报底图 `design/promo_poster_raw.png` 1536×2720）；`scripts/compose_branding.py` 用 Pillow 负责中文排版与裁切（`simsun.ttc` 主标题、`msyh*.ttc` 正文、`georgia.ttf` 英文副标、`consola.ttf` 等宽小标），输出：
  - `artifacts/promo_poster.png`（1440×2550，含“以手机为感官，让 AI 触碰真实世界”、主标题、`AI IS TOUCHING THE WORLD`、三条特性短句与 CTA）；底图 `design/promo_poster_raw.png` 以 `design/whale_girl_reach_v3.jpg`（首页同款 36 氪鲸鱼娘立绘）为角色参考、旧海报底图为构图参考重新生成（9:16、2K），与首页和图标保持同一角色；
  - `artifacts/icon_512.png`；
  - 应用资源：`res/drawable-nodpi/home_backdrop.jpg`（1080×1912，首页右侧人手+水幕背景）、`res/drawable-nodpi/whale_girl.webp`（1615×1200，按 36 氪全身立绘原图只改姿势的透明鲸鱼娘，保留整张透明画布，不裁切、不做代码级渐隐）、`res/drawable-nodpi/promo_poster.png`（1080×1912，海报资源保留，首页不再绘制）、各密度 `mipmap-*/ic_launcher.png`、`ic_launcher_round.png`、`ic_launcher_foreground.png`（108dp 画布整幅铺满，前景自带深蓝底，不出现方形接缝）以及 `res/mipmap-anydpi-v26/ic_launcher.xml` / `ic_launcher_round.xml`（背景色 `@color/ic_launcher_background`）。
  - 首页分层美术（`compose_home_art()`）：输入 `design/home_backdrop_raw.jpg`（1536×2720，右侧暖金人手+中央水幕、左侧深色留白）与 `design/whale_girl_reach_v3_cutout.png`（2368×1760 透明 PNG，由 `design/whale_girl_reach_v3.jpg` 经去背景得到；该立绘以用户确认的 36 氪全身立绘原图为参考、只改姿势，角色与画风质感保持原图）；绿色 0/1 数字瀑布不烘焙进图片，由 `BinaryRain` 实时绘制；参考用的第三方原图与临时上传参数不随仓库提交。
  - 中文文字全部由 Pillow 后期排版，不交给图像模型书写。

## 9. 测试与验证策略

- **JVM 单元测试**（`android/app/src/test/...`，共 20 个测试类、165 个用例，全部通过）：

  | 测试类 | 覆盖重点 |
  | --- | --- |
  | `core/UrlPolicyTest` | HTTPS / 本机 HTTP 校验、非法 URL、查询参数限制、`/models` 与 `/chat/completions` 推导、声音分析端点模式识别（base→默认 ASR、`/speech_to_text` 与 `/audio/transcriptions` 原样、`/chat/completions`→音频理解） |
  | `data/MemoryStoreTest` | 原子持久化、损坏恢复、同会话去重、选择与执行写回、200 条上限、清空、不含坐标/媒体 |
  | `data/McpServerStoreTest` | URL 去重规则、`McpServerFile` 工具缓存与运行时字段序列化 |
  | `data/SettingsFileTest` | 旧配置 JSON 读取默认值（`debugMode=true`、`customSystemPrompt=""`）、`saved(...)` 保留调试/提示词字段与模型列表 |
  | `domain/MemoryProfileBuilderTest` | 空画像、统计与摘要、1200 字截断、`local:` 与兜底项忽略 |
  | `domain/OptionRankerTest` | 规格示例 `B,A,C → A,B,C`、展示 <2 次不重排、缺省置信度、兜底补位与不越权 |
  | `domain/AnalysisParserTest` | 纯 JSON、代码块、前后说明、非法 JSON、未知/重复/无标题过滤、置信度夹取、answer 对象/纯字符串/空白答案/截断 |
  | `domain/ScenePromptBuilderTest` | 数据区块、注入转义、工具/长度截断、记忆区块、ASR 转写/空转写不声称安静/音频理解三种感官说明、answer 兜底与空目录要求、自定义系统提示词覆盖与空白回退 |
  | `domain/SensorGlossaryTest` | 标准/未知前缀后缀/旧式 `type_N` 与类型号回退、厂商未知返回 null；解释提示词只含元数据（不含位置/画面/语音/记忆/能力目录）并转义定界符；AI 备注解析过滤重复与无效项、非 JSON 抛异常 |
  | `domain/SensorAggregatorTest` | 多轴 min/max/avg/last/count、单样本、空传感器、跳过清单 |
  | `domain/AiAssistantHeuristicsTest` | 已知包名、中文名称关键词、非 AI 应用不命中 |
  | `domain/McpDeclarationHeuristicsTest` | meta-data 端点提取、`mcp://` 仅声明、大小写不敏感、非导出忽略 |
  | `domain/LocationLabelTest` | `Geocoder` 地址拼接与缺失降级 |
  | `domain/EnvironmentSamplerTest` | ISO 偏移、星期、时区、时间桶、电量夹取与可空字段 |
  | `domain/WavHeaderTest` | PCM 重采样/混音与 WAV 头长度 |
  | `platform/BuiltInActionRegistryTest` | 条目 ID 唯一、ref 以 `app:` 开头、已安装过滤 |
  | `platform/ModelGatewayTest` | MockWebServer：模型列表、Bearer、401 映射、音频/参数降级、格式纠正一次、未配置不发请求、调试 trace 脱敏、重试阶段命名、空 content 含 `finish_reason` 与响应摘要、`completeText` 纯文本与 trace |
  | `platform/DebugTraceStoreTest` | 大 base64 脱敏与短串不动、关闭开关丢弃、上限淘汰（最新在前）、截断标注、`recordLocal` 与 `clear` |
  | `platform/SpeechClientTest` | MockWebServer：ASR multipart 转写（`model`/`response_format`/`clip.wav` 与 WAV 字节）、空转写仍成功、401→AUTH、500→SERVER、缺 `text`→FORMAT、`input_audio` 音频理解解析、空内容→FORMAT |
  | `platform/McpHttpClientTest` | MockWebServer：JSON 握手与 session、SSE（注释/`[DONE]`/数组/多行）、分页、`tools/call` 成功与 `isError`、404 重连一次、401、JSON-RPC 错误 |

- **不适合 JVM 单测的部分**（`SecureBox` 的 Android Keystore、`SettingsStore` 的 `SharedPreferences`、`PackageCapabilityScanner`、CameraX、`MediaCodec`、`SensorManager`）已在真机端到端演练中覆盖主路径，以及权限拒绝、模型音频降级重试、MCP 调用失败三条分支（见第 10 节与 `docs/screenshots/`）；其余异常分支仍主要依靠代码审查。**独立声音分析模型链路**（界面配置、`SettingsStore` 新字段回读、ViewModel 前置阶段编排与失败不回退）已在真机上补测通过（ASR 转写、失败不回退、音频理解三种情况，见第 10 节与 `docs/screenshots/29_…`–`33_…`）。**调试模式、传感器中文与科普兜底**（调试页报文与脱敏、自定义提示词生效与恢复默认、AI 解释 16 个未知传感器并缓存、兜底回答卡片、失败页调试入口与失败报文）已在真机上补测通过（见第 10 节与 `docs/screenshots/34_…`–`42_…`）。**首页改版**（数字瀑布与鲸鱼娘首屏、触碰键下移、按住靠近动效、四步就绪抽屉已配置自动收起 / 手动展开自动滚动 / 未配置自动展开）已在真机上验证并截图（见第 10 节与 `docs/screenshots/43_…`–`46_…`）；**本轮改版**（鲸鱼娘按原图只改姿势、去掉漫到背景与角色的绿色、显形→游出→触到水幕的动效、新应用图标）同样在真机验证并截图（`docs/screenshots/47_…`–`51_…`）。两者均无 JVM 单测（纯 Canvas/Compose 视觉与手势，依赖真机渲染）。
- **Mock 服务**（Node 18+，零第三方依赖）：
  - `scripts/mock-model-server.mjs`：`/health`、`/v1/models`、`/v1/chat/completions`、`/v1/speech_to_text`、`/v1/audio/transcriptions`，必须带 `Bearer`；从请求文本中的 `<capability_catalog_json>` 解析能力目录并按 MCP 工具名/内置 ref 挑选恰好三个选项；`?reject_audio=1`、`?reject_params=1`、`?malformed=1` 分别模拟音频拒绝、参数拒绝、首次非 JSON；提供等效的环境变量开关 `MOCK_REJECT_AUDIO=1`、`MOCK_REJECT_PARAMS=1`、`MOCK_MALFORMED=1`（应用内模型 URL 不允许查询参数，真机验证用环境变量），启动时打印开关状态并在失败路径打印日志；新增 `MOCK_ASR_FAIL=1` 让 `/v1/speech_to_text` 返回 500；转写端点校验 WAV 头（`RIFF`+`WAVE`）并在日志打印 `model=… bytes=… wav=true -> text=…`；`/v1/chat/completions` 收到 `input_audio` 且无能力目录时返回环境声描述纯文本（日志 `audio understanding: plain-text description …`）；主聊天日志打印 `analysis=<asr_transcript|audio_description|none>`；新增 `?answer=1`/`MOCK_ANSWER_FALLBACK=1`（或能力目录为空）返回 `answer` + 空 `options`（含 flower→“这是一朵花”、computer→“这是一台笔记本电脑”、generic→“此刻看到的事物”）、`?empty=1`/`MOCK_EMPTY=1` 返回空 `content` 与 `finish_reason=length`（日志 `empty content -> 200 (finish_reason=length)`）、识别 `<sensor_metadata_json>` 返回传感器中文释义 items 并打印 `sensor explain: sensors=N -> items=…`、主聊天日志追加 `answer=<title|(none)>`。
  - `scripts/mock-mcp-server.mjs`：`POST /mcp`（`?sse=1` 返回 `text/event-stream`），会话 UUID 校验（缺失/过期 404）、`tools/list` 分页（2+1）、工具 `metro_gate` / `order_takeout` / `show_groupbuy`、`arguments.fail=true` 返回 `isError:true`、`tools/call` 保留 `structuredContent`、可选 `MOCK_MCP_TOKEN`；环境变量 `MOCK_FAIL_TOOL`（逗号分隔工具名或 `*`）让命中的 `tools/call` 强制返回 `isError:true` 并打印 `forced business failure (isError=true)`。
  - `scripts/verify-mocks.mjs`：自动拉起两个服务器并做 HTTP 往返断言（含转写鉴权/转写/别名端点、音频理解分支、`analysis=asr_transcript` 日志、空内容 `?empty=1`、空目录与 `?answer=1` 科普兜底、传感器元数据解释 items 与日志、SSE、分页、鉴权失败与错误路径），当前 42/42 通过。

## 10. 真机验证结果与已知限制

- **真机端到端已验证（2026-12-22，一加 11 / `PHB110` / Android 16 / API 36 / 1440×3216）**：通过 `adb install -r` 安装 Debug APK，`adb reverse` 连接本机 Mock 模型（8787）与 Mock MCP（8788），完成了“配置模型 → 扫描能力并添加 MCP → 长按 AI 键 → 系统权限弹窗授权 → 6 秒带声音录制 → 多模态分析三选项 → 点选 MCP 工具执行 → 记忆记录 → 二次确认清空”的完整闭环。真机证据：首页显示 36 个传感器、6 个 AI 助手、11 个内置入口；能力扫描读取 498 个已安装包；MCP 连接后显示 3 个工具，Mock 日志记录 `initialize`、`tools/list` 两页分页与 `tools/call metro_gate`；Mock 模型收到 `2 messages / images=4 / audio=true / catalog=14`；结果页出现「地铁闸机前」与三张选项卡片，点选后显示「闸机已打开（进站），请通行」并写入记忆；记忆页记录场景、时间桶、真实 Geocoder 地址标签、网络、选项与执行结果；`run-as` 检查确认 `cache/captures` 已清空、`memory.json` 不含媒体与坐标、`aitw_secure.xml` 中 API Key 为密文且全目录搜不到明文；清空确认后记忆归零且 `memory.json` 被删除。截图保存在 `docs/screenshots/`。
- **真机补测异常分支（2026-12-22，同一设备）**：
  - **权限拒绝**：卸载重装 APK 重置运行时权限后，在采集说明页点「授权并开始」弹出系统权限面板并点「取消」；应用进入「还缺一个感官」页（`需要相机与麦克风权限`、`重新授权`/`去系统设置授权`/`返回`）；`dumpsys package` 确认四项权限均为 `granted=false`，应用未创建 `cache/captures` 与 `files/memory.json`，Mock 模型未收到任何请求。截图：`docs/screenshots/27_permission_dialog_before_deny.png`、`28_permission_denied.png`。（该机型 ColorOS 禁止 shell 执行 `pm grant`/`pm revoke`/`pm clear`，故权限只能经系统面板授予或以卸载重装重置。）
  - **模型音频降级重试**：以 `MOCK_REJECT_AUDIO=1` 启动 Mock 模型后走完整采集，Mock 日志先 `reject audio -> 400 (messages=2, images=4, audio=true)`，应用自动去掉音频重试成功（`chat: 2 messages, images=4, audio=false, catalog=11` / `catalog=14`），结果页显示提示 `模型端点不接受音频，已改用画面与传感器完成分析。`。截图：`docs/screenshots/22_audio_fallback_result.png`、`24_result_with_mcp.png`。
  - **MCP 调用失败**：以 `MOCK_FAIL_TOOL=metro_gate` 启动 Mock MCP 后点选「让出行助手打开闸机」，卡片显示 `执行失败` 与 `工具 metro_gate 返回业务错误：参数无效或目标拒绝执行`；Mock MCP 日志 `tools/call name=metro_gate args={"gate":"entry"}`、`tools/call metro_gate forced business failure (isError=true)`；`run-as` 读取 `files/memory.json` 确认 `execution.kind=mcp`、`success=false` 及同一错误信息。截图：`docs/screenshots/25_mcp_failure.png`。
- **真机补测独立声音分析模型（2026-12-22 晚，同一设备，新 APK）**：重装 APK（ColorOS「安装增强防护」与锁屏密码确认由用户本人完成）后配置主模型 `http://127.0.0.1:8787/v1` + `mock-multimodal`，声音分析 URL 填同地址（自动解析为 `…/v1/speech_to_text`）、Key 留空复用主模型 Key、模型名 `asr-1.0`，首页模型卡片显示 `声音分析 · asr-1.0 · http://127.0.0.1:8787/v1/speech_to_text`；拒绝「读取应用列表」后能力扫描只识别 1 个已安装包，手动添加 Mock MCP（3 工具）作为能力目录。三种情况全部通过：① **ASR 转写**——Mock 日志先记录 `/v1/speech_to_text model=asr-1.0 bytes=188216 wav=true -> text=请帮我进站，我要坐地铁赶早高峰。`，随后主聊天 `chat: 2 messages, images=4, audio=false, analysis=asr_transcript, catalog=3`，结果页显示 `语音已由语音分析模型（asr-1.0）转写为文字，随画面与传感器一起送给主模型。`；② **声音分析失败不回退**——以 `MOCK_ASR_FAIL=1` 启动 Mock 后日志 `/v1/speech_to_text forced failure -> 500`，主聊天 `audio=false, analysis=none`（未把 WAV 回退发给主模型），结果页显示 `声音分析模型调用失败（声音分析服务暂时不可用（HTTP 500）：mock speech analysis failure），本次只依据画面与传感器判断。`；③ **音频理解（环境声）**——声音分析 URL 改为 `…/v1/chat/completions`、模型名 `mock-omni`，Mock 日志 `audio understanding: plain-text description (messages=1, images=0) -> 环境声：持续的地铁铁轨摩擦声与报站提示音，夹杂人群嘈杂；…`，主聊天 `audio=false, analysis=audio_description`，结果页显示 `声音已由音频理解模型（mock-omni）分析为文字，随画面与传感器一起送给主模型。`。截图：`docs/screenshots/29_home_audio_model.png`、`30_asr_result.png`、`31_asr_failure_result.png`、`32_audio_model_config.png`、`33_audio_understanding_result.png`。（补测时修复了 Mock 的 multipart `model` 字段解析：OkHttp 的文本 part 会多带一行 `Content-Length`，原正则匹配不到；修复后日志正确打印 `model=asr-1.0`，`verify-mocks.mjs` 仍 35/35。）
- **真机补测调试模式、传感器中文与科普兜底（2026-12-25 凌晨，同一设备，新 APK，SHA-256 `A3BD75856CB80B002A043A29A166CB9102DD26D687E18ED97C1F65FDA1AC416B`）**：`adb install -r` 直接成功并保留原配置（主模型 `mock-multimodal`、声音分析 `asr-1.0`→`http://127.0.0.1:8787/v1/speech_to_text`、36 个传感器其中 16 个未知）。① **传感器中文**：卡片显示内置词典中文名与作用（加速度计/重力传感器/线性加速度传感器等），顶部提示 16 个未知；点击“让 AI 解释未知传感器（16 个）”，Mock 日志 `sensor explain: sensors=16 -> items=…`（如 `qti.sensor.lux_aod=环境光检测`、`android.sensor.device_orientation=设备朝向`、`free_fall=跌落检测`），页面显示“已缓存 16 个 AI 解释”，厂商卡片显示“环境光检测 + AI 解释胶囊 + qti.sensor.lux_aod”。② **调试页与自定义提示词**：模型页底部进入调试页，加入 `ZZZ` 保存后胶囊变“自定义”；采集分析成功后调试页记录“主模型分析/声音分析（转写）”等报文，界面检查确认展开主模型分析可见请求 `messages[0]` 为 `{"role":"system","content":"…用户主动长按 ZZZ 了“AI 键”…"}`（该屏未另存截图）、4 帧图片均脱敏为 `<base64 已省略 N 字符>`、响应含 `choices`（见 `39_debug_trace.png`）；点“恢复默认”后胶囊变“内置默认”，`run-as` 查 `shared_prefs/aitw_settings.xml` 确认 `customSystemPrompt` 为空串、`debugMode=true`、无 `ZZZ`。③ **科普兜底**：以 `MOCK_ANSWER_FALLBACK=1` 重启 Mock 后采集，结果页出现“观察与科普”卡（胶囊“无合适工具时的回答”、标题“此刻看到的事物”）与动态选项标题“没有匹配到合适的工具 · 点选只会把这一刻记入本地记忆”，三张卡片均为“只记下这一刻/本地兜底”，Mock 日志 `chat: … scene=地铁闸机前, options=(none), answer=此刻看到的事物`。④ **失败页调试入口**：以 `MOCK_EMPTY=1` 重启 Mock 后采集，Mock 日志 `empty content -> 200 (finish_reason=length)`，失败页显示“模型返回了空内容（finish_reason=length）”与响应摘要并提供“查看调试日志（请求/响应报文）”；点击进入调试页（最近报文 7 条），展开最新主模型分析记录可见响应报文 `"content":""`、`"finish_reason":"length"`、usage 全 0。截图：`docs/screenshots/34_sensors_chinese.png`、`35_sensor_ai_explain.png`、`36_sensor_ai_card.png`、`37_debug_screen.png`、`38_prompt_custom.png`、`39_debug_trace.png`、`40_answer_fallback.png`、`41_failure_page.png`、`42_failure_trace.png`。
- **真机补测首页改版（2026-12-27，同一设备，新 APK，SHA-256 `BF1529A35ED0EC75B4FF9173E9C352235BAA677BDE234D27F0B454CF4D450102`）**：`adb install -r` 直接 `Success` 并保留设备原配置（主模型 `DeepSeek-Flash`、模型 URL `https://api.minimax.cn/v1`、声音分析 `asr-1.0`、36 个传感器、29 条本地记忆）。① **已配置首页**：左侧实时绿色 0/1 数字瀑布上叠加 DeepSeek 民间二创鲸鱼娘透明立绘（底边渐隐），右侧暖金人手与水幕可辨，标题与隐私胶囊可读，触碰键下移到约 60% 屏高；四步就绪抽屉自动收起为“配置已就绪 · 四步就绪 + 展开”（`43_home_whale_drawer_collapsed.png`）。② **按住靠近动效**：在触碰键上 `input swipe` 长按约 650 ms 时截屏，鲸鱼娘明显放大变亮并靠向水幕与人手，中心显示“正在触碰”，说明变金色“触碰中 · 鲸鱼娘正从数字瀑布里游向你…”，外圈金色进度环出现；长按结束后进入录制页（“录制中 已录 2.4s / 6s”，`44_home_touching_approach.png`、`44b_home_after_longpress.png`）。③ **手动展开抽屉**：点击“展开”后变为“四步就绪 · READINESS / 收起”，页面自动滚动完整显示四张就绪卡片（模型 `已就绪 · DeepSeek-Flash`、感官 `检测到 36 个传感器`、能力 `0 个 MCP 工具 · 6 个 AI 助手`、记忆 `29 条本地记忆`）与脚注（`45_home_drawer_manual_expand.png`）。④ **未配置自动展开**：经 `run-as` 临时把 `aitw_settings.xml` 中 `apiUrl` 置空并重启，抽屉自动处于展开态并自动滚动显示四张卡片（金色圆点、“四步就绪 · READINESS / 收起”、模型 `未配置`、感官 `检测到 36 个传感器`、能力 `0 个 MCP 工具 · 6 个 AI 助手`、记忆 `29 条本地记忆`），长按提示变“模型尚未配置：长按会先带你完成配置”；验证后已写回原 XML 并重启，`run-as` 确认 `apiUrl=https://api.minimax.cn/v1` 恢复，重启后首页恢复“配置已就绪 · 四步就绪 / 展开”（`46_home_unconfigured_drawer_auto_expanded.png`）。
- **真机补测本轮改版（2026-12-27，同一设备，新 APK 24,085,455 字节、SHA-256 `781AE5956134A7D0912C1F8921511A36F4754FF444BA26E9E7B60025584A369E`）**：`adb install -r` 直接 `Success` 并保留设备原配置。① **静止首页**：深蓝背景、右侧暖金人手与水幕清晰，绿色只出现在 0/1 数字瀑布里，鲸鱼娘完全不可见，抽屉收起为“配置已就绪 · 四步就绪”（`47_home_rest.png`）。② **按住过程**：`input swipe` 长按，分别在约 400 / 750 / 1050 ms 截屏——400 ms 时鲸鱼娘已在左侧数字流里显形并带青色辉光与摆尾波动，750 ms 时明显放大并靠近水幕，1050 ms 时指尖落在水幕涟漪中心、与右侧人手隔水幕相触，触点有光带、暖金/青色光斑与椭圆涟漪（`48_home_hold_400ms.png`、`49_home_hold_750ms.png`、`50_home_hold_1050ms.png`）。③ **应用图标**：系统“应用详情”页显示同一角色的半身像图标，深蓝底、圆形自适应图标无方形接缝（`51_app_icon_settings.png`）。
- **真机补测采集页复用首页同一个触碰键（2026-12-28，同一设备，新 APK 24,323,578 字节、SHA-256 `1843CDE375F1B40FFBBDF8C84E7010E97E5014E192D13EB38332A41E9EE9A00A`，单测 20 类 165 例 0 失败）**：① **同一个键、同一位置**：首页收起态触碰键 bounds `[232,1528][1208,2504]`，长按延续进入采集页后半透明触碰键（content-desc “按住录制，松开结束”）bounds 仍为 `[232,1528][1208,2504]`；② **半透明覆盖预览**：采集页不再有底部独立录制按钮，同一个水幕触碰键以 `alpha = 0.72` 盖在相机预览上，待录制显示“01 / 触碰”、录制中显示“9.2s / 30s”“松开发送”与金色进度弧，说明文字移到键下方半透明底板，底部只剩“取消”与会话标签（`55_capture_ready.png`、`56_capture_recording.png`、`61_continuous_hold_recording.png`）；③ **连贯按住**：`DOWN 720 2016` 后 1.3s dump “录制中 / 已录 0.9s”、4.3s “已录 9.2s / 9.2s / 30s / 松开发送”，`UP` 后经本机 Mock 得到场景「地铁闸机前」86% 与三选项（`62_continuous_hold_analysis.png`）；④ **过短丢弃**：按住约 1.5s 即 `UP` 停在“待录制”并提示“这次太短了，至少按住 1 秒”（`58_capture_too_short.png`）；⑤ **待录制态手动按住同一个键**：`DOWN 720 2016` 按住约 2.6s → “录制中 / 已录 4.1s / 松开发送”，`UP` 后经 Mock 进入结果页。测后已恢复设备端点为 `https://api.minimax.cn/v1` 并 `run-as cat` 确认，Mock 与 `adb reverse` 已清理；说明：首次连贯按住验证未先切 Mock，向真实端点发出一次分析请求后立即 `force-stop` 中止。
- **真机未覆盖分支**：相机绑定失败/录制错误（非权限原因）等异常分支；真实第三方模型端点（本次为 Mock，包含 Mock 的转写与音频理解分支；真实 MiniMax ASR 与通义 Qwen-Omni 等未用真实 Key 调用）；MCP 自动发现候选的“添加并连接”（真机未发现带 MCP 声明的第三方应用，声明数为 0；手动添加已验证）；`?sse=1` 的 SSE 响应的真机路径（由 `McpHttpClientTest` 与 `verify-mocks.mjs` 覆盖）；内置 Android 应用/支付宝乘车码深链的点击执行（本次点选 MCP 选项）；非默认最长录制上限下的录制时长；强制停止后重启应用的持久化回读与 MCP 重连；真实第三方模型端点上的调试报文/自定义提示词/传感器解释/科普兜底（本轮传感器解释、兜底回答、空内容分别由 Mock 的元数据分支、`MOCK_ANSWER_FALLBACK=1`、`MOCK_EMPTY=1` 触发，真实大模型输出的质量未评估）；调试开关关闭时丢弃记录与 30 条上限淘汰（由 `DebugTraceStoreTest` 覆盖）未在真机压测；自定义提示词只验证 ASCII 短标记能进入请求；能力目录为空时的兜底成功路径（已移除拦截）由单测与 `verify-mocks.mjs` 覆盖，未在真机清空能力目录实测；首页改版只验证了截屏可见状态，数字瀑布连续帧流动、按住中途松手后鲸鱼娘退回、就绪状态逆转时抽屉自动重新展开以及 1.3 倍字体下抽屉展开未在真机单独复测；本轮长按结束后进入录制页已截图确认（`52_after_longpress.png`）。
- **构建环境备注**：构建机仍没有 Android Emulator / 系统镜像 / AVD 且未启用虚拟化，故未做模拟器验证与模拟器截图。
- **MCP 声明的 action 发现不完全**：由于公开 SDK 无法枚举组件全部 intent filter，扫描器对“任意见名含 mcp 的 action”只能靠少量探测 Intent（`mcp://probe`、`android.intent.action.MCP`、`mcp`）和 meta-data 命中；未被探测到但只在 intent filter 里写自定义 mcp action 的组件不会出现在候选中。用户仍可手动填写端点。
- **`QUERY_ALL_PACKAGES`**：用于扫描全部已安装应用与生成内置能力目录，属于侧载/原型取向；若上架应用商店需要重新评估并可能改为 `<queries>` 白名单，届时 AI 助手与 MCP 声明的扫描范围会变小。
- **深链脆弱性**：第三方应用的具体页面 URI 可能随版本失效；除支付宝乘车码外只承诺“启动目标应用”，URI 失败自动回退，界面与记忆中会标注结果。
- **内存中的 MCP 会话**：进程被系统回收后连接状态丢失，工具缓存仍保留，需要时重新连接。
- **清理策略**：采集缓存目录在应用启动时清理超过 24 小时的会话；离开结果页或开始新采集也会主动删除当前会话缓存。

## 11. 常用命令

```powershell
# 构建（含单测）并产出 artifacts/ai-is-touching-world-debug.apk
powershell -ExecutionPolicy Bypass -File scripts\build-android.ps1
powershell -ExecutionPolicy Bypass -File scripts\build-android.ps1 -SkipTests

# 手动指定工具链
powershell -ExecutionPolicy Bypass -File scripts\build-android.ps1 `
  -JdkHome 'F:\ai-touching-toolchains\jdk-17' `
  -AndroidHome 'F:\ai-touching-toolchains\android-sdk' `
  -GradleUserHome 'F:\ai-touching-toolchains\gradle-home'

# 仅运行测试 / 定向测试（在 android/ 下）
.\gradlew.bat :app:testDebugUnitTest --console=plain
.\gradlew.bat :app:testDebugUnitTest --tests "*Memory*" --tests "*OptionRanker*" --console=plain

# Mock 服务器与自检
node scripts\mock-model-server.mjs
node scripts\mock-mcp-server.mjs
node scripts\verify-mocks.mjs

# 规格校验
npx.cmd --yes @fission-ai/openspec@2.4.1 validate add-ai-senses-android-app --strict
```
