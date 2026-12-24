# Spec Delta

## Purpose

定义应用如何配置、保护、验证并调用用户自己的 OpenAI 兼容多模态模型端点，使模型密钥只留在设备本地，并让不同兼容程度的端点在音频或参数不被支持时仍能给出可解释的结果。

## ADDED Requirements

### Requirement: 模型端点配置校验
系统 SHALL 要求用户配置 API URL、API Key 与模型名后才能启用场景分析；URL 必须为 `https`，或为 `http://localhost`、`http://127.0.0.1`、`http://10.0.2.2` 这类本机开发地址，其他明文 HTTP 地址 MUST 被拒绝并说明原因。保存前系统 SHALL 规范化 URL 并去除首尾空白。

#### Scenario: 保存合法的模型配置
- **WHEN** 用户填写 `https://api.example.com/v1`、有效 API Key 与模型名并点击保存
- **THEN** 系统保存三项配置，首页“模型”步骤显示为已就绪，并展示规范化后的端点地址

#### Scenario: 拒绝非本机明文 HTTP
- **WHEN** 用户填写 `http://api.example.com/v1` 并点击保存
- **THEN** 系统不保存该 URL，并在表单上提示仅允许 HTTPS 或本机调试地址

### Requirement: 模型密钥加密存储
系统 SHALL 使用 Android Keystore 托管的 AES-GCM 密钥加密保存模型 API Key；密钥 MUST NOT 以明文写入偏好文件、记忆文件或日志。界面只显示掩码，用户可替换或清除密钥。

#### Scenario: 密钥不以明文落盘
- **WHEN** 用户保存 API Key `sk-demo-secret-123`
- **THEN** 应用私有偏好文件中不出现该明文字符串，界面与日志中仅出现掩码或“已保存”状态

#### Scenario: 清除密钥
- **WHEN** 用户在模型配置页点击清除密钥
- **THEN** 加密密文被删除，后续分析请求不会再携带该密钥，首页“模型”步骤回到未就绪

### Requirement: 模型列表发现与连接测试
系统 SHALL 支持从配置的基础 URL 拉取 `{base}/models` 并将返回的模型 ID 提供给用户选择；用户点击“测试连接”时，系统 SHALL 优先请求模型列表，若列表不可用则用所选模型发送一次最小对话探测，并在界面明确显示成功、鉴权失败、网络失败或响应格式错误。

#### Scenario: 拉取模型列表成功
- **WHEN** 用户填写有效的 `https://api.example.com/v1` 与 API Key 后点击“拉取模型”
- **THEN** 系统请求 `https://api.example.com/v1/models`，并在模型下拉列表中展示返回的模型 ID

#### Scenario: 鉴权失败时给出明确反馈
- **WHEN** 连接测试收到 HTTP 401 或 403
- **THEN** 系统显示“API Key 无效或无权限”，不把该配置标记为连接成功

### Requirement: 独立的声音分析模型配置（可选）
系统 SHALL 允许用户在模型配置页额外配置声音分析模型的独立 API URL、模型名与可选 API Key；该 URL 与主模型 URL 适用相同的 HTTPS/本机 HTTP 校验与查询参数限制，并 MUST 按 URL 自动识别调用方式：以 `/chat/completions` 结尾视为音频理解对话端点；以 `/speech_to_text` 或 `/audio/transcriptions` 结尾原样作为转写端点；其他基础地址补 `/speech_to_text` 作为转写端点。声音分析 API Key 留空时 SHALL 复用主模型 API Key；已填写的 Key MUST 以 Android Keystore AES-GCM 加密独立保存（SecureBox 键 `audio_api_key`），并可单独清除而不影响主模型 Key。未配置声音分析 URL 时 MUST 保持把 WAV 直接发给主模型的原有行为。

#### Scenario: 保存声音分析模型配置
- **WHEN** 用户在主模型配置之外填写 `https://api.minimax.cn/v1`、声音分析模型名 `asr-1.0` 且声音分析 Key 留空并保存
- **THEN** 系统保存解析后的声音分析端点 `https://api.minimax.cn/v1/speech_to_text` 与模型名，首页模型卡片展示该声音分析配置，采集时声音分析请求复用主模型 API Key

#### Scenario: 按 URL 识别音频理解端点
- **WHEN** 用户把声音分析 API URL 填为 `https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions`
- **THEN** 系统将其识别为音频理解（对话）模式，调用时发送带 `input_audio` WAV 的 `chat/completions` 请求

#### Scenario: 拒绝非本机明文 HTTP 的声音分析 URL
- **WHEN** 用户填写 `http://api.example.com/v1` 作为声音分析 API URL 并点击保存
- **THEN** 系统不保存该配置，并在表单提示“声音分析 API URL：仅允许 HTTPS 或本机调试地址”

#### Scenario: 清除声音分析密钥
- **WHEN** 用户点击“清除声音分析密钥”
- **THEN** 加密保存的 `audio_api_key` 密文被删除，主模型 API Key 保留，后续声音分析请求改用主模型 API Key

#### Scenario: 未配置声音分析模型时沿用旧行为
- **WHEN** 用户只配置了主模型、声音分析 API URL 留空
- **THEN** 采集分析时把 WAV 以 `input_audio` 直接随主模型请求发送，与旧行为一致

### Requirement: 独立声音分析前置阶段
当用户开启“发送语音”、已成功提取 WAV 且配置了声音分析模型时，系统 SHALL 在调用主模型之前先把 WAV 发给声音分析模型，并把其结果作为文字证据（`audioAnalysisKind` 为 `asr_transcript` 或 `audio_description`、`audioAnalysis` 为文本）随 4 张关键帧、传感器摘要与能力目录一起发送给主模型；该次主模型请求 MUST NOT 再附带原始 `input_audio`。系统 MUST NOT 把 ASR 转写当作完整听觉证据：转写只覆盖人声，空转写 MUST 明确标注为“未识别到人声，不代表现场安静”。

#### Scenario: ASR 转写模式
- **WHEN** 录制成功、音频开关开启且声音分析端点识别为转写模式
- **THEN** 系统先向转写端点发送 multipart 请求（`model`、`response_format=json`、`file=clip.wav`，`Content-Type: audio/wav`，可带 Bearer），再把返回的 `text` 写入主模型提示词的 `audioAnalysis` 与 `audioAnalysisKind: "asr_transcript"`，主模型请求不含 `input_audio`

#### Scenario: ASR 返回空转写
- **WHEN** 转写端点返回 `{"text":""}`
- **THEN** 系统视为成功，提示词注明空转写只说明没有人声或识别失败、不代表现场安静，结果页也显示同样的说明

#### Scenario: 音频理解模式
- **WHEN** 声音分析端点识别为语音分析/音频理解（`/chat/completions`）
- **THEN** 系统发送含 `input_audio`（base64 WAV）与纯文本分析要求的对话请求，把返回的纯文本写入主模型提示词的 `audioAnalysis` 与 `audioAnalysisKind: "audio_description"`，主模型请求不含 `input_audio`

#### Scenario: 声音分析调用失败时不回退发送 WAV
- **WHEN** 已配置声音分析模型但调用返回错误或超时
- **THEN** 系统不阻断主模型分析，本次主模型请求不含任何音频部件（不回退把 WAV 发给主模型），提示词注明只依据画面与传感器判断，结果页显示“声音分析模型调用失败（…），本次只依据画面与传感器判断。”

### Requirement: 多模态分析请求包含帧、音频与文本
系统 SHALL 使用 OpenAI 兼容的 `chat/completions` 请求格式，把短音频作为 `input_audio` WAV（未配置声音分析模型时）、视频关键帧作为 `image_url` JPEG data URL、感知上下文与能力目录作为文本一并发送给所配置的模型。发送音频 MUST 可被用户关闭；关闭后请求不包含音频部件并在提示词中注明仅依据画面与传感器。

#### Scenario: 默认请求同时包含音频与画面
- **WHEN** 录制成功、音频开关保持开启且未配置独立声音分析模型，用户获得分析结果前系统向模型发起请求
- **THEN** 请求体 `messages` 中同时包含至少 3 个 `image_url` 数据部件、1 个 `input_audio` WAV 部件和说明当前时间、位置、传感器与能力目录的文本

#### Scenario: 关闭音频开关
- **WHEN** 用户在设置中关闭“发送语音”后再发起分析
- **THEN** 请求体不包含 `input_audio` 部件，提示词中注明音频未发送

### Requirement: 端点不兼容时的降级重试
当模型端点因不支持音频返回 HTTP 400、415 或 422 时，系统 SHALL 自动移除音频部件重试一次；当端点因不支持的采样参数返回 400 时，系统 SHALL 用仅含 `model` 与 `messages` 的最小请求体重试一次。每次重试 MUST 在界面状态中可感知，且不得无限重试。

#### Scenario: 音频被端点拒绝后仅用画面重试
- **WHEN** 首次包含 `input_audio` 的请求返回 HTTP 400 且错误信息或请求形态指向音频不兼容
- **THEN** 系统移除音频部件并追加“当前端点未接受音频”的说明后重试一次，成功时返回正常结果

#### Scenario: 采样参数被拒绝后用最小请求体重试
- **WHEN** 首次请求返回 HTTP 400 且错误指向 `temperature` 或 `max_tokens` 等参数
- **THEN** 系统仅发送 `model` 与 `messages` 重试一次，仍失败则向用户显示原始错误摘要

### Requirement: 调试模式与请求/响应报文记录
系统 SHALL 在模型配置页提供进入“调试模式”页面的入口，并在该页面提供调试开关（默认开启，可关闭）。调试开关开启时，每次向模型端点发起的 HTTP 请求（主模型分析、格式纠正重试、去掉音频重试、最小参数重试、声音分析转写与音频理解、拉取模型列表、连接测试对话探测、传感器解释）SHALL 记录阶段名称、方法、URL、模型名、请求报文、HTTP 状态码、响应原文、耗时与错误信息；记录 MUST 只保存在内存中（最多 30 条，退出应用或点击“清空”即删除，不写入磁盘）。分析在发出请求前失败（如模型未配置、未能提取画面）时 SHALL 记录一条方法为 LOCAL 的“分析前置检查”失败记录。请求与响应中的图片/音频 base64 MUST 在记录时替换为“<base64 已省略 N 字符>”占位；Authorization 头与 API Key MUST NOT 出现在调试记录中。结果页失败状态 SHALL 提供“查看调试日志（请求/响应报文）”入口，调试页 SHALL 对每条记录展示阶段、状态、耗时并支持展开请求报文与响应报文，关闭调试模式时 SHALL 提示当前不记录新请求。

#### Scenario: 记录主模型请求与响应报文
- **WHEN** 调试模式开启，用户发起一次场景分析且端点返回 HTTP 200 与 JSON 响应
- **THEN** 调试页出现一条阶段为“主模型分析”的记录，包含请求体（图片与音频 base64 已替换为长度占位）、HTTP 200、响应原文与耗时，且记录中不包含 API Key

#### Scenario: 重试与降级各阶段分别记录
- **WHEN** 首次带音频请求返回 400，系统去掉音频重试成功
- **THEN** 调试页按时间倒序保留两条记录：“主模型分析（去掉音频重试）”为 HTTP 200，“主模型分析”为 HTTP 400 并保留错误响应原文

#### Scenario: 模型返回空内容时可定位原因
- **WHEN** 端点返回 HTTP 200 但 `choices[0].message.content` 为空且 `finish_reason=length`
- **THEN** 失败说明包含 `finish_reason=length`，技术摘要与调试记录保留该次响应原文

#### Scenario: 关闭调试模式后不再记录
- **WHEN** 用户关闭调试开关后发起分析
- **THEN** 调试页不新增记录，并提示当前未记录、开启后重试一次即可看到报文

#### Scenario: 分析前置失败也记录原因
- **WHEN** 调试模式开启但模型尚未配置完整，用户发起分析
- **THEN** 调试页出现一条方法为 LOCAL、“未发起网络请求”的前置检查记录，错误说明为模型缺少配置

### Requirement: 自定义系统提示词
系统 SHALL 允许用户在调试页查看并编辑主模型场景分析使用的系统提示词（进入页面时预填当前生效内容，未自定义时预填内置默认提示词），支持“保存提示词”与“恢复默认”。当输入内容非空且与内置默认提示词不同时，系统 SHALL 在后续主模型分析请求中把它原样作为 `system` 消息发送；当保存内容为空、点击“恢复默认”或与默认提示词一致时 MUST 恢复使用内置默认提示词。保存模型配置（API URL、API Key、模型名、语音与声音分析配置等）MUST NOT 清除已保存的自定义提示词、调试模式开关或已缓存模型列表。自定义提示词 MUST NOT 影响用户消息中的数据区块与输出 JSON 结构要求，也 MUST NOT 改变传感器解释提示词与声音分析提示词。

#### Scenario: 保存自定义提示词后生效
- **WHEN** 用户在调试页把系统提示词改为“自定义规则”并点击保存，随后发起一次分析
- **THEN** 主模型请求的 `system` 消息内容为“自定义规则”，调试页提示词状态显示“自定义”

#### Scenario: 恢复默认提示词
- **WHEN** 用户点击“恢复默认”
- **THEN** 提示词输入框恢复为内置默认提示词，后续主模型请求使用默认 `system` 消息，提示词状态显示“内置默认”

#### Scenario: 保存模型配置不丢失提示词与调试开关
- **WHEN** 用户已保存自定义提示词并关闭调试模式，随后在模型配置页修改模型名并保存
- **THEN** 自定义提示词与关闭状态的调试开关保持不变

### Requirement: 传感器元数据解释请求
当设备存在不在内置中文词典中的传感器且用户点击“让 AI 解释未知传感器”时，系统 SHALL 使用已配置的主模型端点与主模型 API Key 发送一次纯文本 `chat/completions` 请求（复用与主模型相同的最小参数降级重试）；请求 MUST 只包含待解释未知传感器的元数据（缓存键 id、名称、厂商、类型编号、类型字符串、版本、量程、精度、功耗、最小延迟、是否唤醒、上报模式），MUST NOT 包含位置、画面、语音、本地记忆或能力目录。请求在调试页 SHALL 以阶段“传感器解释”记录。系统 SHALL 解析返回的 `{"items":[{"id","name","description"}]}`（支持代码块包裹），仅保留 id 在本次请求集合内且名称与描述非空的条目（名称截断 20 字、描述截断 120 字），并缓存到应用私有文件 `sensor_notes.json`；调用与解析失败时 SHALL 显示错误并允许重试，且不影响已有传感器列表。

#### Scenario: 请求只携带传感器元数据
- **WHEN** 用户点击“让 AI 解释未知传感器”
- **THEN** 请求只有 `system` 与 `user` 两条文本消息，`<sensor_metadata_json>` 中只有传感器元数据字段，不包含经纬度、地址、`image_url`、`input_audio`、`<memory_profile>` 或 `<capability_catalog_json>`

#### Scenario: AI 解释解析并缓存
- **WHEN** 主模型返回包含 `id=oplus.sensor.pickup`、`name=拿起检测`、非空 `description` 的 JSON
- **THEN** 系统把解释写入 `sensor_notes.json`，感官页该传感器卡片显示中文名、作用说明与“AI 解释”标记，重启应用后仍可读取

#### Scenario: AI 返回无效内容时提示错误
- **WHEN** 主模型返回非 JSON 或所有条目的 id 都不在请求集合内
- **THEN** 系统不写入缓存，在感官页显示失败原因并保留重试操作

### Requirement: 仅访问用户配置的端点
在用户未配置模型端点时，系统 MUST NOT 发起任何模型网络请求；配置后，模型请求 SHALL 只发往用户保存的端点（含主模型的 `/models`、`/chat/completions` 路径，以及用户配置的声音分析端点或其解析出的 `/speech_to_text`、`/audio/transcriptions`、`/chat/completions` 路径）。

#### Scenario: 未配置时不发起模型请求
- **WHEN** 应用首次启动且模型尚未配置
- **THEN** 系统不产生任何模型网络请求，长按 AI 键时提示先完成模型配置
