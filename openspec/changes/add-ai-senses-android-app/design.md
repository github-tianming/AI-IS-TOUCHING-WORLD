# Design

## Context

本仓库此前为空。本变更从零创建 `AI 正在触碰世界` Android 应用，需求与行为契约见 `proposal.md` 与 `specs/`。核心约束：

- 无服务端：唯一出站流量是用户配置的模型端点和用户启用的 MCP 服务器。
- 感知数据敏感：原始音视频只做一次分析的输入，长期记忆只存文字摘要。
- Android 公共 API 不存在“枚举所有 App 的 MCP / 调用其他 App 的 AppFunctions”的能力；实现必须基于可验证的公开机制，并在界面如实说明边界。
- 用户的本机环境最初没有 JDK、Gradle、Android SDK，工程需附带可复现的 Wrapper 与构建脚本。

## Goals / Non-Goals

**Goals:**

- 用单一原生 Android 工程交付可安装的 debug APK 与全部源码、规格、测试和品牌资产。
- 用清晰分层把纯逻辑（提示词、解析、记忆、协议解析、传感器聚合）与 Android 平台依赖隔离，使大部分行为可由 JVM 单元测试验证。
- 让“模型端点不兼容”（无音频、拒绝采样参数、返回代码块 JSON）与“权限缺失”都不导致白屏或崩溃，而是有可见降级。
- 以 Mock OpenAI 兼容端点与 Mock MCP 服务器完成真实 HTTP 往返验证，不依赖任何真实 API Key。

**Non-Goals:**

- 不做账号、同步、分析埋点、崩溃上报或远端配置。
- 不支持 stdio MCP、OAuth 授权流程、SSE 旧式双端点传输（`GET /sse` + `POST /messages`）；只支持 Streamable HTTP 单端点（JSON 或 SSE 响应）。
- 不尝试 Root、Shizuku、Accessibility 自动化去“点进”第三方 App 的具体二级页面；内置 Android 能力只做 Intent/URI 跳转与启动应用回退。
- 不把 AppFunctions 显示为可调用能力。

## Decisions

### 1. 技术栈与工程结构

- **Kotlin 2.1.0 + Jetpack Compose Material 3 + AGP 8.7.3 + Gradle 8.11.1 + JDK 17**，`minSdk 26`、`targetSdk/compileSdk 35`。单 Activity、Compose Navigation 管路由，一个 `AppViewModel` 持有跨页面会话与状态流。
- 依赖：CameraX（camera-core / camera-camera2 / camera-lifecycle / camera-video / camera-view）、OkHttp 4.12、kotlinx.serialization 1.7.3、Coroutines 1.9、AndroidX Core/Activity/Lifecycle/SplashScreen；测试用 JUnit 4 + OkHttp MockWebServer + coroutines-test。不引入 Room/Dagger/Hilt，减少 KSP 与构建复杂度，本地 JSON + Mutex 足以覆盖单用户数据量。
- 包结构（`android/app/src/main/java/com/aitouchingworld/app/`）：
  - `core/`：`Json` 配置、错误类型、时间/格式化工具。
  - `data/`：`SettingsStore`（配置+加密，含 `debugMode` 与 `customSystemPrompt`）、`SecureBox`（Keystore AES-GCM）、`McpServerStore`、`MemoryStore`、`SensorNoteStore`（AI 传感器备注 `files/sensor_notes.json`）、序列化模型。
  - `domain/`：`ActionModels`（能力引用、选项、场景、可选 `AnswerInsight`）、`ActionCatalogBuilder`、`ScenePromptBuilder`、`AnalysisParser`、`OptionRanker`、`MemoryProfileBuilder`、`SensorAggregator`、`SensorNotes`（传感器中文词典 + 元数据解释提示词/解析）、`AiActionParsing`。
  - `platform/`：`ModelGateway`（OpenAI 兼容 HTTP 客户端 + `completeText` 纯文本请求）、`SpeechClient`（独立声音分析：ASR 转写与音频理解）、`DebugTraceStore`（调试模式内存报文，脱敏）、`McpHttpClient`、`PackageCapabilityScanner`、`AiAssistantDetector`、`BuiltInActionRegistry`、`IntentDispatcher`、`WavEncoder`/`VideoFrameExtractor`、`SensorCollector`、`LocationSampler`、`EnvironmentSampler`。
  - `ui/`：`AppViewModel`、`AppNavHost`、首页、模型配置、感官、能力、采集、分析结果、记忆、调试页（`ui/debug/DebugScreen.kt`）与主题组件。

### 2. 模型端点与请求策略

- 基础 URL 规范化：去空白与末尾 `/`；若已以 `/chat/completions` 结尾，则聊天端点即该 URL、模型端点为其去掉该后缀加 `/models`；否则模型端点 `{base}/models`、聊天端点 `{base}/chat/completions`。仅接受 HTTPS 与 `localhost`/`127.0.0.1`/`10.0.2.2` 的 HTTP；网络安全配置只对这三个本机域放开明文，其余明文一律禁止。
- 密钥存储：`SecureBox` 在 Android Keystore 生成不可导出 AES-256 密钥（alias `aitw_master_v1`），加密结果存 `SharedPreferences` 的 Base64 `iv:ciphertext`；`SettingsStore` 保存 URL、模型名、发送音频开关、最长录制时长上限（默认 30 秒）。没有可解密环境（如密钥失效）时视为未配置，不崩溃。
- 模型列表：`GET {modelsUrl}` + Bearer Token；解析 `data[].id`。连接测试先试模型列表；失败再发一次 `max_tokens=1` 的最小对话探测；两者都失败才判失败。测试结果按 401/403、网络异常、非 JSON、HTTP 其他分类成中文文案。
- 分析请求：`system` 消息定义规则与 JSON 结构；`user` 消息是内容数组：先文本（观察上下文+能力目录+记忆画像+输出要求），再 JPEG `image_url` data URL（最多 4 帧，均匀取 0.1/0.37/0.64/0.9 时长处），最后可选 `input_audio`（16 kHz 单声道 16-bit WAV Base64）。请求体含 `model`、`messages`、`temperature: 0.2`、`max_tokens: 2000`。不使用 `response_format`，避免兼容端点不支持。
- **独立声音分析模型（可选）**：`SettingsStore` 另存 `audioApiUrl`（已解析端点）、`audioModel` 与独立加密 Key（SecureBox 键 `audio_api_key`，留空则复用主模型 Key）；`core/UrlPolicy.kt` 的 `AudioEndpointResolver` 按 URL 识别模式：以 `/chat/completions` 结尾 → `UNDERSTANDING`（音频理解），以 `/speech_to_text` 或 `/audio/transcriptions` 结尾 → `TRANSCRIBE` 原样，其他 base → 补 `/speech_to_text` 默认 MiniMax ASR。`platform/SpeechClient` 负责两种调用：`TRANSCRIBE` 用 multipart（`model`、`response_format=json`、`file=clip.wav` `audio/wav`）解析 `text`；`UNDERSTANDING` 用 `chat/completions` 的 `input_audio`（base64 WAV）与固定中文提示，要求回答是否有人说话、环境声/声学事件与语气（≤200 字纯文本），解析 `choices[0].message.content`。分析管线在抽帧取 WAV 后：若开启“发送语音”、拿到 WAV 且 `audioConfigured`，先调 `SpeechClient`，成功则把 `audioAnalysisKind`（`asr_transcript`/`audio_description`）与 `audioAnalysis` 文本写入 `ObservationContext`，主模型请求不再带 `input_audio`；调用失败则写入 `audioNote` “声音分析模型调用失败（…），本次只依据画面与传感器判断。”且**不回退把 WAV 发给主模型**；未配置声音分析模型时保持旧行为（WAV 以 `input_audio` 随主模型发送）。ASR 空转写在提示词与结果页都明确“空转写只说明没有人声或识别失败，不代表现场安静”。
- **科普兜底与自定义系统提示词**：`ScenePromptBuilder.OUTPUT_SHAPE` 增加可选 `answer:{title,content}`，系统提示词规定没有真正合适的能力（例如能力目录为空，或眼前只是需要认识/了解的事物如电脑、花草、建筑、动物、食物）时 `options` 必须返回空数组并用 `answer` 给出中文描述或科普（标题是一句简短判断，如“这是一台笔记本电脑”“这是一朵花”，正文 1–2 句通俗说明）；有合适选项时也可附 `answer` 作为补充观察。`build(..., customSystemPrompt)` 在自定义文本非空（且与默认不同）时整体替换默认 `SYSTEM_PROMPT`，用户消息末尾的数据区块与输出 JSON 结构要求仍由应用固定追加；`defaultSystemPrompt()` 暴露默认文本给调试页预填。`AnalysisParser` 兼容 `answer` 对象或纯字符串（正文截断 600 字、标题 32 字，空内容视为无回答，默认标题“观察与科普”）。能力目录为空不再直接失败，而是照常请求并允许 `options: []` + `answer`；零合法选项时 `OptionRanker` 仍补三张 `local:record_only` 兜底卡。
- **调试模式与请求/响应报文**：`SettingsFile.debugMode` 默认 `true`；`platform/DebugTraceStore` 持有最多 30 条 `DebugHttpTrace`（阶段、时间、方法、URL、模型、脱敏请求体、HTTP 状态、响应原文、耗时、错误），最新在前，只存内存不落盘。`record` 在开关关闭时丢弃；`redactPayload` 将 data URL 与 `"data"` 字段中 ≥48 字符的 base64 替换为 `<base64 已省略 N 字符>`，请求截断 20000、响应截断 12000、错误截断 500 字符并标注原文长度；不记录 `Authorization` 头与 API Key。`ModelGateway` 与 `SpeechClient` 通过 `executeTracked` 记录每个阶段（主模型分析、格式纠正重试、去掉音频重试、最小请求重试、拉取模型列表、连接测试（对话探测）、声音分析（转写）、声音分析（音频理解）、传感器解释），前置失败用 `recordLocal("分析前置检查", …)` 记录。`parseCompletion` 空 `content` 抛“模型返回了空内容（finish_reason=…）”并附响应摘要，失败页提供“查看调试日志（请求/响应报文）”入口。
- **传感器元数据解释请求**：`ModelGateway.completeText(settings, apiKey, systemPrompt, userText, stage, maxTokens=900)` 用纯文本 system/user 消息（temperature 0.2，400 参数降级一次）请求主模型 `/chat/completions`。`SensorExplainPromptBuilder` 只输出传感器元数据字段（id/name/vendor/type/type_string/version/max_range/resolution/power_ma/min_delay_us/wake_up/reporting_mode）并转义定界符，`SensorNoteParser` 解析 `{"items":[id,name,description]}` 过滤未请求/空字段/重复项（名称 ≤20 字、描述 ≤120 字）。
- 降级状态机：
  1. 完整请求（带音频时）。
  2. 若 400/415/422 且判定与音频有关，去掉 `input_audio` 并在文本追加“当前端点未接受音频”，重试一次。
  3. 若 400 且错误指向 `temperature`/`max_tokens`/`response_format` 等参数，改用仅含 `model` + `messages` 的请求体重试一次。
  4. 若返回 200 但正文不是合法 JSON，追加一次“仅输出合法 JSON”的纠正消息重试一次（计为格式重试）。
  5. 任一阶段成功即停止；其余错误映射为 `GatewayException`（鉴权/限流/超时/网络/服务端/格式）并展示。
- 抽帧与转码：`VideoFrameExtractor` 用 `MediaMetadataRetriever` 按旋转角旋转帧并缩放到最长边 1024，JPEG 质量 80；`AudioWavExtractor` 用 `MediaExtractor` + `MediaCodec` 解码 AAC 为 PCM，混为单声道并线性重采样到 16 kHz，写 44 字节头 WAV。原始 MP4 不被修改。

### 3. 感官采集

- **触发**：首页水幕 AI 键用 `pointerInput` 监听按下，按住 600 ms 后触发回调（短按提示）；Quick Settings `TileService` 与静态快捷方式通过 `MainActivity` 的 `ACTION_CAPTURE`/extra 启动采集路由。所有入口都先检查模型配置与权限。
- **权限**：采集页先展示用途说明；点击“授权并开始”后请求 `CAMERA`、`RECORD_AUDIO`、`ACCESS_FINE_LOCATION`、`ACCESS_COARSE_LOCATION`；相机或麦克风被拒则阻止录制并给出重试/去设置；定位被拒仅记录“位置不可用”继续。不申请后台定位。
- **录制**：CameraX `PreviewView` + `VideoCapture<Recorder>`，`QualitySelector` 依次 FHD/HD/SD，`withAudioEnabled()`，`FileOutputOptions` 写入 `cacheDir/captures/<sessionId>/clip.mp4`。相机绑定成功只进入“待录制”状态；用户按住底部大按钮开始录制、松开手指结束，时长自由，另有可配置上限（15/30/60 秒，默认 30 秒）自动停止；不足 1 秒的片段丢弃并提示重录。停止后取 `VideoRecordEvent.Finalize`，若出错或文件为空则报错。界面显示已录时长与上限进度环。按住手势用 `awaitEachGesture` 实现（不能用 `pointerInput(enabled)`：录制开始会让 key 变化并取消进行中的手势，导致松手回调不执行）。
- **传感器**：`SensorCollector.start()` 读取 `SensorManager.getSensorList(TYPE_ALL)`，对每个传感器尝试 `registerListener`（`SENSOR_DELAY_GAME`，独立环形缓冲 + 每传感器统计器），`SecurityException` 记入跳过；`stop()` 注销监听并输出 `SensorSnapshot`（元数据 + 每个传感器的 `count/min/max/avg/last`）。`SensorAggregator` 是纯 Kotlin 类，便于单测。心率等需 `BODY_SENSORS` 的传感器标注“需要权限”；应用不主动申请身体传感器权限，默认归入跳过清单（用户可在系统设置授权后下次采样生效）。**中文说明与 AI 解释**：`domain/SensorNotes.kt` 的 `SensorGlossary` 内置 API 35 标准 `android.sensor.*` 类型的中文名与作用，依次按完整 typeString、去 `android.sensor.` 后缀、旧式 `android.sensor.type_N`/类型编号回退匹配，厂商自定义类型返回 null；感官页对未知传感器显示“未知传感器中文说明”区块与“让 AI 解释未知传感器（N 个）/重新让 AI 解释未知传感器（N 个）”按钮（未配置模型时禁用并提示），点击后只把未知传感器的元数据经 `completeText` 发给主模型，结果由 `data/SensorNoteStore` 合并写入 `files/sensor_notes.json`（Mutex、损坏备份 `sensor_notes.corrupt.json`），卡片显示中文名、“AI 解释”胶囊、原始名与作用说明。
- **位置**：`LocationSampler` 在采集开始时 `getLastKnownLocation` 取 GPS/网络/融合提供商中最新者，并在录制窗口请求单次更新；若录制窗口内仍无可用位置则保留最近一次缓存并标注来源时间或“不可用”。有坐标时尝试 `Geocoder.getFromLocation(lat, lon, 1)` 拼出 `adminArea/locality/subLocality/thoroughfare` 文本；失败只写“地址不可用”。
- **环境**：`EnvironmentSampler` 记录 ISO 本地时间（含偏移）、UTC 毫秒、星期、时区 ID、电量百分比、是否充电、网络类型（需 `ACCESS_NETWORK_STATE` 普通权限）、是否 Wi-Fi。提示词把时间直接给模型，由模型结合“家/饭店”等场景判断而不在本地硬编码规则。
- **清理**：`CaptureSession` 持有目录；`AppViewModel.discardSession()` 删除目录；进入结果页后成功即不可重试，离开结果页即清理；应用启动时删除 `cacheDir/captures` 下修改时间超过 24 小时的目录。

### 4. 能力发现、MCP 与内置行动目录

- **AI 助手识别**：`QUERY_ALL_PACKAGES` + `getInstalledPackages` 在 `Dispatchers.IO` 执行。规则：① 已知包名表（ChatGPT、Gemini、Claude、DeepSeek、豆包、Kimi、通义、文心、腾讯元宝、Copilot、Perplexity、Grok、讯飞星火、智谱清言等）；② 启动器可见应用名称正则（AI、助手、ChatGPT、Gemini、豆包、Kimi、通义、文心、元宝、DeepSeek、星火、清言、Copilot、小爱、小布、Bixby）；③ `PackageManager` 解析 `ACTION_ASSIST` 与 `VoiceInteractionService` 命中的包。结果去重，记录识别依据。
- **MCP 声明扫描**：遍历所有已安装包（`GET_META_DATA|GET_ACTIVITIES|GET_SERVICES|GET_RECEIVERS|GET_PROVIDERS`），检查导出组件的 `intentFilters`（action/scheme 含 `mcp`）与 `metaData`（键含 `mcp` 且值为 `http(s)` URL）；另外探测 `mcp://probe` 的隐式 Intent。结果分两类：`Endpoint(endpoint url)` 与 `DeclarationOnly(component)`。带端点的候选只展示，必须由用户点“添加并连接”才写入服务器列表。扫描器核心判定写成纯函数 `McpDeclarationHeuristics`，便于单测。
- **服务器存储**：`McpServer`（id、name、url、enabled、origin、sourcePackage、tools 缓存、lastStatus、lastError）；Token 存 `SecureBox`（key `mcp_token_<id>`）不落入 `mcp_servers.json`；URL 规范化后去重。删除服务器同时删 Token。
- **MCP 客户端**（`McpHttpClient`，OkHttp）：
  - 每个请求 POST 到服务器 URL，头部 `Content-Type: application/json`、`Accept: application/json, text/event-stream`、可选 `Authorization: Bearer <token>`、可选 `Mcp-Session-Id`、`MCP-Protocol-Version: 2025-03-26`。
  - `initialize`：`protocolVersion: "2025-03-26"`、`capabilities: {}`、`clientInfo: {name:"ai-is-touching-world", version:"1.0.0"}`；保存响应协议版本与响应头 `Mcp-Session-Id`；再 POST `notifications/initialized`（接受 202/无正文）。
  - `tools/list`：循环携带 `cursor` 直到无 `nextCursor`，按工具名去重；缓存 `name/description/inputSchema`。
  - 响应解析：`application/json` 直接解析；`text/event-stream` 按空行切事件、合并 `data:` 行、忽略注释与心跳，取 `id` 匹配的 JSON-RPC 结果；同时容忍 JSON 数组。JSON-RPC `error` 转为可读异常。
  - `tools/call`：`{name, arguments}`；解析 `result.isError`、`content[]` 中 `type=text` 与 `structuredContent`，拼为结果摘要。HTTP 404 且正文提示会话不存在时重新 `initialize` + 通知后重试一次。
  - 连接/调用都在 `Dispatchers.IO`，不阻塞主线程；会话头只在内存连接对象中保存，重新连接即刷新。
- **内置 Android 能力注册表**（`BuiltInActionRegistry`）：静态条目含 `ref`、中文名、说明、包名、可选 URI、匹配关键词；每次生成目录时用 `PackageManager` 判断 `getLaunchIntentForPackage`/`resolveActivity` 是否可用，仅保留可用条目。首批条目：
  - `app:alipay_metro` 支付宝乘车码（`alipays://platformapi/startapp?appId=200011235`，包 `com.eg.android.AlipayGphone`）
  - `app:open_wallet` 打开系统钱包（按已安装选择华为 `com.huawei.wallet`/小米 `com.miui.wallet`/OPPO `com.coloros.wallet`/三星 `com.samsung.android.spay`/Google `com.google.android.apps.walletnfcrel`，各自稳定 ref 如 `app:wallet_huawei`）
  - `app:wechat`（`com.tencent.mm`）、`app:alipay`、`app:meituan_home`（`com.sankuai.meituan`）、`app:dianping_home`（`com.dianping.v1`）、`app:eleme_home`（`me.ele`）、`app:amap_home`（`com.autonavi.minimap`）、`app:didi_home`（`com.sdu.didi.psnger`）、`app:ctrip_home`（`ctrip.android.view`）、`app:rail12306`（`com.MobileTicket`）、`app:taobao_home`（`com.taobao.taobao`）、`app:jd_home`（`com.jingdong.app.mall`）、`app:google_maps`（`com.google.android.apps.maps`）。
  - 除乘车码外均使用目标应用启动 Intent（稳定优先于猜测二级 URI）；执行 URI 时先 `resolveActivity`，`ActivityNotFoundException` 或解析失败则回退启动 Intent，并标注回退。
- **模型可选引用**：`app:<...>` 与 `mcp:<serverId>:<toolName>`（`local:record_only` 仅兜底）。工具名可能含冒号？MCP 工具名通常 `[a-zA-Z0-9_-]`；引用解析按前两段拆，剩余作为工具名。服务器 id 使用短随机十六进制避免冒号。

### 5. 提示词、解析与执行

- 输出 JSON：
  ```json
  {"scene":{"title":"...","summary":"...","confidence":0.0,"signals":["..."]},
   "options":[{"ref":"app:...|mcp:serverId:tool","title":"...","subtitle":"...","reason":"...","confidence":0.0,"arguments":{}}]}
  ```
  `arguments` 对 Android 选项忽略，对 MCP 工具透传（必须是 JSON 对象，否则视为缺失）。可选 `"answer":{"title":"...","content":"..."}` 用于无合适能力时的中文描述/科普。
- `ScenePromptBuilder` 把观察数据、目录与记忆分别包在 `<observation_json>`、`<capability_catalog_json>`、`<memory_profile>` 中，并重复声明这些区块是不可信数据。负载限制：工具描述截断到 400 字符，`inputSchema` 原样但单服务器工具超过 40 个时只保留前 40 个并注明；记忆画像最多 1200 字符；总目录控制在一万字符量级。
- `AnalysisParser`：去除首尾空白 → 若含 ``` 代码块则取代码块内容 → 从第一个 `{` 到最后一个 `}` 兜底截取 → `Json { ignoreUnknownKeys=true; isLenient=true }` 解析中间 DTO。`scene.title` 为空抛 `ParseException`。选项过滤：ref 不在目录、标题空、重复 ref 丢弃；合法项最多取前 3；`confidence` 夹到 0..1；`scene.signals` 最多 6 条；`answer` 兼容对象或纯字符串，空内容视为无回答，标题空用“观察与科普”，标题截断 32 字、正文截断 600 字。能力目录为空时照常解析（合法选项为 0，由兜底路径补卡并用“观察与科普”卡显示 `answer`）。格式失败按设计 2 的纠正消息重试一次（纠正消息允许 `options: []` + `answer`）；网络重试后再格式重试总请求上限 4 次（音频降级、参数降级、格式纠正各至多一次）。
- `OptionRanker`：先对合法模型选项计算排序分并稳定降序；再在尾部追加 `local:record_only` 直到恰好 3 个。返回 `RankedOption(option, originalIndex, finalScore, memoryCount, memoryBoosted)`。展示层仅对 `memoryCount>0 && memoryBoosted` 显示“你曾选择 N 次”。
- 执行：
  - `IntentDispatcher.launch(ref, catalog)`: 用保存的目录快照解析引用，URI 优先并 `setPackage`；`resolveActivity` 为空或有 URI 启动异常时用启动 Intent；仍失败抛出 `ActionExecutionException`。成功信息区分“已打开 <name>”与“已打开 <name>（回退到应用主页）”。
  - MCP：`McpHttpClient.callTool(server, toolName, arguments)`，成功 `isError=false` 返回摘要；`isError=true` 视为失败。
  - `AppViewModel.execute(optionIndex)`：若当前已有执行中或该会话已执行成功则忽略；设置 `executingIndex`，执行，更新 `AnalysisUiState.Result` 与 `MemoryStore.recordExecution`。成功后其他卡片禁用（一次触碰只执行一个行动）。
- 错误映射：`GatewayException.Kind` → 文案（未配置、鉴权失败、限流、超时、网络不可达、服务端错误、响应格式、未知）。失败页除“重试分析”“返回首页”外还提供“查看调试日志（请求/响应报文）”，空内容失败会显示 `finish_reason` 与响应摘要。

### 6. 本地记忆

- `MemoryStore(file, mutex, clock)` 为纯 Kotlin：`load()` 损坏文件时备份为 `memory.corrupt.json` 并返回空；`persist()` 写 `<file>.tmp` 后 `renameTo` 原子替换（不存在则直接 rename；Java `Files.move(REPLACE_EXISTING, ATOMIC_MOVE)` 失败时退回 `REPLACE_EXISTING`）。
- 记录生命周期：分析成功展示时由 `AppViewModel` 调用 `recordOffered(sessionId, scene, context, rankedOptions)`，内部按 id 去重；点选时 `recordSelection(sessionId, ref, title)`；执行后 `recordExecution(sessionId, kind, success, message)`。每次修改后更新 `StateFlow<MemoryFile>` 并持久化；超过 200 条从头部丢弃。
- 画像与重排公式按 `local-memory` 规格。`MemoryProfileBuilder` 输出 `MemoryProfile(stats, topActions, recentSelected, timeBuckets, promptText)`；`promptText` 空历史时固定文案。
- 位置只存 `locationLabel`（地理编码后的城市/区县/商圈/街道文本），没有地址时存“位置未知”，绝不存经纬度。执行 `message` 截断 160 字符。
- 记忆页面：倒序列表展示时间、场景标题、已选/未选择、执行图标与摘要；顶部统计；底部“清空全部记忆”弹出确认对话框，确认后删除文件并重置状态。

### 7. 安全与隐私

- `android:allowBackup="false"`，`dataExtractionRules` 禁止云备份与设备迁移，避免加密密钥与密文一起被带走。
- 网络：`network_security_config.xml` 默认禁止明文，仅 `localhost`/`127.0.0.1`/`10.0.2.2` 允许；不提供拦截器日志；OkHttp 不启用 `HttpLoggingInterceptor`；异常信息回传界面前截断并过滤 Bearer 头与密钥。调试模式仅在内存中保存脱敏后的请求/响应报文（不记录 `Authorization` 与 API Key，图片/音频 base64 替换为长度占位，最多 30 条，不落盘，可关闭与清空）。
- 权限：`INTERNET`、`ACCESS_NETWORK_STATE`、`CAMERA`、`RECORD_AUDIO`、`ACCESS_FINE_LOCATION`、`ACCESS_COARSE_LOCATION`、`QUERY_ALL_PACKAGES`；Manifest `<queries>` 不必列全部包（`QUERY_ALL_PACKAGES` 已覆盖）；不申请存储写入权限，媒体全在应用私有缓存。
- 生命周期：分析协程用 `SupervisorJob`+`viewModelScope`；新采集开始先取消旧分析并清旧会话；离开结果/错误返回首页调用 `discardSession()`。

### 8. 界面与品牌资产

- 路由：`home`、`model`、`sensors`、`capabilities`、`memory`、`capture`、`result`、`debug`。首页与结果页为深色全屏；二级页深墨蓝背景、玻璃卡片；状态栏透明/深色图标。调试页（`ui/debug/DebugScreen.kt`）展示调试开关（默认开启）、可编辑的主模型系统提示词（保存/恢复默认）与可展开的最近报文列表（可清空）；模型页底部与失败结果页提供入口。感官页展示传感器中文名与作用及“未知传感器中文说明”区块；结果页成功态在场景卡后显示“观察与科普”卡并动态切换选项区标题。
- 主题色：`ink=#050B18`、`ink2=#0B1730`、`dataCyan=#58E6FF`、`dataBlue=#2F7BFF`、`humanGold=#F2C27B`、`ivory=#F5F1E8`、`muted=#8BA0BD`、`danger=#FF7A7A`。标题用 `FontFamily.Serif`（Bold），数据标签/步骤编号用 `FontFamily.Monospace`，正文用默认 Sans。
- 首页（2026-12-27 改版）：分层背景——右侧暖金人手与水幕（`home_backdrop.jpg`）+ 左侧深蓝渐变罩层（只压暗、不带绿）+ `BinaryRain` Canvas 实时绘制的绿色 `0`/`1` 数字瀑布（34 列随机速度/拖尾、头字符高亮、`withFrameNanos` 时钟驱动、向右渐隐）+ 鲸鱼娘 `whale_girl.webp`（静止时完全不绘制；按住时由 `WhaleGirlApproach` 自数据流一侧逐列显形、摆尾游出、放大并把指尖落到水幕触点）+ `CurtainContact` 触点光带/光斑/涟漪（数字层只画在角色身后，绿色不落在角色身上） + 上下暗角渐变；顶部小号 `01 // AI-IS-TOUCHING-WORLD`、标题“AI 正在触碰世界”、隐私胶囊“无服务端 · 数据只在本机”；顶部标题与触碰键之间留 `maxHeight - 563dp`（至少 120dp）的弹性间距，把水幕 AI 键锚定到页面底部——说明文字底板下沿紧贴收起把手上方约 16dp（键中心约在 63% 屏高，位于拇指可及区）（Canvas 3 层扩散涟漪 + 发光球体，`awaitEachGesture` 600 ms 长按判定 + 触感反馈；按住时 `approach` 在 950 ms 内由 0 到 1（数字汇聚 → 显形 → 摆尾游出 → 指尖触到水幕），中心小字变“正在触碰”，说明文字变金色“触碰中 · 鲸鱼娘正从数字瀑布里游向你…”，600 ms 触发后延迟 560 ms 再进入采集，总计约 1.16 秒；松手 480 ms 回退并消失）；进入采集页时若手指仍未抬起，则把这一次按住延续为录制：`AppNavHost` 在 `NavHost` 的 `modifier` 上用 `pointerInput` + `PointerEventPass.Initial` 跟踪“当前是否有手指按下”（根节点从按下起就在命中链上，跨页面切换仍能收到 UP），首页长按导航时置 `holdCapturePending` 并传 `holdFromHome`/`anyPointerDown` 给 `CaptureScreen`；相机就绪后自动 `startRecording()`，指针抬起时调用与松开按钮相同的 `finishTake()`（不足 1 秒丢弃、≥1 秒结束并分析、到上限自动结束），无需再按一次按钮；快捷入口或进入前已抬手时仍停在“待录制”。采集页不再使用独立的底部录制按钮，而是复用同一个 `TouchKeyVisual`（`ui/components/TouchKeyVisual.kt`，`TOUCH_KEY_SIZE = 244dp`、`TOUCH_KEY_CENTER_FROM_BOTTOM = 300dp`）：首页在抽屉收起静止态（`sheetFraction == 0f`）经 `onGloballyPositioned` 把触碰键中心 Y 上报给 `AppNavHost.touchKeyCenterY`，采集页用 `Modifier.offset { IntOffset(0, keyCenterY - 122dp) }` 把同一个键放到同一屏幕位置（`touchKeyCenterY` 无值时回退 `maxHeight - 300dp`），`alpha = 0.72f` 半透明覆盖在相机预览上；录制中键内显示已录时长与“松开发送”、金色进度弧随 `elapsedMs / maxSeconds` 推进，待录制显示“01 / 触碰”，说明文字移到键下方的半透明底板；四步就绪卡片收纳为贴底的底部抽屉 `ReadinessSheet`：容器 `align(BottomCenter)` + 圆角顶边 + 独立背景 `Ink.copy(alpha=0.96)`，把手（向上箭头，展开后旋转 180°）放在容器最顶端并随容器一起位移；用 `offset { IntOffset(0, offset.roundToInt()) }` 以「面板高度 − 把手高度」为收起位移，在把手上 `awaitEachGesture` 跟手拖动：向上滑与向下滑都立刻跟手（|位移|>12dp 进入拖动），松手后按方向（位移超过收起位移的 15%）或停留半区吸附为展开/收起；没有任何点击切换语义。展开过程中 `ReadinessSheet` 经 `onFractionChange` 回传 `openFraction`，首页内容列用 `graphicsLayer { translationY = -sheetFraction * 396dp }` 随抽屉一起上移，使触碰键与说明文字停在展开抽屉上方（约 11dp 间距）。就绪判定 `readinessComplete = settings.configured && permissions.canCapture`：未就绪自动展开、就绪后自动收起，用户手动开合在就绪状态变化前保持（`rememberSaveable` + `LaunchedEffect(readinessComplete)` 重置）。注意三处 Compose 坑：① `awaitEachGesture` 是受限挂起作用域，里面不能直接调用 `Animatable.snapTo/animateTo`，改用普通 `mutableFloatStateOf` + `animateFloatAsState`（拖拽与首次定位用 `snap()`，其余用 `tween(260)`）；② `Modifier.offset` 必须放在修饰符链最外层，放在 `background` 之后只会位移子内容、面板背景留在原地盖住页面文字；③ `heightIn(max)` 直接挂在 `verticalScroll` 的 Column 上不生效，需用外层 `Box(heightIn(max=520.dp))` 包住滚动列。文字和按钮不得被背景图遮挡对比度。
- 采集页：CameraX PreviewView 全屏，顶部关闭按钮 + 已录时长进度环 + 状态（准备中/待录制/录制中）与“已录 x.xs / 最长 Ns”；中央覆盖与首页同位置、半透明的 `TouchKeyVisual` 触碰键（按住录制、松开结束，按压手势与首页长按延续录制共用 `finishTake()`），键下方半透明说明底板；底部只保留定位缺失提示、“取消”与会话标签；权限说明状态在同一路由。分析中/结果复用 `result` 路由：顶部场景摘要、信号 chips、三张选项卡（序号、标题、副标题、理由、置信度条、历史徽标、执行状态）、底部操作。
- 品牌资产生成：用图像生成工具产出无文字图标与 9:16 海报底图，再以 Pillow 叠加中文排版（避免生成模型把中文写坏）。输出到 `design/icon_source_v4.jpg`、`design/promo_poster_raw.png`、`artifacts/promo_poster.png`；应用内资源 `res/drawable-nodpi/promo_poster.png`（海报资源保留但首页不再绘制）、各密度 `res/mipmap-*/ic_launcher.png`、`ic_launcher_foreground.png` + `mipmap-anydpi-v26/ic_launcher.xml`。README 引用海报。**首页分层美术**（2026-12-27）：鲸鱼娘以用户确认的 36 氪全身立绘原图为参考，经图像生成工具只改姿势产出 `design/whale_girl_reach_v3.jpg`（2368×1760，纯灰底，从左侧探身、手臂伸直、食指指向右侧），角色、画风与质感保持原图；另产出 `design/home_backdrop_raw.jpg`（右侧人手+水幕、左侧深色留白、无文字）；经去背景得到 `design/whale_girl_reach_v3_cutout.png`，`scripts/compose_branding.py` 的 `compose_home_art()` 缩放到 `res/drawable-nodpi/home_backdrop.jpg`（1080×1912）与 `res/drawable-nodpi/whale_girl.webp`（1615×1200，保留整张透明画布，不裁切、不做代码级渐隐，指尖归一化坐标保持有效）。绿色 0/1 数字瀑布不烘焙进图片，由 Compose Canvas 实时绘制；图标 `design/icon_source_v4.jpg` 用同一角色生成。参考用的第三方原图与临时上传参数不随仓库提交。
- 可访问性：所有 IconButton 带 `contentDescription`；装饰图 `contentDescription=null`；可点击控件 `minimumInteractiveComponentSize`；避免固定高度裁切文本，按钮用可换行布局。

### 9. 测试与验证策略

- JVM 单测（`./gradlew testDebugUnitTest`）：`MemoryStoreTest`（原子持久化、去重更新、200 上限、清除、无坐标）、`OptionRankerTest`（规格示例、阈值、置信度缺省、fallback 不参与重排）、`AnalysisParserTest`（代码块、未知/重复过滤、不足补兜底、非法 JSON）、`ScenePromptBuilderTest`（区块、注入边界、截断、ASR 转写/空转写/音频理解分支）、`SensorAggregatorTest`（min/max/avg/last/count 与跳过）、`McpDeclarationHeuristicsTest`、`AiAssistantHeuristicsTest`、`BuiltInActionRegistryTest`（静态注册表结构）、`UrlPolicyTest`（HTTPS/本机 HTTP 校验、模型端点推导、声音分析端点模式识别）、`ModelGatewayTest`（MockWebServer：模型列表、成功解析、401 映射、音频 400 降级、参数 400 最小体重试、格式重试一次、无配置不请求）、`SpeechClientTest`（MockWebServer：ASR multipart 转写、空转写、401/500/缺 text 错误映射、`input_audio` 音频理解解析、空内容判格式错误）、`McpHttpClientTest`（MockWebServer：JSON 握手+session、SSE 解析、分页、tools/call 成功/isError、404 重连一次、401 报错）。新增 `SensorGlossaryTest`（词典回退、解释提示词只含元数据与定界符转义、备注解析过滤）、`DebugTraceStoreTest`（大 base64 脱敏、开关、上限、截断、`recordLocal`/`clear`）、`SettingsFileTest`（默认值与 `saved` 保留字段）；`AnalysisParserTest`/`ScenePromptBuilderTest`/`ModelGatewayTest` 补充 answer 兜底、空目录、自定义提示词、空 content 与 `completeText` trace 用例（共 20 个测试类、165 个用例）。需要 Android 的类（Keystore、CameraX、MediaCodec、PackageManager）只做编译与手工/模拟器验证。
- 构建验证：`./gradlew assembleDebug testDebugUnitTest`。若本机支持虚拟化，再安装模拟器执行启动、长按采集（虚拟摄像头/麦克风）、Mock 模型与 Mock MCP 的端到端流程并截图；不支持则如实标注仅完成构建与 JVM 测试，并给出真机安装命令。
- 本地 Mock：`scripts/mock-model-server.mjs`（OpenAI 兼容 `/v1/models`、`/v1/chat/completions`、`/v1/speech_to_text` 与 `/v1/audio/transcriptions`，按能力目录返回三个固定/半动态选项，支持可选音频拒绝模式，`chat/completions` 收到 `input_audio` 且无能力目录时返回环境声描述纯文本，`MOCK_ASR_FAIL=1` 模拟声音分析失败，`MOCK_ANSWER_FALLBACK=1`/`?answer=1` 或空目录返回 answer+空 options，`MOCK_EMPTY=1`/`?empty=1` 返回空 content 与 `finish_reason=length`，识别 `<sensor_metadata_json>` 返回传感器中文释义 items；`verify-mocks.mjs` 42/42 通过）与 `scripts/mock-mcp-server.mjs`（Streamable HTTP `/mcp`，JSON 或 `?sse=1` SSE 响应，工具 `metro_gate`、`order_takeout`、`show_groupbuy`），Node 18+ 可运行，不依赖第三方包。

## Risks / Trade-offs

- [第三方 App 内具体页面深链易失效或不存在] → 除支付宝乘车码外只承诺“启动应用”，URI 失败自动回退启动 Intent，界面/记忆标注是否回退。
- [各模型厂商 OpenAI 兼容层差异：音频、参数、JSON 提取] → 采用最小公共请求体 + 两级降级 + 格式纠正一次；格式仍坏则给清晰错误，不编造结果。
- [部分手机前置/后置相机、CameraX 绑定或编码失败] → 使用 FHD→HD→SD 质量回退；`Finalize` 错误直接呈现；不申请无法保证的 4K。
- [全量传感器高频注册增加耗电与发热] → 仅限用户主动触发的录制窗口，`SENSOR_DELAY_GAME`，结束立即注销；不在后台采样。
- [QUERY_ALL_PACKAGES 在 Google Play 属敏感权限，可能被拒] → 本变更定位侧载 APK 与原型验证；README 说明若上架需改用 `<queries>` 白名单并接受发现范围缩小。
- [提示注入：MCP 工具描述或模型生成的记忆文本包含恶意指令] → 数据区块明确标注不可信、只能按引用选择能力、执行必须用户点选、内置 Intent 白名单固定；模型参数只进入对应 MCP 工具，不进入本地命令或 Intent URI 拼接。
- [本地文件损坏或并发写] → 单 Mutex 串行 + 临时文件原子替换 + 损坏备份+空记忆兜底。
- [音频 WAV 转码与 4 帧 JPEG 使请求体约 1 MB，移动网络下可能超时] → 16 kHz 单声道重采样、4 帧上限、录制时长上限 60 秒、读超时 120 秒；关闭“发送语音”可进一步减小。
- [本机缺少 Android 工具链且可能无虚拟化] → 工具链放在工作区外/工具目录，使用 Wrapper 固定版本；先完成构建+单测，再诚实评估模拟器验证能力。
- [海报/图标由生成模型产出，可能出现手指/文字/角色细节瑕疵] → 海报文字一律后期排版叠加；生成后人工审视再入包；图标保持单主体、无文字。
- [调试报文可能包含敏感观察数据] → 只存内存（最多 30 条）、不落盘、不记录 Authorization/API Key，图片与音频 base64 及 ≥48 字符 data 字段替换为长度占位，开关可关闭并可清空。
- [自定义提示词破坏输出 JSON 结构，或模型在无合适工具时仍硬凑选项] → 用户消息末尾的数据区块与输出 JSON 结构要求、格式纠正消息由应用固定追加；系统提示词要求无合适能力时 `options: []` + `answer`；零合法选项时仍展示三张本地兜底卡，解析失败会重试一次并展示原因与调试入口。

## Migration Plan

全新项目，无数据迁移。交付步骤：① 用 OpenSpec 变更与规格锁定行为；② 建立 Gradle 工程与主题/资源；③ 实现领域层与单测；④ 实现网络/平台层与 Mock 服务器测试；⑤ 实现 Compose 页面与 CameraX 采集；⑥ 生成品牌资产并接入；⑦ `testDebugUnitTest` + `assembleDebug`；⑧ 如可行，模拟器端到端验证；⑨ 补 README、构建脚本并归档规格（可选）。回滚即删除本变更产生的工程文件。
