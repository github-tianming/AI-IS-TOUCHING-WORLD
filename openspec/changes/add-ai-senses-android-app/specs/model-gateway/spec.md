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

### Requirement: 仅访问用户配置的端点
在用户未配置模型端点时，系统 MUST NOT 发起任何模型网络请求；配置后，模型请求 SHALL 只发往用户保存的端点（含主模型的 `/models`、`/chat/completions` 路径，以及用户配置的声音分析端点或其解析出的 `/speech_to_text`、`/audio/transcriptions`、`/chat/completions` 路径）。

#### Scenario: 未配置时不发起模型请求
- **WHEN** 应用首次启动且模型尚未配置
- **THEN** 系统不产生任何模型网络请求，长按 AI 键时提示先完成模型配置
