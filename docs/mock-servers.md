# 本地 Mock 服务

> 零依赖的 Node 脚本（需要 Node 18+），无需真实 API Key 即可在真机或模拟器上跑通完整链路。

```powershell
# 终端 A：OpenAI 兼容 Mock（默认 8787）
node scripts\mock-model-server.mjs

# 终端 B：MCP Mock（默认 8788）
node scripts\mock-mcp-server.mjs

# 自动往返自检（会自行在 18787/18788 启动并关闭服务器）
node scripts\verify-mocks.mjs
```

- **Android 模拟器**：模型 API URL 填 `http://10.0.2.2:8787/v1`，模型名 `mock-multimodal`，API Key 填任意非空字符串（例如 `sk-mock`）；MCP 服务器 URL 填 `http://10.0.2.2:8788/mcp`。
- **USB 真机**：先用 `adb reverse` 把设备上的本地端口转到电脑（因为应用只允许 `localhost`/`127.0.0.1`/`10.0.2.2` 的明文 HTTP）：

  ```powershell
  adb reverse tcp:8787 tcp:8787
  adb reverse tcp:8788 tcp:8788
  ```

  然后模型 API URL 填 `http://127.0.0.1:8787/v1`，MCP 服务器 URL 填 `http://127.0.0.1:8788/mcp`。若要使用其他模型/服务器，请使用 HTTPS 地址。
- Mock 模型会读取提示词中的 `<capability_catalog_json>`，按已连接 MCP 工具名与内置能力 ref 生成恰好三个选项（例如地铁场景会优先给出 `mcp:<id>:metro_gate`、`app:alipay_metro` 等）。
- Mock 模型的失败开关有两套等效写法：查询参数 `?reject_audio=1`、`?reject_params=1`、`?malformed=1`（用于 curl 或 `verify-mocks.mjs`），以及**环境变量** `MOCK_REJECT_AUDIO=1`、`MOCK_REJECT_PARAMS=1`、`MOCK_MALFORMED=1`（用于真机验证——应用内模型 URL 校验不允许查询参数，界面无法拼接这些开关）。服务器启动时会打印这些开关当前状态，并在音频拒绝、参数拒绝、首次非 JSON 路径打印 `console.log`，例如：

  ```powershell
  $env:MOCK_REJECT_AUDIO = '1'; node scripts\mock-model-server.mjs
  ```
- Mock 模型还模拟**独立声音分析端点**：
  - `POST /v1/speech_to_text` 与别名 `POST /v1/audio/transcriptions`：必须带 `Authorization: Bearer`（否则 401）；要求 multipart 含有 `RIFF`+`WAVE` 的 WAV 文件（否则 400）；返回 `{"text":"请帮我进站，我要坐地铁赶早高峰。","duration":6.0,"trace_id":...}`，并打印 `model=… bytes=… wav=true -> text=…`。设置环境变量 `MOCK_ASR_FAIL=1` 时返回 500（模拟声音分析失败）。
  - `POST /v1/chat/completions` 若请求带 `input_audio` 且不含 `<capability_catalog_json>`（即音频理解阶段），返回一段含铁轨声、报站、嘈杂环境与语气的纯文本描述，并打印 `audio understanding: plain-text description …`。
  - 主聊天日志额外打印 `analysis=<asr_transcript|audio_description|none>`，便于确认主模型收到的音频证据类型。

  ```powershell
  $env:MOCK_ASR_FAIL = '1'; node scripts\mock-model-server.mjs
  ```
- Mock 模型的兜底与调试开关：
  - **科普兜底回答**：`?answer=1` 或环境变量 `MOCK_ANSWER_FALLBACK=1`（或请求里的能力目录为空）时返回 `{"scene":…,"answer":{"title","content"},"options":[]}`；按请求文本关键词挑选回答（含 flower→“这是一朵花”、computer→“这是一台笔记本电脑”，否则“此刻看到的事物”），主聊天日志追加 `answer=<title|(none)>`。
  - **模拟空响应**：`?empty=1` 或环境变量 `MOCK_EMPTY=1` 时 `/v1/chat/completions` 返回 HTTP 200 但 `content` 为空、`finish_reason="length"`（日志 `empty content -> 200 (finish_reason=length)`），用于验证失败页与调试报文。
  - **传感器解释**：请求文本含 `<sensor_metadata_json>` 时返回 `{"items":[{"id","name","description"}]}`（按类型给出“跌落检测”“环境光检测”“设备朝向”等中文名与作用，其余归为“厂商自定义传感器”），日志打印 `sensor explain: sensors=N -> items=…`。
- **声音分析模型配置规则**（模型配置页「声音分析模型（可选）」区块）：
  - 声音分析 API URL 填基础地址（如 MiniMax `https://api.minimax.cn/v1`）→ 自动识别为 ASR 转写，保存为 `…/v1/speech_to_text`；填 `…/speech_to_text` 或 `…/audio/transcriptions` 原样使用；填 `…/chat/completions` → 识别为音频理解（OpenAI 兼容 `input_audio`，可描述环境声/声学事件，如通义 Qwen-Omni 系）。
  - 声音分析 API KEY 可留空，留空时复用主模型 API Key；单独填写则用 `audio_api_key` 独立加密保存，可单独清除。
  - 模型名示例：MiniMax ASR 填 `asr-1.0`；音频理解填对应模型的模型名。
  - 调用失败时本次不把 WAV 回退发给主模型，提示“声音分析模型调用失败（…），本次只依据画面与传感器判断。”；ASR 返回空转写会在提示词与结果页注明“不代表现场安静”（ASR 只覆盖人声，识别不了餐馆嘈杂、铁轨声等环境声）。

- Mock MCP 工具：`metro_gate`（`arguments.gate=entry|exit`）、`order_takeout`、`show_groupbuy`；传 `arguments.fail=true` 可模拟业务错误 `isError:true`；设置环境变量 `MOCK_FAIL_TOOL=metro_gate`（逗号分隔多个工具名，或 `*` 表示全部）可让命中的 `tools/call` 强制返回 `isError:true` 并打印 `forced business failure (isError=true)` 日志（应用内模型产出的参数无法注入 `fail=true`，故用环境变量模拟失败分支）；设置环境变量 `MOCK_MCP_TOKEN` 可要求 `Authorization: Bearer`；URL 加 `?sse=1` 时改用 `text/event-stream` 响应（应用的 MCP URL 允许查询参数，可直接在能力页填写）。
