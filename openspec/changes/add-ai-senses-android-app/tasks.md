# Tasks

## 1. 工程与构建骨架

- [x] 1.1 在 `android/` 创建 Gradle 工程（`settings.gradle.kts`、根与 app 的 `build.gradle.kts`、`gradle.properties`、Gradle Wrapper 8.11.1、`local.properties` 由脚本生成不入库），配置 Kotlin 2.1.0、AGP 8.7.3、Compose Material 3、CameraX、OkHttp、kotlinx.serialization 与测试依赖；验证：用便携 JDK 17 执行 `gradlew.bat :app:assembleDebug` 生成 APK。
- [x] 1.2 创建 `AndroidManifest.xml`、`network_security_config.xml`、`backup_rules.xml`/`data_extraction_rules.xml`、`res/values/{strings,themes,colors}.xml`、自适应图标占位与 `MainActivity` 主题骨架；验证：`assembleDebug` 成功且 `aapt2 dump badging` 显示包名 `com.aitouchingworld.app`、`minSdk 26`、`targetSdk 35` 与所需权限。
- [x] 1.3 编写根目录 `.gitignore` 与 `scripts/build-android.ps1`（自动定位/接受 `JDK_HOME`、`ANDROID_HOME`、设置 `local.properties` 并构建复制 APK 到 `artifacts/`）；验证：脚本从干净命令行运行返回 0 并产出 `artifacts/ai-is-touching-world-debug.apk`。

## 2. 领域模型与本地记忆

- [x] 2.1 实现 `domain/ActionModels.kt` 与 `data/MemoryModels.kt`：能力引用、目录条目、场景判断、模型选项、排序选项、记忆记录、执行记录、记忆文件；验证：随 `:app:testDebugUnitTest` 编译并通过后续序列化用例。
- [x] 2.2 实现 `data/MemoryStore.kt`（Mutex、临时文件原子替换失败回退、损坏文件备份为空、200 条上限、`recordOffered` 按会话去重、`recordSelection`、`recordExecution`、`clear`）；验证：`MemoryStoreTest` 覆盖重启保留、同会话不重复、选择与结果更新同一记录、201 条淘汰、清除、文件不含经纬度与媒体字段。
- [x] 2.3 实现 `domain/MemoryProfileBuilder.kt` 与 `domain/OptionRanker.kt`（统计 offered/selected、画像 ≤1200 字、公式 `(selected+1)/(offered+2)*2-1`、展示次数 <2 不加分、`0.3×偏好分`、稳定排序、兜底项追加且不参与重排、历史徽标条件）；验证：`MemoryProfileBuilderTest` 与 `OptionRankerTest` 覆盖空画像、摘要、规格示例 `B,A,C → A,B,C`、不足 2 次不重排、集合不变、不足 3 项补 `local:record_only`。
- [x] 2.4 为记忆与重排行为补充 `docs/architecture.md` 对应小节与测试说明；验证：文档中命令 `gradlew.bat :app:testDebugUnitTest --tests "*Memory*" --tests "*OptionRanker*"` 实际可运行通过。

## 3. 感知聚合、提示词与解析

- [x] 3.1 实现 `domain/SensorAggregator.kt`（按传感器类型聚合 count/min/max/avg/last，记录跳过列表，输出可序列化摘要与精简提示词文本）；验证：`SensorAggregatorTest` 覆盖多轴 min/max/avg、单样本、空传感器、跳过清单。
- [x] 3.2 实现 `domain/ScenePromptBuilder.kt` 与输出 DTO（system 规则、`<observation_json>`/`<capability_catalog_json>`/`<memory_profile>` 区块、目录/描述/工具数量与长度截断、音频关闭说明、能力引用目录与 JSON 结构）；验证：`ScenePromptBuilderTest` 断言区块存在、注入文本只在数据区块、超过 40 个工具截断、记忆 ≤1200 字、无目录引用不出现在提示词。
- [x] 3.3 实现 `domain/AnalysisParser.kt`（去代码块/首尾对象提取、宽松 JSON 解析、scene 校验、未知/重复/无标题选项过滤、置信度夹取、signals 去重截断、返回过滤结果供补兜底）；验证：`AnalysisParserTest` 覆盖纯 JSON、```json 代码块、前后说明文字、非法 JSON、缺 scene、未知/重复引用过滤、arguments 非对象置空、confidence 越界。
- [x] 3.4 实现 `domain/AiAssistantHeuristics.kt` 与 `domain/McpDeclarationHeuristics.kt` 纯规则（已知包名、名称关键词、默认助手角色依据；导出组件的 action/scheme/meta-data 判定与端点提取、仅声明分类）；验证：对应 JVM 测试覆盖已知包名、中文名称关键词、非 AI 应用不命中、`mcp.endpoint` 提取、`mcp://` 仅声明、大小写不敏感、非导出组件忽略。

## 4. 模型网关与本地配置

- [x] 4.1 实现 `platform/SecureBox.kt`（Android Keystore AES-GCM 加密/解密/删除）与 `data/SettingsStore.kt`（URL 校验与规范化、模型名、发送音频开关、采集秒数、模型列表缓存、加密 Key 存取、配置就绪状态）；验证：`:app:compileDebugKotlin` 通过；URL/端点纯逻辑由 `core/UrlPolicyTest` 覆盖（原名 `SettingsStoreUrlTest`）；真机演练中完成模型配置保存、加密存储与请求携带密钥（`run-as` 确认 `aitw_secure.xml` 仅存密文、全目录无明文 `sk-mock`），见 9.3。
- [x] 4.2 实现 `platform/ModelGateway.kt`（OkHttp + 协程取消、Bearer 鉴权、`fetchModels`、`testConnection`、`analyze` 构造帧+音频+文本请求、401/403/超时/网络/HTTP 错误映射、音频 400 降级、参数 400 最小体重试、格式纠正一次）；验证：`ModelGatewayTest` 用 MockWebServer 断言请求体、重试次数上限、401 不降级、无配置不请求。
- [x] 4.3 实现 `platform/MediaConverters.kt` 中的 `VideoFrameExtractor` 与 `AudioWavExtractor`（4 帧抽取/旋转/缩放/JPEG、AAC→PCM→单声道 16 kHz WAV）；验证：`:app:compileDebugKotlin` 通过，`WavHeaderTest` 验证纯 PCM 重采样/混音函数产出的 WAV 头与长度正确；真机演练中 6 秒录制后成功抽取 4 帧并附带音频发送给模型（Mock 模型日志 `images=4, audio=true`），见 9.3。
- [x] 4.4 编写 `scripts/mock-model-server.mjs`（`/v1/models`、`/v1/chat/completions`、按能力目录返回三个选项、支持 `?reject_audio=1` 与 `?malformed=1` 场景）及使用说明；验证：用 Node 18+ 启动后 `curl` 模型列表与聊天请求得到预期 JSON，`node --check` 通过（另由 `scripts/verify-mocks.mjs` 覆盖）。
- [x] 4.5 实现独立声音分析模型配置：`data/SettingsStore.kt` 新增 `audioApiUrl`/`audioModel`、独立加密 Key（`audio_api_key`）与 `audioConfigured`；`core/AudioEndpointResolver`（在 `core/UrlPolicy.kt`）按 URL 识别 `TRANSCRIBE`（`/speech_to_text`、`/audio/transcriptions` 或 base 补 `/speech_to_text`）与 `UNDERSTANDING`（`/chat/completions`）；`ModelConfigScreen` 新增「声音分析模型（可选）」区块（URL、可选 Key、模型名、清除声音分析密钥）与更新后的隐私说明，`HomeScreen` 模型卡片展示声音分析配置；验证：`:app:testDebugUnitTest` 通过，`UrlPolicyTest` 覆盖 3 种 URL 识别分支；真机验证见 9.5。
- [x] 4.6 实现 `platform/SpeechClient.kt`（ASR multipart 转写 `model`/`response_format=json`/`file=clip.wav` 与 `chat/completions` + `input_audio` 音频理解两种调用、错误映射 `GatewayErrorKind`）与 `AppViewModel` 前置阶段：先调用声音分析模型，成功则把 `audioAnalysisKind`/`audioAnalysis` 随 4 帧画面与传感器发给主模型且主模型请求不再带 `input_audio`；失败则不回退发送 WAV 并提示原因；未配置时保持旧行为；`ScenePromptBuilder` 按 `asr_transcript`/空转写/`audio_description` 分支生成说明；验证：`SpeechClientTest`（7 用例）与 `ScenePromptBuilderTest` 新增分支用例通过；真机验证见 9.5。
- [x] 4.7 扩展 Mock 与回归：`scripts/mock-model-server.mjs` 新增 `POST /v1/speech_to_text` 与 `/v1/audio/transcriptions`（校验 Bearer 与 WAV 头、`MOCK_ASR_FAIL=1` 返回 500）、`/v1/chat/completions` 带 `input_audio` 且无能力目录时返回环境声描述纯文本、主聊天日志打印 `analysis=<kind|none>`；`scripts/verify-mocks.mjs` 新增鉴权、转写、别名端点、音频理解与 `analysis=asr_transcript` 日志断言；验证：`node --check` 通过，`node scripts/verify-mocks.mjs` **35/35 断言通过**。

## 5. MCP 客户端、服务器存储与内置行动目录

- [x] 5.1 实现 `platform/McpHttpClient.kt`（Streamable HTTP POST、Accept 双类型、SSE 与 JSON 响应解析、JSON-RPC 错误、`initialize`/`notifications/initialized`/`tools/list` 游标分页/`tools/call`、会话头、404 重连一次、Token 注入）；验证：`McpHttpClientTest` 用 MockWebServer 覆盖 JSON 握手、SSE 多事件、分页合并、tools/call 成功与 `isError`、404 重连一次、401 失败、JSON-RPC error。
- [x] 5.2 实现 `data/McpServerStore.kt`（服务器增删改启停、URL 去重、工具缓存、Token 走 `SecureBox`、删除清 Token、发现候选添加）；验证：`:app:compileDebugKotlin` 通过；`data/McpServerStoreTest` 覆盖 `McpServerStore.sameUrl` 规范化 URL 判重与 `McpServerFile` 工具缓存结构序列化；Token 落盘与删除逻辑由代码审查确认。
- [x] 5.3 实现 `platform/BuiltInActionRegistry.kt`（首批支付宝乘车码、各钱包、微信、支付宝、美团、点评、饿了么、高德、滴滴、携程、12306、淘宝、京东、Google 地图的稳定 ref/包名/说明/URI，按已安装过滤）与 `platform/IntentDispatcher.kt`（URI 优先、失败回退应用启动、错误上抛）；验证：`BuiltInActionRegistryTest` 断言条目 ID 唯一、ref 以 `app:` 开头；真机能力页显示 11 个内置 Android 入口；`app:*` 深链点选执行未在真机演练中单独触发（演练点选的是 MCP 选项），其逻辑由代码审查覆盖。
- [x] 5.4 实现 `platform/PackageCapabilityScanner.kt`（后台线程用 PackageManager 发现 AI 助手、扫描 MCP 声明、生成已安装应用过滤后的内置目录，返回 `CapabilityScanResult`）；验证：`:app:compileDebugKotlin` 通过；启发式判定由 3.4 单测覆盖；真机扫描到 498 个已安装包、AI 助手 6、MCP 声明 0、内置入口 11（见 9.3 与 `docs/screenshots/10_mcp_server_card.png`）。实现说明：公开 SDK 不暴露 `ComponentInfo.intentFilters`，改用导出组件 `metaData` 扫描 + `mcp://` 等隐式 Intent 探测并读取 `ResolveInfo.filter`。
- [x] 5.5 编写 `scripts/mock-mcp-server.mjs`（`/mcp` 支持 JSON 与 `?sse=1` SSE、会话校验、`tools/list` 分页、`metro_gate`/`order_takeout`/`show_groupbuy` 三个工具、一个返回 isError 的测试参数）与说明；验证：`node --check` 通过，并用 `scripts/verify-mocks.mjs` 完成 initialize→tools/list→tools/call 及 SSE 往返。

## 6. 感官、权限与 CameraX 采集

- [x] 6.1 实现 `platform/SensorCollector.kt`（枚举全部传感器与受限标注、窗口内注册/GAME 采样/注销、跳过清单）与 `platform/LocationSampler.kt`（最新位置、单次更新等待、Geocoder 地址拼接与失败降级）；验证：`:app:compileDebugKotlin` 通过；纯聚合/地址拼接逻辑分别由 `SensorAggregatorTest` 与 `LocationLabelTest` 覆盖。
- [x] 6.2 实现 `platform/EnvironmentSampler.kt`（本地 ISO 时间+偏移、UTC 毫秒、星期、时区、电量/充电、网络类型、Wi-Fi 判定）与 `platform/CaptureSession.kt`（会话目录、MP4/帧/WAV 路径、清理、启动清理 24 小时过期目录）；验证：`:app:compileDebugKotlin` 通过，`EnvironmentSamplerTest` 覆盖时间桶与星期格式（纯函数）。（会话目录与清理逻辑实际落在 `platform/CaptureFiles.kt`。）
- [x] 6.3 实现 `ui/capture/CaptureScreen.kt`：权限说明→系统请求→CameraX PreviewView+VideoCapture 绑定→6 秒自动停/1 秒后可提前完成/取消→停止后调用 `onCaptured(session)`；权限拒绝、绑定失败、录制错误均有界面状态与返回操作；验证：`:app:assembleDebug` 成功；真机演练中从说明页进入系统权限弹窗并授权相机/麦克风/定位，倒计时显示 `已录 0.9s / 6s`，6 秒自动停止后成功产出 4 帧画面与音频（见 9.3 与 `docs/screenshots/12_capture_intro.png`、`13_permission_dialog.png`、`14_after_capture.png`）；权限拒绝分支亦已在真机触发：系统权限面板点「取消」后进入「还缺一个感官」页（`需要相机与麦克风权限`、`重新授权`/`去系统设置授权`/`返回`），权限保持未授予且未创建缓存或记忆（见 9.3 与 `docs/screenshots/27_permission_dialog_before_deny.png`、`28_permission_denied.png`）。
- [x] 6.4 实现 `platform/QuickCaptureTileService.kt` 与 `res/xml/shortcuts.xml`、`MainActivity` 的 `ACTION_CAPTURE` 处理，使 Quick Settings 磁贴与桌面快捷方式“触碰世界”复用同一采集路由；验证：`assembleDebug` 成功，`aapt2 dump xmltree` 可见 `QuickCaptureTileService` 与 `android.app.shortcuts` 元数据。

## 7. 应用状态与界面

- [x] 7.1 实现 `core/AppJson.kt`、`ui/theme/Theme.kt`（深墨蓝/青色/暖金配色、衬线标题、等宽标签、玻璃卡片、按钮/标签样式与 48dp 最小触控）；验证：`:app:compileDebugKotlin` 通过，主题常量与 spec 色值一致。
- [x] 7.2 实现 `ui/AppViewModel.kt` 与 `AppUiState`（就绪状态、模型配置/测试/拉取模型、能力扫描与服务器增删连接、记忆 StateFlow、采集会话→分析→三选项展示→点选执行状态机、错误映射、重试、清理、防止重复执行）；验证：`:app:compileDebugKotlin` 通过，状态机关键规则在 `ModelGatewayTest`/`OptionRankerTest` 已覆盖的基础上做代码审查。
- [x] 7.3 实现首页 `HomeScreen.kt`（海报背景与渐变遮罩、品牌标题、隐私胶囊、四步就绪卡片、Canvas 水幕涟漪 AI 键与 600ms 长按手势、短按提示、未配置模型时跳转配置）；验证：`:app:assembleDebug` 成功；真机渲染并截图，首页显示 36 个传感器、6 个 AI 助手、11 个内置入口与 `已就绪 · mock-multimodal`，长按进入采集页（见 9.3 与 `docs/screenshots/01_home.png`、`07_home_configured.png`）。
- [x] 7.4 实现 `ModelConfigScreen.kt`（URL/Key 掩码/模型名/模型下拉/拉取模型/测试连接/发送语音开关/保存/清除密钥/本地加密说明与错误提示）；验证：`:app:assembleDebug` 成功，表单校验分支由 `core/UrlPolicyTest` 覆盖；真机手工填写并点「测试连接」得到 `连接成功，发现 2 个模型`、保存后首页显示 `已就绪 · mock-multimodal`（见 `docs/screenshots/06_model_test.png`、`07_home_configured.png`）。
- [x] 7.5 实现 `SensorsScreen.kt`（总数、刷新、全部元数据卡片、受限标注、空状态）与 `CapabilitiesScreen.kt`（AI 助手列表、MCP 声明/候选、手动服务器表单与连接/工具列表/启停/删除、内置 Android 能力、AppFunctions 限制说明）；验证：`:app:assembleDebug` 成功；真机能力页显示 498 个已安装包、`AI 助手 6 · MCP 声明 0 · 内置入口 11`，手动添加并连接 Mock MCP 后显示 `已连接 · 3 个工具` 与三个工具说明（见 `docs/screenshots/10_mcp_server_card.png`）。
- [x] 7.6 实现 `ResultScreen.kt`（分析中/错误含重试与返回/成功场景摘要、信号 chips、三张选项卡含置信度与历史徽标、执行中/成功/失败状态、完成后“再触碰一次/返回首页”）与 `MemoryScreen.kt`（统计、倒序历史、未选择/结果、清空二次确认）；验证：`:app:assembleDebug` 成功；真机配合 Mock 服务走通场景「地铁闸机前」三选项展示、点选 MCP 工具执行成功、记忆写入与二次确认清空（见 `docs/screenshots/14_after_capture.png`、`15_option_executed.png`、`17_memory.png`、`18_clear_confirm.png`、`19_memory_empty.png`）。

## 8. 品牌资产与文档

- [x] 8.1 使用图像生成工具创作并筛选图标源图（无文字、单主体、鲸鱼娘数据流手指与人类手指隔水幕将触、冷蓝 vs 暖金、中心安全区）与 9:16 海报底图（无文字留排版空间）；验证：产出 `design/icon_source.png`、`design/promo_poster_raw.png` 并经图像识读确认主体/手指/水幕/冷暖对比符合描述。
- [x] 8.2 用 Pillow 叠加海报中文排版（主标题“AI 正在触碰世界”、英文小标 `AI IS TOUCHING THE WORLD`、副标“以手机为感官，让 AI 触碰真实世界”、底部特性短句），生成最终 `artifacts/promo_poster.png` 与压小后的 `res/drawable-nodpi/promo_poster.png`；生成各密度 `mipmap/ic_launcher.png`、`ic_launcher_round.png`、`mipmap-*/ic_launcher_foreground.png`（替代原计划的 `drawable/ic_launcher_foreground.png`）与 `mipmap-anydpi-v26` XML；验证：图片尺寸与格式正确，APK 内资源可被 `aapt2 dump resources` 查到，首页引用构建正常（设备端实际渲染未验证，见 9.3）。
- [x] 8.3 编写根目录 `README.md`（项目定位、功能总览、截图/海报、构建运行、Mock 服务使用、权限与隐私、MCP/AppFunctions 限制、已知取舍、OpenSpec 命令与测试结果）与 `docs/architecture.md`（模块图、数据流、记忆公式、MCP 发现边界）；验证：README 中的构建与测试命令可照抄运行通过，链接与文件路径实际存在。

## 9. 集成验证与交付

- [x] 9.1 运行全部 JVM 单测（`gradlew.bat :app:testDebugUnitTest`）并修复失败；验证：测试报告 `index.html` 显示 17 个测试类、137 个用例、0 failures/0 errors，且测试覆盖设计第 9 节列出的测试类集合（`SettingsStoreUrlTest` 以 `core/UrlPolicyTest` 覆盖，另增 `McpServerStoreTest` 与 `SpeechClientTest`）。
- [x] 9.2 打包 debug APK（`scripts/build-android.ps1` 或 Gradle）并复制到 `artifacts/ai-is-touching-world-debug.apk`，用 `apksigner verify`/`aapt2 dump badging` 检查签名、包名、版本、权限、图标与大小；验证：命令退出码 0，APK 大小 `23,792,661` 字节（约 22.69 MB），SHA-256 `BD620363F001B6675F4B87B3A59C4E0D2CE29BCC34AF20D9F7D3BA4EC5C861FF`（加入独立声音分析模型后的重建产物；此前初版 SHA-256 为 `22F736D9…C6FA`）。
- [x] 9.3 在可用模拟器或真机上安装 APK，配置本机 Mock 模型（`10.0.2.2` 或局域网地址）与 Mock MCP 服务器，完成“配置→扫描→长按采集→三选项→点选调用→记忆记录/清除”的端到端演练并截图；验证：已在**一加 11（PHB110，Android 16 / API 36，1440×3216）**真机执行通过——`adb install -r` 成功；`adb reverse` 连接 8787/8788；模型配置 Mock 端点测试连接成功并保存；能力扫描 498 个包并手动添加 Mock MCP（3 个工具，日志含 `initialize` 与 `tools/list` 两页分页）；长按水幕 AI 键进入采集页，经真实系统权限弹窗授权相机/麦克风/定位后录制 6 秒并自动停止；Mock 模型日志 `chat: 2 messages, images=4, audio=true, catalog=14`，结果页显示场景「地铁闸机前」与三张 MCP 选项；点选「让出行助手打开闸机」后卡片显示 `闸机已打开（进站），请通行`，Mock MCP 日志 `tools/call name=metro_gate args={"gate":"entry"}`；记忆页记录 1 条（场景、时间桶 `深夜`、真实 Geocoder 位置标签、Wi-Fi、三选项、选择与 `MCP 工具 · 成功`）；`run-as` 核查 `cache/captures` 为空、`memory.json` 无媒体/坐标、`aitw_secure.xml` API Key 为密文；二次确认清空后记忆归零且 `memory.json` 删除。截图保存于 `docs/screenshots/`（01/02/06/07/10/12/13/14/15/17/18/19）。随后在同一真机补测三条异常分支并全部通过：①**权限拒绝**——卸载重装重置权限后，在采集说明页点「授权并开始」弹出系统权限面板并点「取消」，进入「还缺一个感官」页（`需要相机与麦克风权限`），`dumpsys package` 确认 CAMERA/RECORD_AUDIO/定位均 `granted=false`，未创建 `cache/captures` 与 `files/memory.json`，Mock 模型未收到请求（截图 27/28）；②**模型音频降级重试**——以环境变量 `MOCK_REJECT_AUDIO=1` 启动 Mock 模型后采集，Mock 日志先 `reject audio -> 400 (messages=2, images=4, audio=true)`，应用自动去掉音频重试成功（`chat: 2 messages, images=4, audio=false, catalog=11`/`catalog=14`），结果页显示 `模型端点不接受音频，已改用画面与传感器完成分析。`（截图 22/24）；③**MCP 调用失败**——以 `MOCK_FAIL_TOOL=metro_gate` 启动 Mock MCP 后点选 MCP 选项，卡片显示 `执行失败` 与 `工具 metro_gate 返回业务错误：参数无效或目标拒绝执行`，Mock MCP 日志 `tools/call metro_gate forced business failure (isError=true)`，`files/memory.json` 记录 `execution.kind=mcp`、`success=false`（截图 25）。未覆盖分支（相机绑定失败/录制错误等非权限异常、真实第三方模型、自动发现候选添加、`?sse=1` 真机路径、内置应用深链点选、非默认录制时长与提前完成、重启后回读）已记录在 README「真机未覆盖项」与 `docs/architecture.md` 第 10 节。
- [x] 9.4 运行 `openspec validate add-ai-senses-android-app --strict` 并确认所有任务已勾选、README/设计/规格一致；验证：命令退出码 0，无警告；最终检查工作区文件清单与交付物存在。
- [x] 9.5 真机验证独立声音分析链路（2026-12-22 晚，同一一加 11 真机）：重装新 APK（ColorOS 安装增强防护确认由用户完成；全新安装后拒绝「读取应用列表」导致内置入口为 0，故手动添加 Mock MCP 3 个工具作为能力目录）后配置主模型 `http://127.0.0.1:8787/v1` + `mock-multimodal`、声音分析 URL 同地址（自动解析为 `/v1/speech_to_text`）+ Key 留空 + 模型名 `asr-1.0`，首页卡片显示 `声音分析 · asr-1.0 · http://127.0.0.1:8787/v1/speech_to_text`；① ASR：Mock 日志 `/v1/speech_to_text model=asr-1.0 bytes=188216 wav=true -> text=请帮我进站，我要坐地铁赶早高峰。`，主聊天 `chat: 2 messages, images=4, audio=false, analysis=asr_transcript, catalog=3`，结果页显示 `语音已由语音分析模型（asr-1.0）转写为文字，随画面与传感器一起送给主模型。`；② 失败不回退：`MOCK_ASR_FAIL=1` 时日志 `/v1/speech_to_text forced failure -> 500`，主聊天 `audio=false, analysis=none`，结果页显示 `声音分析模型调用失败（… HTTP 500 …），本次只依据画面与传感器判断。`；③ 音频理解：URL 改为 `…/v1/chat/completions`、模型名 `mock-omni` 时 Mock 返回环境声描述（`audio understanding: plain-text description -> 环境声：持续的地铁铁轨摩擦声与报站提示音…`），主聊天 `audio=false, analysis=audio_description`，结果页显示 `声音已由音频理解模型（mock-omni）分析为文字…`。期间修复 Mock 的 multipart `model` 解析（OkHttp 文本 part 带 `Content-Length` 行导致原正则取不到），修复后 `verify-mocks.mjs` 仍 35/35。截图：`docs/screenshots/29_home_audio_model.png`、`30_asr_result.png`、`31_asr_failure_result.png`、`32_audio_model_config.png`、`33_audio_understanding_result.png`；README 与 `docs/architecture.md` 已同步。

## Workflow follow-up

- 功能与验证完成后，可视需要执行 `openspec archive add-ai-senses-android-app --yes` 将增量规格归档进 `openspec/specs/`；归档前确认 9.1–9.4 已完成且用户无进一步修改意见。
