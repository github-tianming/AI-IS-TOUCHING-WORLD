# AI 正在触碰世界 · AI-is-touching-world

> 以手机为感官，让 AI 触碰真实世界。

一款本地优先的 Android 应用（包名 `com.aitouchingworld.app`）：长按“AI 键”录制一段带声音的短视频，同时采集全量传感器、定位、时间、电量与网络状态；由你配置的 OpenAI 兼容多模态模型判断你此刻的场景，给出**恰好三个**可执行选项（没有真正合适的工具时，还会给出“观察与科普”回答）；只有在你点选后，它才会调用 HTTP MCP 工具或拉起 Android 深链。没有账号、没有服务端、数据只在本机。

<p align="center">
  <img src="artifacts/promo_poster.png" alt="AI 正在触碰世界 · 宣传海报" width="360" />
  &nbsp;&nbsp;
  <img src="artifacts/icon_512.png" alt="应用图标" width="160" />
</p>

## 下载与发布

- 最新发布：[v1.0.0 · AI 正在触碰世界](https://github.com/github-tianming/AI-IS-TOUCHING-WORLD/releases/tag/v1.0.0)
- 安装包：`ai-is-touching-world-1.0.0.apk`（与仓库内 `artifacts/ai-is-touching-world-debug.apk` 为同一构建，24,323,578 字节，SHA-256 `F77C2445F3141A141BF0B09332F74CE61202206655A5A656EB62B94680D0765C`；Debug 证书签名，Android 8.0+ 可直接侧载安装，首次安装需在系统设置允许“安装未知来源应用”）

## 功能总览

1. **配置多模态模型**：填写 OpenAI 兼容 API URL、API Key（掩码显示、Android Keystore AES-256-GCM 加密存储）与模型名；支持拉取模型列表、测试连接、开关“发送语音”、设置最长录制时长上限（15 / 30 / 60 秒，默认 30 秒）。还可选配**独立的声音分析模型**（独立 API URL、可选独立 Key、模型名）：采集后先把这段录音 WAV 交给它分析，再把文字结果（ASR 转写或音频理解描述）随 4 张关键帧与传感器一起发给主模型。模型配置页底部另有“调试模式与提示词”入口：调试模式默认开启（仅在内存中记录最近 30 条请求/响应报文），并可编辑主模型系统提示词（留空保存或与默认一致时恢复内置默认）。
2. **检测全部传感器**：枚举手机全部传感器并展示类型、厂商、版本、功耗、量程、分辨率、最小延迟，标注受限传感器；采集时聚合 min/max/avg/last/count。传感器卡片同时显示内置中文词典的中文名与作用说明（覆盖 API 35 标准 `android.sensor.*` 类型）；词典未收录的厂商自定义传感器可点击“让 AI 解释未知传感器”——只把传感器元数据（类型、厂商、量程、功耗等，不含位置/画面/语音/记忆）发给主模型，返回的中文名与作用缓存到 `files/sensor_notes.json`。
3. **发现 AI 助手与 MCP**：扫描已安装应用的 AI 助手、MCP 声明（meta-data 端点与 `mcp://` 声明探测），管理 HTTP MCP 服务器（Streamable HTTP，JSON/SSE，`tools/list` 游标分页，`tools/call` 仅在用户点选后发出），并按已安装应用动态生成内置 Android 能力目录。
4. **长按“AI 键”触碰世界**：首页水幕涟漪 AI 键（600 ms 触发触感与靠近动效、约 1.16 秒进入采集，位于屏幕中下部适合单手握持拇指点击的区域；按住时原本不可见的鲸鱼娘从 0/1 数字瀑布里逐列显形、摆尾游出并伸指触碰水幕，中心显示“正在触碰”），或 Quick Settings 磁贴 / 桌面快捷方式直达采集。按住不松手时这一次按住会直接延续为录制：进入采集页后相机就绪即自动开录（显示“录制中”“松开发送”），松手即结束并分析，无需再按第二个按钮；若进入采集页前已松手，则停在“待录制”，再按住同一个触碰键开始。采集页不另设底部录制按钮，而是复用与首页同一个触碰键（同一屏幕位置，半透明覆盖在相机预览上）：录制中键内显示已录时长与“松开发送”、金色进度弧随已录时长推进，键下方半透明底板提示“按住触碰键开始录制，松开结束”。录制一段带声音的短视频的同时采样传感器、定位、时间、电量、网络；多模态模型分析场景并给出三个可选项（不足时用 `local:record_only`“只记下这一刻”兜底），点选后执行 MCP 或 Android 深链。没有真正合适的工具（或能力目录为空）时，模型可返回可选 `answer`（中文描述或科普，如“这是一台笔记本电脑”“这是一朵花”）：结果页在场景卡片下方显示“观察与科普”卡片，三张选项卡片保持本地兜底“只记下这一刻”，选项区标题提示“没有匹配到合适的工具”。
5. **本地记忆**：记录每次展示、选择与执行结果；根据历史生成 ≤1200 字的本地画像放进提示词，并按 `(selected+1)/(offered+2)×2−1` 做轻量重排与“你曾选择 N 次”标注；可在记忆页倒序查看并二次确认清空。
6. **无服务端、全本地**：没有账号、没有自建服务端、没有同步；网络请求只发往你配置的模型端点与你启用的 MCP 服务器；原始音视频只存在于缓存目录并在离开结果页/启动清理时删除，长期记忆仅保存文字摘要与结构化元数据，不含原始媒体与经纬度坐标。
7. **调试模式与自定义提示词**：模型配置页底部“调试模式与提示词”进入调试页：默认开启调试模式（仅在内存中记录最近 30 条模型/声音分析请求与响应报文，图片与音频 base64 替换为占位，不记录 `Authorization` 与 API Key，不落盘，可一键清空）；可编辑主模型系统提示词并保存自定义或恢复默认，修改只影响后续主模型场景分析与科普兜底（用户消息中的数据区块与输出 JSON 结构要求照常附加）。失败结果页也提供“查看调试日志（请求/响应报文）”入口，空响应会同时报告 `finish_reason` 与响应摘要。
8. **首页视觉与可隐藏“四步就绪”抽屉**：首页背景是深蓝色的水幕场景，左侧实时绘制绿色 `0`/`1` 数字瀑布（绿色只用于数字本身，不漫到背景与角色）；鲸鱼娘静止时完全不可见，只有按住触碰键才从数字流里显形、游出并触碰水幕；右侧是暖金人手伸向中央水幕。四步就绪（模型/感官/能力/记忆）收进贴底的底部抽屉：抽屉有独立面板背景与圆角顶边，把手是位于容器最顶端、水平居中的向上箭头，面板随手指滑动——在把手上向上滑展开、向下滑收起（没有点击切换），收起时触碰键与说明文字紧贴在把手上方（约 16dp），展开时页面内容随抽屉一起上移、让触碰键与说明文字停在抽屉上方；模型未配置或相机/麦克风权限未就绪时自动展开显示四张卡片，配置好（模型已配置且相机与麦克风已授权）后自动收起到屏幕底边只露出把手（“配置已就绪 · 四步就绪”），就绪状态变化后恢复自动开合。

## 交付物与目录

| 路径 | 说明 |
| --- | --- |
| `artifacts/ai-is-touching-world-debug.apk` | 已构建的 Debug APK（约 23.20 MB；与 GitHub Release `v1.0.0` 的安装包为同一构建） |
| `artifacts/promo_poster.png` / `artifacts/icon_512.png` | 正式宣传海报（1440×2550）与 512 图标 |
| `android/` | 完整 Android 工程（Kotlin 2.1.0、AGP 8.7.3、Compose Material 3、CameraX、OkHttp、kotlinx.serialization，Gradle Wrapper 8.11.1） |
| `scripts/build-android.ps1` | 一键定位工具链、写 `local.properties`、跑单测、构建并复制 APK |
| `scripts/mock-model-server.mjs` / `scripts/mock-mcp-server.mjs` | 零依赖的 OpenAI 兼容模型 Mock 与 Streamable HTTP MCP Mock |
| `scripts/verify-mocks.mjs` | 启动两个 Mock 并做 HTTP 往返自检（42 项断言） |
| `scripts/compose_branding.py` | 用 Pillow 完成海报中文排版、图标裁切与多密度输出，并合成首页分层美术（背景 + 鲸鱼娘透明立绘） |
| `design/icon_source_v4.jpg` / `design/promo_poster_raw.png` | 图像生成工具产出的无文字源图（图标与海报底图） |
| `design/whale_girl_reach_v3.jpg` / `design/whale_girl_reach_v3_cutout.png` / `design/home_backdrop_raw.jpg` | 首页分层美术源图：按原图只改姿势的鲸鱼娘立绘、去背景透明图与右侧人手水幕背景（参考用的第三方原图与临时请求参数不随仓库提交） |
| `docs/architecture.md` | 架构、数据流、记忆公式、MCP 发现边界、测试策略与已知限制 |
| `openspec/changes/add-ai-senses-android-app/` | 本次变更的 proposal / design / tasks 与六份规格增量 |

## 构建与运行

环境要求：JDK 17、Android SDK（platform 35、build-tools 35.0.0 与 34.0.0）、Gradle 使用项目自带 Wrapper。

```powershell
# 默认依次寻找 $env:JAVA_HOME 与 F:\ai-touching-toolchains\jdk-17，
# $env:ANDROID_HOME / $env:ANDROID_SDK_ROOT 与 F:\ai-touching-toolchains\android-sdk。
powershell -ExecutionPolicy Bypass -File scripts\build-android.ps1

# 只构建 APK（跳过测试）
powershell -ExecutionPolicy Bypass -File scripts\build-android.ps1 -SkipTests

# 自定义工具链路径
powershell -ExecutionPolicy Bypass -File scripts\build-android.ps1 `
  -JdkHome 'F:\ai-touching-toolchains\jdk-17' `
  -AndroidHome 'F:\ai-touching-toolchains\android-sdk' `
  -GradleUserHome 'F:\ai-touching-toolchains\gradle-home'
```

脚本会运行 `:app:testDebugUnitTest` 与 `:app:assembleDebug`，把 APK 复制到 `artifacts/ai-is-touching-world-debug.apk`，并打印大小、SHA-256 与测试统计。

也可以进入 `android/` 直接使用 Gradle Wrapper（需先在 `android/local.properties` 写好 `sdk.dir=`，或让上面的脚本生成）：

```powershell
cd android
.\gradlew.bat :app:testDebugUnitTest --console=plain
.\gradlew.bat :app:assembleDebug --console=plain
```

### 当前 APK

- 文件：`artifacts/ai-is-touching-world-debug.apk`
- 包名 / 版本：`com.aitouchingworld.app`，`versionName 1.0.0`（`versionCode 1`）
- SDK：`minSdk 26`，`targetSdk 35`，`compileSdk 35`
- 大小：`24,323,578` 字节（约 `23.20 MB`）
- SHA-256：`F77C2445F3141A141BF0B09332F74CE61202206655A5A656EB62B94680D0765C`
- 签名：Debug 证书，APK Signature Scheme v2（`apksigner verify` 通过）
- 权限：`INTERNET`、`ACCESS_NETWORK_STATE`、`CAMERA`、`RECORD_AUDIO`、`ACCESS_FINE_LOCATION`、`ACCESS_COARSE_LOCATION`、`QUERY_ALL_PACKAGES`、`BODY_SENSORS`（可选传感器）
- 启动 Activity：`com.aitouchingworld.app.MainActivity`

安装到真机：

```powershell
adb install -r artifacts\ai-is-touching-world-debug.apk
```

首次使用建议顺序：**模型配置 → 传感器 → 能力（扫描 + 添加 MCP）→ 首页长按水幕 AI 键**。

## 使用本地 Mock 服务（无需真实 API Key）

需要 Node 18+，两个脚本都不依赖第三方包。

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

## 权限与隐私

- **API Key 与 MCP Token**：通过 Android Keystore 中的 AES-256-GCM 密钥（`SecureBox`，alias `aitw_master_v1`）加密后存于应用私有 `SharedPreferences`；主模型 Key（`llm_api_key`）与可选的声音分析 Key（`audio_api_key`）分开加密保存；界面与错误信息不显示密钥，异常文本经 `sanitize` 过滤 API Key 与 `Bearer` 片段。
- **音频去向**：配置了声音分析模型时，录音 WAV 只发往该声音分析端点，主模型只收到它的文字结果（转写或声音描述）；未配置时 WAV 随主模型请求发送；关闭“发送语音”后不处理也不发送音频。
- **备份与迁移**：`android:allowBackup="false"`，`dataExtractionRules` 同时禁止云备份与设备迁移，避免密钥与密文一起被带走。
- **记忆文件**：`files/memory.json` 只含文字摘要、位置标签、三个选项、选择与执行结果；不含原始音视频/关键帧/完整音频/坐标/密钥。`files/mcp_servers.json` 只含服务器元数据与工具缓存，Token 单独加密存放。`files/sensor_notes.json` 只保存 AI 解释出的传感器中文名、作用与时间戳。
- **调试报文**：调试模式记录只存于应用内存（最多 30 条），不写入磁盘或日志；记录请求体与响应原文时把 data URL 与 `"data"` 字段中 ≥48 字符的 base64 替换为 `<base64 已省略 N 字符>`，不记录 `Authorization` 头与 API Key；关闭开关即停止记录，可一键清空。
- **传感器 AI 解释**：内置中文词典在本地；AI 解释请求只发送传感器元数据（id、名称、厂商、类型、版本、量程、分辨率、功耗、延迟、是否唤醒、上报模式），不包含位置、画面、语音、记忆或能力目录。
- **相机与麦克风**：在采集页先说明用途再由系统请求；任一被拒都不会在未提示的情况下录制，而是显示原因与返回/重试操作。
- **定位**：被拒仍可采集，但会标注缺少位置并使用“位置未知”；不申请后台定位。
- **缓存媒体**：`cache/captures/<sessionId>/clip.mp4` 等仅用于当次分析与重试；离开结果页、开始新采集或应用启动时清理超过 24 小时的目录。
- **包可见性**：`QUERY_ALL_PACKAGES` 用于枚举全部已安装应用以发现 AI 助手、MCP 声明与内置能力；本项目定位为侧载/原型，**上架应用商店前需重新评估该权限**（可能需改为 `<queries>` 白名单并接受扫描范围缩小）。
- **网络安全**：默认禁止明文流量，仅 `localhost`、`127.0.0.1`、`10.0.2.2` 允许 HTTP；模型与 MCP 服务器只接受 HTTPS（或上述本机调试地址）；OkHttp 不启用日志拦截器，不跟随重定向。
- **不使用** Root、Shizuku、Accessibility、通讯录、短信、全盘存储权限。

## MCP 与 AppFunctions 限制

- 仅支持 **Streamable HTTP 单端点**（`POST /mcp`，JSON 或 `text/event-stream` 响应）；不支持 stdio、OAuth 或旧式双端点 SSE。
- 自动发现：
  - 扫描所有已安装应用的导出组件 `metaData`，键名含 `mcp` 且值为 `http(s) URL` 时记为带端点的候选；
  - 通过隐式 Intent 探测 `mcp://probe`、`android.intent.action.MCP`、`mcp` 等声明，从公开字段 `ResolveInfo.filter` 读取命中的 action/scheme（公开 Android SDK 不暴露 `ComponentInfo.intentFilters`，因此无法枚举任意自定义 mcp action）；
  - 带端点的候选必须由用户点击“添加并连接”后才会写入服务器列表；只有声明没有端点的标记为“仅声明，需手动填写端点”，不会假装可直接调用。
- `tools/call` 只在用户点选 `mcp:*` 选项后发出；`isError=true` 或 JSON-RPC 错误视为执行失败并显示原因。
- **Android 16+ AppFunctions**：其他应用声明的 AppFunctions 需要系统特权 `EXECUTE_APP_FUNCTIONS`，普通第三方应用无法枚举或调用；能力页对此有明确说明，不会把它显示为可用工具。
- 内置 Android 能力只来自固定白名单（支付宝乘车码、各钱包、微信、支付宝、美团、大众点评、饿了么、高德地图、滴滴、携程、铁路 12306、淘宝、京东、Google 地图等），并过滤为只保留已安装应用；除支付宝乘车码外以启动目标应用主页为主，URI 启动失败自动回退并在结果中说明。
- 内置目录与扫描到的应用信息不会外发；模型只能看到 `ref`、标题、描述与工具 schema。

## 视觉与品牌资产

- 概念取自《创造亚当》：左侧是数据流中的 AI（鲸鱼娘），右侧是暖金色的人类手掌，中间隔着带涟漪的透明水幕；应用图标与宣传海报为无文字源图 + Pillow 中文排版，48dp 下图标仍可辨识。
- **首页主视觉（2026-12-27 改版）**：深蓝色背景 `res/drawable-nodpi/home_backdrop.jpg`（右侧暖金人手伸向中央水幕、左侧深蓝留白）上，Compose Canvas 实时绘制绿色 `0`/`1` 数字瀑布（34 列随机速度与拖尾、头字符高亮、向右渐隐），绿色只用于数字本身。鲸鱼娘立绘 `res/drawable-nodpi/whale_girl.webp` 以 36 氪那张全身立绘为原图只改姿势（蓝色长发带呆毛、白色女仆发箍、鲸鳍耳饰配蓝蝴蝶结、深蓝女仆装与带小蓝鲸图案的白围裙、蓝宝石领结、大鲸鱼尾巴，角色、画风与质感保持原图，不是 Q 版）；静止时她完全不可见，按住触碰键时由 `WhaleGirlApproach` 从数据流一侧逐列显形、沿弧线摆尾游出并放大，指尖落到水幕触点，`CurtainContact` 给出光带、暖金/青色光斑与涟漪。
- 图像生成工具只产出**无文字**源图：`design/icon_source_v4.jpg`、`design/promo_poster_raw.png`（图标与海报），以及 `design/whale_girl_reach_v3.jpg`、`design/home_backdrop_raw.jpg`（首页分层美术，鲸鱼娘经去背景得到 `design/whale_girl_reach_v3_cutout.png`；用作参考的第三方原图与临时上传参数不随仓库提交）。中文排版与裁切由 `scripts/compose_branding.py`（Pillow）完成：海报主标题“AI 正在触碰世界”、英文小标 `AI IS TOUCHING THE WORLD`、副标“以手机为感官，让 AI 触碰真实世界”、三条特性短句与 CTA“长按水幕 AI 键 · 让 AI 触碰世界”；`compose_home_art()` 输出 `res/drawable-nodpi/home_backdrop.jpg`（1080×1912）与 `res/drawable-nodpi/whale_girl.webp`（1615×1200，保留整张透明画布，不裁切、不做代码级渐隐）。
- 应用内：`res/drawable-nodpi/home_backdrop.jpg`、`res/drawable-nodpi/whale_girl.webp` 供首页分层绘制；`res/drawable-nodpi/promo_poster.png` 作为海报资源保留（首页已不再绘制）；各密度 `mipmap-*/ic_launcher.png`、`ic_launcher_round.png`、`ic_launcher_foreground.png` 与 `mipmap-anydpi-v26/*.xml` 自适应图标。
- 重新生成品牌图（需要 Pillow 与 `C:\Windows\Fonts` 中的字体）：

  ```powershell
  python scripts\compose_branding.py
  ```

## 测试与验证结果

| 项目 | 结果 |
| --- | --- |
| JVM 单测 `:app:testDebugUnitTest` | **20 个测试类、165 个用例，0 失败 / 0 跳过**（报告：`android/app/build/reports/tests/testDebugUnitTest/index.html`） |
| 定向记忆测试 `--tests "*Memory*" --tests "*OptionRanker*"` | 通过 |
| `scripts/verify-mocks.mjs` | **42/42 断言通过**（模型列表、Bearer 401、能力目录三选项、音频/参数拒绝、格式纠正、`/v1/speech_to_text` 鉴权与转写、`/v1/audio/transcriptions` 别名、音频理解 `input_audio` 分支、`analysis=asr_transcript` 主聊天日志、空内容 `?empty=1` 返回 `finish_reason=length`、空能力目录与 `?answer=1` 科普兜底、传感器元数据解释返回 items 与日志、MCP 握手、404 过期、分页 2+1、tools/call、`isError`、未知工具、SSE） |
| `scripts/build-android.ps1` | 退出码 0，产出 `artifacts/ai-is-touching-world-debug.apk` |
| `aapt2 dump badging` / `aapt2 dump resources` | 包名、版本、minSdk/targetSdk、权限、启动 Activity、`drawable/home_backdrop`、`drawable/whale_girl`、`drawable/promo_poster`、各密度图标与自适应图标 XML 均存在 |
| `apksigner verify` | v2 签名校验通过（Android Debug 证书） |
| Manifest 检查 | `QuickCaptureTileService`、`android.app.shortcuts` 元数据存在 |
| 真机端到端验证（一加 11 / Android 16 / API 36） | **通过**，详见下节与 `docs/screenshots/` |
| OpenSpec | `openspec validate add-ai-senses-android-app --strict` 通过 |

### 真机端到端验证结果（2026-12-22）

设备：一加 11（`PHB110`，Android 16 / API 36，1440×3216，序列号 `8b8f27a9`）。本机启动 `mock-model-server.mjs`（8787）与 `mock-mcp-server.mjs`（8788），通过 `adb reverse tcp:8787 tcp:8787` / `tcp:8788 tcp:8788` 让真机以 `127.0.0.1` 访问。

| 步骤 | 真机实际结果 | 证据 |
| --- | --- | --- |
| 安装 | `adb install -r artifacts/ai-is-touching-world-debug.apk` → `Success` | `firstInstallTime=2026-12-22 00:44:37`，`versionName=1.0.0` |
| 首页 | 海报、标题、水幕 AI 键正常渲染；真实显示 `检测到 36 个传感器`、`6 个 AI 助手`、`11 个内置入口` | `docs/screenshots/01_home.png` |
| 模型配置 | 填 `http://127.0.0.1:8787/v1`、`sk-mock`、`mock-multimodal`；点「测试连接」显示 `连接成功，发现 2 个模型` 并出现模型 chips；保存后首页显示 `已就绪 · mock-multimodal` | `docs/screenshots/06_model_test.png`、`07_home_configured.png` |
| 能力扫描与 MCP | 扫描 `498 个已安装包`，识别 `AI 助手 6 · MCP 声明 0 · 内置入口 11`；手动添加服务器 `Mock`（`http://127.0.0.1:8788/mcp`）后显示 `已连接 · 3 个工具`（`metro_gate`、`order_takeout`、`show_groupbuy`）；Mock 日志记录 `initialize`、`tools/list cursor=(none)` 与 `cursor=p2` 分页 | `docs/screenshots/10_mcp_server_card.png` |
| 长按采集 | 长按水幕 AI 键进入采集说明页；点「授权并开始」弹出系统权限面板（摄像头/位置信息/麦克风），授权后进入「待录制」状态：实时预览 + 大号「按住录制」按钮 + `已录 0.0s / 最长 30s`，不再自动开录 | `docs/screenshots/12_capture_intro.png`、`13_permission_dialog.png`、`55_capture_ready.png` |
| 多模态分析 | Mock 模型收到真机请求：`chat: 2 messages, images=4, audio=true, catalog=14`（4 帧画面 + WAV 音频 + 11 内置 + 3 MCP 工具）；结果页显示场景「地铁闸机前」与恰好三张选项卡 | `docs/screenshots/14_after_capture.png` |
| 点选调用 | 点选第一张「让出行助手打开闸机」→ 卡片显示 `已执行成功` 与 `闸机已打开（进站），请通行`，底部显示 `已执行并写入本地记忆`；Mock MCP 日志记录 `tools/call name=metro_gate args={"gate":"entry"}` | `docs/screenshots/15_option_executed.png` |
| 记忆写入 | 记忆页显示 `1` 条记录：`地铁闸机前`、时间桶 `深夜`、真实地理编码位置标签（合肥市蜀山区…）、`Wi-Fi`、三个选项、已选择项与 `MCP 工具 · 成功` 摘要；`最常被选择的能力 mcp:…:metro_gate 1/1 次` | `docs/screenshots/17_memory.png` |
| 隐私/文件核查 | `cache/captures` 为空（原始媒体已清理）；`files/memory.json` 仅文字摘要与位置标签，无音视频/经纬度；`shared_prefs/aitw_secure.xml` 中 `llm_api_key` 为 AES-GCM 密文，`run-as` 全目录 `grep sk-mock` 无命中 | `run-as` 文件检查 |
| 清空记忆 | 点击「清空全部记忆」弹出二次确认 `将删除本机全部 1 条记忆…`；确认后统计归零、显示「还没有本地记忆」，`files/memory.json` 已删除 | `docs/screenshots/18_clear_confirm.png`、`19_memory_empty.png` |
| 补测：权限拒绝 | 重装重置权限后，在采集说明页点「授权并开始」弹出系统权限面板，点「取消」拒绝；应用进入「还缺一个感官」页（`需要相机与麦克风权限` + `重新授权`/`去系统设置授权`/`返回`）；`dumpsys package` 确认 CAMERA/RECORD_AUDIO/定位均 `granted=false`，未创建 `cache/captures` 与 `files/memory.json`，Mock 模型未收到任何请求 | `docs/screenshots/27_permission_dialog_before_deny.png`、`28_permission_denied.png` |
| 补测：模型音频降级重试 | 以 `MOCK_REJECT_AUDIO=1` 启动 Mock 模型后长按采集：首次请求带音频被拒（Mock 日志 `reject audio -> 400 (messages=2, images=4, audio=true)`），应用自动去掉音频重试成功（日志 `chat: 2 messages, images=4, audio=false, catalog=11` 或 `catalog=14`）；结果页出现提示 `模型端点不接受音频，已改用画面与传感器完成分析。` | `docs/screenshots/22_audio_fallback_result.png`、`24_result_with_mcp.png` |
| 补测：MCP 调用失败 | 以 `MOCK_FAIL_TOOL=metro_gate` 启动 Mock MCP 后点选「让出行助手打开闸机」：卡片显示 `执行失败` 与红字 `工具 metro_gate 返回业务错误：参数无效或目标拒绝执行`；Mock MCP 日志 `tools/call name=metro_gate args={"gate":"entry"}` 与 `tools/call metro_gate forced business failure (isError=true)`；`run-as` 读取 `files/memory.json` 记录 `execution.kind=mcp`、`success=false` 及同一错误信息 | `docs/screenshots/25_mcp_failure.png` |
| 补测：独立声音分析（ASR 转写） | 重装新 APK 后配置主模型 `http://127.0.0.1:8787/v1` + `mock-multimodal`，声音分析 URL 同样填 `http://127.0.0.1:8787/v1`（自动解析为 `/v1/speech_to_text`）、声音分析 Key 留空（复用主模型 Key）、模型名 `asr-1.0`；首页模型卡片显示 `声音分析 · asr-1.0 · http://127.0.0.1:8787/v1/speech_to_text`。手动添加 Mock MCP（3 个工具）后采集：Mock 日志先记录 `/v1/speech_to_text model=asr-1.0 bytes=188216 wav=true -> text=请帮我进站，我要坐地铁赶早高峰。`，随后主模型 `chat: 2 messages, images=4, audio=false, analysis=asr_transcript, catalog=3, scene=地铁闸机前`；结果页显示 `地铁闸机前` 与提示 `语音已由语音分析模型（asr-1.0）转写为文字，随画面与传感器一起送给主模型。` | `docs/screenshots/29_home_audio_model.png`、`30_asr_result.png`、`32_audio_model_config.png` |
| 补测：声音分析失败不回退 | 以 `MOCK_ASR_FAIL=1` 启动 Mock 模型后采集：Mock 日志 `/v1/speech_to_text forced failure -> 500 (MOCK_ASR_FAIL=1)`，随后主模型 `chat: 2 messages, images=4, audio=false, analysis=none, catalog=3`（没有回退把 WAV 发给主模型）；结果页显示 `声音分析模型调用失败（声音分析服务暂时不可用（HTTP 500）：mock speech analysis failure），本次只依据画面与传感器判断。` | `docs/screenshots/31_asr_failure_result.png` |
| 补测：音频理解模式（环境声） | 把声音分析 URL 改为 `http://127.0.0.1:8787/v1/chat/completions`、模型名 `mock-omni` 后采集：Mock 日志 `audio understanding: plain-text description (messages=1, images=0) -> 环境声：持续的地铁铁轨摩擦声与报站提示音，夹杂人群嘈杂；人声：有人提到“进站”“赶早高峰”，语气匆忙。`，随后主模型 `chat: 2 messages, images=4, audio=false, analysis=audio_description, catalog=3`；结果页显示 `声音已由音频理解模型（mock-omni）分析为文字，随画面与传感器一起送给主模型。` | `docs/screenshots/33_audio_understanding_result.png` |

说明：真机系统（ColorOS / Android 16）禁止 shell 用户执行 `pm grant`、`pm revoke` 与 `pm clear`（`Neither user 2000 nor current process has GRANT/REVOKE_RUNTIME_PERMISSIONS`、`CLEAR_APP_USER_DATA`），因此权限均通过真实系统权限弹窗授予；补测权限拒绝分支时，通过卸载重装 APK 重置运行时权限，再由 adb 在系统权限面板点「取消」（等同用户拒绝）触发。验证期间曾临时切换系统输入法以完成 `adb input text`，结束后已恢复原输入法（`com.tencent.wetype/.plugin.hld.WxHldService`）。补测声音分析链路时，全新安装后拒绝了 ColorOS「读取应用列表」权限，能力扫描只看到 1 个已安装包、内置入口为 0，因此通过手动添加 Mock MCP 服务器提供 3 个工具进入能力目录（首次安装出现的「安装增强防护」与锁屏密码确认由用户本人在手机上完成）。

### 真机补测：调试报文、传感器中文与科普兜底（2026-12-25 凌晨）

设备同上（一加 11，`8b8f27a9`，Android 16 / API 36）。安装新构建的 Debug APK（`adb install -r` 直接 `Success`，沿用原配置：主模型 `mock-multimodal`、声音分析 `asr-1.0` 指向 `http://127.0.0.1:8787/v1/speech_to_text`、36 个传感器其中 16 个不在内置词典中），Mock 模型（8787）经 `adb reverse` 访问。

| 步骤 | 真机实际结果 | 证据 |
| --- | --- | --- |
| 传感器中文词典 | 感官页卡片显示中文名与作用说明（如“加速度计 / bmi26x Accelerometer Non-wakeup / 测量三个方向的…”、“重力传感器”、“线性加速度传感器”），顶部提示“有 16 个传感器不在内置词典中”与“让 AI 解释未知传感器（16 个）”按钮 | `docs/screenshots/34_sensors_chinese.png` |
| AI 解释未知传感器 | 点击后 Mock 日志 `sensor explain: sensors=16 -> items=…`（如 `qti.sensor.lux_aod=环境光检测`、`android.sensor.device_orientation=设备朝向`、`free_fall=跌落检测`），页面显示“已缓存 16 个 AI 解释”、按钮变为“重新让 AI 解释未知传感器（16 个）”；滚动到厂商传感器卡片显示“环境光检测 + AI 解释标签 + qti.sensor.lux_aod + 厂商扩展的环境光传感器…” | `docs/screenshots/35_sensor_ai_explain.png`、`36_sensor_ai_card.png` |
| 调试页 | 模型页底部“调试模式与提示词 → 打开调试与提示词”进入调试页：默认开启的调试开关、可编辑的主模型系统提示词（预填内置默认）、最近报文列表（已记录传感器解释请求 1 条） | `docs/screenshots/37_debug_screen.png` |
| 自定义提示词生效 | 在提示词中加入 ASCII 标记 `ZZZ` 并保存（胶囊变“自定义”，提示“已保存自定义提示词，后续分析生效”）；回首页长按采集分析成功（结果页“地铁闸机前”，Mock 日志 `chat: 2 messages, images=4, audio=false, analysis=asr_transcript, catalog=11, scene=地铁闸机前, options=(none), answer=(none)`）；回到调试页展开“主模型分析”记录，屏幕上可见请求体开头为 `{"role":"system","content":"…用户主动长按 ZZZ 了“AI 键”…"}`，证明自定义提示词原样进入请求（该屏文字以界面检查确认，未单独另存截图） | `docs/screenshots/38_prompt_custom.png` |
| 报文脱敏与响应 | 调试页展开“主模型分析”记录：请求报文含系统/用户消息与 4 帧图片，base64 均显示为 `<base64 已省略 6404 字符>` 等占位，响应报文含 `choices[0].message.content`；请求与页面均无 `sk-mock`/API Key | `docs/screenshots/39_debug_trace.png` |
| 恢复默认提示词 | 点击“恢复默认”后胶囊变“内置默认”，状态“已恢复默认提示词”；`run-as` 读 `shared_prefs/aitw_settings.xml` 确认 `customSystemPrompt` 为空串、`debugMode` 仍为 `true`、文件中搜不到 `ZZZ` | UI dump 与 `run-as grep` |
| 科普兜底回答 | 以 `MOCK_ANSWER_FALLBACK=1` 重启 Mock 后长按采集：结果页场景卡下方出现“观察与科普”卡片（胶囊“无合适工具时的回答”，标题“此刻看到的事物”，正文“眼前没有需要调用工具处理的事项，AI 把看到的内容记下来并做了简单描述。”），选项区标题为“没有匹配到合适的工具 · 点选只会把这一刻记入本地记忆”，三张卡片均为“只记下这一刻 / 本地兜底”；Mock 日志 `chat: 2 messages, images=4, audio=false, analysis=asr_transcript, catalog=11, scene=地铁闸机前, options=(none), answer=此刻看到的事物` | `docs/screenshots/40_answer_fallback.png` |
| 失败页调试入口（空内容） | 以 `MOCK_EMPTY=1` 重启 Mock 后长按采集：Mock 日志 `empty content -> 200 (finish_reason=length)`；失败页显示“模型返回了空内容（finish_reason=length）”与响应技术摘要，并提供“查看调试日志（请求/响应报文）”按钮 | `docs/screenshots/41_failure_page.png` |
| 失败记录可查 | 从失败页点“查看调试日志”进入调试页（最近报文 7 条），展开最新主模型分析记录：请求尾部 4 帧图片均显示 base64 占位，“响应报文”显示 `{"choices":[{"message":{"role":"assistant","content":""},"finish_reason":"length"}],"usage":{…全 0}}` | `docs/screenshots/42_failure_trace.png` |

### 真机补测：首页改版（2026-12-27）

设备同上（一加 11，`8b8f27a9`，Android 16 / API 36，1440×3216）。安装新构建的 Debug APK（`adb install -r` 直接 `Success`，沿用设备上已有配置：主模型 `DeepSeek-Flash`、模型 URL `https://api.minimax.cn/v1`、声音分析 `asr-1.0`、36 个传感器、29 条本地记忆）。本轮仅验证首页界面与长按交互，未调用真实模型端点。

| 步骤 | 真机实际结果 | 证据 |
| --- | --- | --- |
| 已配置首页 | 左侧显示持续流动的绿色 `0`/`1` 数字瀑布，DeepSeek 民间二创鲸鱼娘透明立绘叠加其上（蓝发呆毛、白色女仆发箍、鲸鳍耳饰、深蓝女仆装与带小蓝鲸图案的白围裙、鲸尾，裙摆底部渐隐融入瀑布）；右侧暖金人手与水幕清晰可见；顶部“AI 正在触碰世界”与“无服务端 · 数据只在本机”不被遮挡；触碰键位于屏幕中下部（约 63% 屏高处），紧贴底部收起把手上方 | `docs/screenshots/43_home_whale_drawer_collapsed.png` |
| 四步就绪自动收起 | 已配置且相机/麦克风已授权时，抽屉自动收起到屏幕底边、只露出居中把手：绿色向上箭头 + “配置已就绪 · 四步就绪” | `docs/screenshots/43_home_whale_drawer_collapsed.png` |
| 按住靠近动效 | 在触碰键上 `input swipe` 长按约 650 ms 时截屏：鲸鱼娘明显放大、变亮并靠向水幕与人类手掌，中心小字变“正在触碰”，说明文字变金色“触碰中 · 鲸鱼娘正从数字瀑布里游向你…”，外圈出现金色进度环；长按结束后进入录制页（“录制中 已录 2.4s / 6s”） | `docs/screenshots/44_home_touching_approach.png`、`44b_home_after_longpress.png` |
| 上滑展开抽屉 | 在底部箭头上向上滑：抽屉跟随手指上移并吸附为展开态，箭头（已旋转为向下）位于面板顶端，四张就绪卡片（模型 `已就绪 · DeepSeek-Flash` / 感官 `检测到 36 个传感器` / 能力 `0 个 MCP 工具 · 6 个 AI 助手` / 记忆 `33 条本地记忆`）与脚注完整显示；页面内容随抽屉上移，触碰键与说明文字停在抽屉上方 | `docs/screenshots/45_home_drawer_manual_expand.png` |
| 未配置自动展开 | 用 `run-as` 临时把 `shared_prefs/aitw_settings.xml` 中的 `apiUrl` 置空并重启应用：抽屉自动处于展开态（金色向下箭头 + “四步就绪 · 待配置”），显示四张卡片（模型 `未配置`、感官 `检测到 36 个传感器`、能力 `0 个 MCP 工具 · 6 个 AI 助手`、记忆 `33 条本地记忆`），长按提示变“模型尚未配置：长按会先带你完成配置”；验证后已写回原 XML 并重启，`run-as` 确认 `apiUrl=https://api.minimax.cn/v1` 已恢复，重启后首页恢复为只露出箭头的收起态“配置已就绪 · 四步就绪” | `docs/screenshots/46_home_unconfigured_drawer_auto_expanded.png` |

### 真机补测：鲸鱼娘改姿势、去绿与触碰动效（2026-12-27，第二轮）

同一设备。安装本轮新构建的 Debug APK（`adb install -r` 直接 `Success`，沿用设备上已有配置：主模型 `DeepSeek-Flash`、声音分析 `asr-1.0`、36 个传感器、29 条本地记忆）；APK 24,085,455 字节、SHA-256 `781AE5956134A7D0912C1F8921511A36F4754FF444BA26E9E7B60025584A369E`；JVM 单测 20 个测试类、165 个用例、0 失败。本轮只验证首页界面、长按动效与图标，未调用真实模型端点。

| 步骤 | 真机实际结果 | 证据 |
| --- | --- | --- |
| 静止首页 | 深蓝色背景与右侧暖金人手、水幕清晰；绿色只出现在左侧 0/1 数字瀑布里，背景与角色不再泛绿；鲸鱼娘完全不可见；触碰键在屏幕中下部，四步就绪抽屉收起到底部、只露出向上箭头与“配置已就绪 · 四步就绪” | `docs/screenshots/47_home_rest.png` |
| 按住 · 显形游出 | 在触碰键上 `input swipe` 长按，约 400 ms 时截屏：鲸鱼娘已在左侧数字流里显形（周围有汇聚的数字与青色辉光），身体带摆尾波动，正朝水幕游去；中心小字“正在触碰”、金色进度环出现 | `docs/screenshots/48_home_hold_400ms.png` |
| 按住 · 靠近 | 约 750 ms 时截屏：鲸鱼娘明显放大并靠向水幕，指尖接近水幕触点 | `docs/screenshots/49_home_hold_750ms.png` |
| 按住 · 触到水幕 | 约 1050 ms 时截屏：指尖落在水幕涟漪中心，与右侧人手隔水幕相触，触点出现光带、暖金/青色光斑与椭圆涟漪 | `docs/screenshots/50_home_hold_1050ms.png` |
| 长按结束进入采集页 | `input swipe` 长按 1600 ms、约 2.6 秒后截屏：已离开首页进入采集页的「待录制」状态（`已录 0.0s / 最长 30s`、大号“按住录制”按钮），说明 600 ms 触发 + 560 ms 动效后确实进入采集 | `docs/screenshots/52_after_longpress.png`、`55_capture_ready.png` |
| 应用图标 | 系统“应用详情”页显示新的启动图标：同一角色的半身像、深蓝底，圆形自适应图标没有方形接缝 | `docs/screenshots/51_app_icon_settings.png` |

### 真机补测：按住录制、松开结束（2026-12-27，第三轮）

同一设备。安装本轮新构建的 Debug APK（`adb install -r` 直接 `Success`，沿用设备原配置：主模型 `DeepSeek-Flash`、模型 URL `https://api.minimax.cn/v1`、声音分析 `asr-1.0`、36 个传感器）；APK 24,313,852 字节、SHA-256 `BF5FA602D9B382C1550C4056B24DF84CCA4B89A0847B3DBBA6BD179209B2358D`；JVM 单测 20 个测试类、165 个用例、0 失败。

| 步骤 | 真机实际结果 | 证据 |
| --- | --- | --- |
| 采集页待录制 | 授权后相机绑定完成即停在「待录制」：顶部 `待录制`、`已录 0.0s / 最长 30s`，实时预览 + 大号青色「按住录制 / 最长 30s」圆钮 + 「取消」，**不会自动开始录制** | `docs/screenshots/55_capture_ready.png` |
| 按住录制中 | 按住圆钮约 1.6 秒时截屏：按钮变金色「松开发送 1.6s / 30s」，顶部 `录制中`、`已录 1.6s / 最长 30s`，提示“松开手指结束录制 · 正在同步采样全部传感器与定位” | `docs/screenshots/56_capture_recording.png` |
| 松开即结束 | 按住 4 秒后松手：随即离开采集页进入「触碰结果」，显示“正在把画面与传感器交给模型…” | `docs/screenshots/57_capture_released.png` |
| 过短丢弃 | 按住不足 0.4 秒松手：片段被丢弃、不发模型请求，页面提示“这次太短了，至少按住 1 秒”并回到「待录制」（计时归零） | `docs/screenshots/58_capture_too_short.png` |
| 达到上限自动结束 | 一路按住 33 秒：第 30 秒达上限自动停止并进入分析页（“正在用声音分析模型处理音频…”） | `docs/screenshots/59_capture_cap_reached.png` |
| 完整链路 | 临时把设备端点指向本机 Mock（`adb reverse tcp:8787`），按住 5 秒松手：音频先经 `asr-1.0` 转写（页面显示“语音已由语音分析模型（asr-1.0）转写为文字…”），主模型给出场景「地铁闸机前」（置信度 86%）与三个选项（打开支付宝乘车码 / 打开美团看团购 / 打开大众点评）；验证后已把 `apiUrl`、`audioApiUrl` 写回 `https://api.minimax.cn/v1` 与 `https://api.minimax.cn/v1/speech_to_text` 并重启确认 | `docs/screenshots/60_analysis_result.png` |

> 注：`55_capture_ready.png`、`56_capture_recording.png`、`58_capture_too_short.png` 已在第六轮按新版“同位置半透明触碰键”界面重拍，表内描述保留第三轮当时的界面记录。

### 真机补测：底部抽屉改版（2026-12-27，第四轮）

同一设备。安装本轮新构建的 Debug APK（`adb install -r` 直接 `Success`，沿用设备原配置：主模型 `DeepSeek-Flash`、模型 URL `https://api.minimax.cn/v1`、声音分析 `asr-1.0`、36 个传感器）；APK 24,478,227 字节、SHA-256 `418B08D32C2CA67B65C151F935E61A1ECC3FB6F6C1CFA5841A1F9AB83A4FA017`；JVM 单测 20 个测试类、165 个用例、0 失败。设备密度被覆盖为 640（逻辑屏 360×804dp），坐标按 4 px/dp 换算。

| 步骤 | 真机实际结果 | 证据 |
| --- | --- | --- |
| 收起态把手 | 已配置且相机/麦克风已授权时，抽屉贴底收起、只露出居中把手：绿色向上箭头 + “配置已就绪 · 四步就绪”，面板有独立背景与圆角顶边；触碰键与说明文字紧贴在把手上方：说明底板下沿 y≈706dp、把手上沿 y≈722dp（间距约 16dp），页面标题完整可见 | `docs/screenshots/43_home_whale_drawer_collapsed.png`、`47_home_rest.png` |
| 向上滑展开 | 在箭头上 `input swipe 720 2987 → 720 2400`（约 590 px / 280 ms）：抽屉跟随手指上移并吸附为展开态，箭头（已旋转为向下）位于面板顶端，四张就绪卡片（模型 `已就绪 · DeepSeek-Flash` / 感官 `检测到 36 个传感器` / 能力 `0 个 MCP 工具 · 6 个 AI 助手` / 记忆 `33 条本地记忆`）与脚注完整显示；页面内容随抽屉一起上移（396dp），触碰键与说明文字停在展开抽屉上方（说明底板下沿与抽屉顶间距约 11dp） | `docs/screenshots/45_home_drawer_manual_expand.png`、`54_drawer_manual_expand.png` |
| 向下滑收起 | 展开态下在顶端箭头上直接向下滑（`input swipe 720 1359 → 720 1900`，260 ms）：抽屉跟随手指下移并吸附回收起态，箭头 bounds 由 `[660,1323][780,1443]` 回到 `[660,2927][780,3047]`，触碰键 bounds 回到 `[232,1528][1208,2504]`（与初始收起态一致） | `uiautomator dump` |
| 未配置自动展开 | 用 `run-as` 临时把 `aitw_settings.xml` 中 `apiUrl` 置空并重启：抽屉自动处于展开态（金色向下箭头 + “四步就绪 · 待配置”），四张卡片显示 模型 `未配置` 等，页面内容同样随抽屉上移；验证后已写回原 XML 并重启，`run-as` 确认 `apiUrl=https://api.minimax.cn/v1` 恢复 | `docs/screenshots/46_home_unconfigured_drawer_auto_expanded.png` |

本轮顺带修正两处就绪卡片文案：感官卡片不再重复“定位已授权 · 定位已授权”（已授权时只显示“相机、麦克风、定位已授权”，未授权时补“采集时缺少位置”），模型卡片详情去掉被 `maxLines=2` 截断后悬空的分隔符（只保留“声音分析 · asr-1.0”）。

### 真机补测：长按连贯录制（2026-12-28，第五轮）

同一设备。安装新构建的 Debug APK（`adb install -r` 直接 `Success`）；APK 24,478,227 字节、SHA-256 `D83FED0F735158CB64D90277CF24A9C978EBD01F2F89751F647D4809D9B0D28F`；JVM 单测 20 个测试类、165 个用例、0 失败。分析链路用本机 Mock（`node scripts\mock-model-server.mjs` + `adb reverse tcp:8787 tcp:8787`），并临时用 `run-as` 把 `apiUrl`/`audioApiUrl` 指向 `http://127.0.0.1:8787/v1`；验证后已写回原 XML（`https://api.minimax.cn/v1` 与 `https://api.minimax.cn/v1/speech_to_text`）、重启并用 `run-as cat` 确认，Mock 进程已停止。手势用 `input motionevent DOWN/UP` 模拟持续按住与抬起（`input swipe` 是一次性完成的手势，测不了“按住不放”）。

| 步骤 | 真机实际结果 | 证据 |
| --- | --- | --- |
| 长按不放直接开录 | 在触碰键中心（720,2016）`input motionevent DOWN` 后一直不抬起：约 1.2 秒已进入采集页并显示“正在开始录制… / 松开发送 0.0s / 30s”，之后保持按住，dump 显示“录制中 / 已录 9.3s / 最长 30s / 松开手指结束录制 · 正在同步采样全部传感器与定位”，全程没有再按第二次按钮 | `docs/screenshots/61_continuous_hold_recording.png` |
| 松手即结束并分析 | 同一手势 `input motionevent UP` 抬起手指：约 2.5 秒后已进入结果路由，先显示“正在把画面与传感器交给模型…”，随后场景「地铁闸机前」86% 与三个选项、ASR 转写提示可见 | `docs/screenshots/62_continuous_hold_analysis.png` |
| 松手过快仍按过短丢弃 | 再次 `DOWN` 后约 1.75 秒就 `UP`：页面提示“这次太短了，至少按住 1 秒”并停在“待录制”，没有自动重录（`uiautomator dump` 见 待录制 / 这次太短了，至少按住 1 秒 / 按住录制） | 无截图（dump 文本） |
| 原有录制按钮仍可用 | 在上述“待录制”页用 `input motionevent DOWN 720 2476` 按住录制按钮约 2.4 秒：dump 显示“录制中 / 已录 3.9s / 最长 30s”；`UP` 后进入结果页 | 无截图（dump 文本） |

> 注：`61_continuous_hold_recording.png`、`62_continuous_hold_analysis.png` 已在第六轮重拍（采集页改用与首页同位置、半透明的触碰键）；第六轮起待录制态不再有独立底部录制按钮，改为按住同一个触碰键，见下一节。

### 真机补测：采集页复用首页同一个触碰键（2026-12-28，第六轮）

同一设备。安装新构建的 Debug APK（`adb install -r` 直接 `Success`）；APK 24,323,578 字节、SHA-256 `1843CDE375F1B40FFBBDF8C84E7010E97E5014E192D13EB38332A41E9EE9A00A`；JVM 单测 20 个测试类、165 个用例、0 失败。分析链路用本机 Mock（`node scripts\mock-model-server.mjs` + `adb reverse tcp:8787 tcp:8787`），并临时用 `run-as` 把 `apiUrl`/`audioApiUrl` 指向 `http://127.0.0.1:8787/v1`；验证后已写回原 XML（`https://api.minimax.cn/v1` 与 `https://api.minimax.cn/v1/speech_to_text`）、重启并用 `run-as cat` 确认（`hasMinimax=True hasMock=False`），Mock 进程与 `adb reverse` 已清理。说明：第一次连贯按住验证时尚未切到 Mock，结果页向真实端点发出一次分析请求后立即 `force-stop` 中止；其余测试均走 Mock。

| 步骤 | 真机实际结果 | 证据 |
| --- | --- | --- |
| 同一个键、同一位置 | 首页收起态触碰键 bounds 为 `[232,1528][1208,2504]`；长按延续进入采集页后，半透明触碰键（content-desc “按住录制，松开结束”）bounds 仍为 `[232,1528][1208,2504]`，屏幕位置完全一致 | `uiautomator dump`、`docs/screenshots/55_capture_ready.png`、`61_continuous_hold_recording.png` |
| 半透明覆盖相机预览 | 采集页不再有底部独立录制按钮，改为同一个水幕触碰键（`alpha = 0.72`）覆盖在相机预览上；待录制显示“01 / 触碰”，录制中显示“9.2s / 30s”与“松开发送”，金色进度弧随已录时长/上限推进；说明文字移到键下方的半透明底板（“按住触碰键开始录制，松开结束” / “松开手指结束录制 · 正在同步采样全部传感器与定位”）；底部只保留“取消”与会话标签（截屏里相机预览为黑色是 screencap 抓不到相机 surface，与本机前几轮一致） | `docs/screenshots/55_capture_ready.png`、`56_capture_recording.png`、`61_continuous_hold_recording.png` |
| 连贯按住直接开录 | 在触碰键中心（720,2016）`input motionevent DOWN` 后不抬起：1.3 秒 dump 显示“录制中 / 已录 0.9s / 最长 30s / 0.9s / 30s / 松开发送 / 按住录制，松开结束 bounds [232,1528][1208,2504]”；4.3 秒 dump 显示“已录 9.2s / 9.2s / 30s / 松开发送”，全程没有再按第二个按钮 | `docs/screenshots/61_continuous_hold_recording.png` |
| 松手即结束并分析 | 同一手势 `UP` 后进入结果路由，经 Mock 完成分析：场景「地铁闸机前」86% + 三个选项（打开支付宝乘车码 / 打开美团看团购 / 打开大众点评）；另测 3.5 秒连贯按住后松手同样得到该结果页（dump 3.6s / 录制中 → 场景判断 置信度 86%） | `docs/screenshots/62_continuous_hold_analysis.png` |
| 过短丢弃 | 首页 `DOWN` 约 1.5 秒就 `UP`：片段被丢弃、不发模型请求，停在采集页“待录制”（`已录 0.0s / 最长 30s`），键仍位于 `[232,1528][1208,2504]` 显示“01 / 触碰”，键下提示“这次太短了，至少按住 1 秒” | `docs/screenshots/58_capture_too_short.png` |
| 待录制态手动按住同一个键 | 在“待录制”页 `DOWN 720 2016` 按住同一个触碰键约 2.6 秒：dump 显示“录制中 / 已录 4.1s / 最长 30s / 4.1s / 30s / 松开发送”，键 bounds 不变；`UP` 后经 Mock 进入结果页 | `docs/screenshots/56_capture_recording.png` |

### 真机未覆盖项

以下分支未在真机上逐项执行，仅由 JVM 单测 / Mock 自检 / 代码审查覆盖：

- 相机绑定失败、录制中断（非权限原因）等异常分支；
- 真实第三方模型端点（本次使用本机 Mock 模型与 Mock MCP：包括 Mock 的 `/v1/speech_to_text`、`/v1/audio/transcriptions` 转写与 `input_audio` 音频理解分支；真实的 MiniMax ASR `/v1/speech_to_text` 与通义 Qwen-Omni 等真实音频理解端点未用真实 Key 调用）；
- MCP 自动发现候选的“添加并连接”流程（真机上未发现带 MCP 声明的第三方应用，声明数为 0；手动添加路径已验证）；
- `?sse=1` SSE 响应的真机路径（该开关由 `verify-mocks.mjs` 与 `McpHttpClientTest` 覆盖）、内置 Android 应用/支付宝乘车码深链的点击执行（本次点选的是 MCP 选项）、非默认最长录制上限（15 / 60 秒）下的录制时长；
- 强制停止并重启应用后的持久化回读与 MCP 重连。
- 首页改版的动态细节：绿色 0/1 数字瀑布的连续帧流动（截图仅为静态帧，由 `withFrameNanos` 时钟驱动）、按住中途松手后鲸鱼娘退回数字流并消失的回退动画（480 ms）、就绪状态由“已就绪”变为“未就绪”时抽屉从收起自动重新展开的逆转（只实测了初始未配置时自动展开，逆转由 `LaunchedEffect(readinessComplete)` 保证）、抽屉展开态在 1.3 倍系统字体下的显示效果、底部抽屉跟手拖动过程中的中间帧（只截取了收起/展开两个稳态；上滑展开、下滑收起两种手势由 `input swipe` 模拟）。
- 长按连贯录制只实测了按住约 9 秒后松手（正常出结果）与约 1.75 秒就松手（过短丢弃）：连续按住到最长 30 秒上限自动结束且手指仍按着的情形（复用按钮路径已验证的 `requestStop` 逻辑）、按住中途用第二根手指点“取消/关闭”的路径未在真机逐项实测。
- 真实第三方模型端点在调试模式/自定义提示词/传感器解释/科普兜底上的表现（本轮全部使用本机 Mock：科普兜底由 `MOCK_ANSWER_FALLBACK=1` 触发、空内容失败由 `MOCK_EMPTY=1` 模拟；真实大模型生成的传感器释义与科普内容质量未评估）；调试模式关闭后不记录、30 条上限淘汰由 JVM 单测（`DebugTraceStoreTest`）覆盖，未在真机压测超过 30 条时的滚动表现；自定义提示词只验证了 ASCII 短标记能进入请求，未验证复杂多行中文提示词在真机输入法下的完整编辑交互；能力目录为空时不再直接失败并走 answer 兜底的成功路径（已移除拦截，由 `ScenePromptBuilderTest.emptyCatalogAsksForAnswerInsteadOfOptions` 与 `verify-mocks.mjs` 覆盖）未在真机清空能力目录实测（真机兜底验证时目录内有 11 个内置能力，通过 `MOCK_ANSWER_FALLBACK=1` 让模型返回 `answer` + 空 `options`）。

## 已知取舍

- 模型与 MCP 端点只允许 HTTPS（本机调试地址除外），局域网明文 HTTP 不可用，真机 Mock 推荐 `adb reverse`。
- MCP 自动发现对自定义 mcp action 的覆盖有限（见上），候选端点始终需用户确认才会添加。
- MCP 会话只保存在内存中；进程重启后需重新连接（工具缓存仍在）。
- 解析模型输出的 `arguments` 非对象时置空；模型返回的未知/重复/无标题选项会被丢弃，合法项不足 3 个时用 `local:record_only` 补齐，全部不合法时显示三张兜底卡片。
- 一次触碰只执行一个行动；执行成功后其余卡片禁用。
- 调试记录只存内存（最多 30 条），退出应用即丢失、不写入磁盘日志；请求体截断到 20000 字符、响应截断到 12000 字符（超出会标注原文总长度）。
- 自定义系统提示词只替换主模型场景分析的系统提示词；数据区块、输出 JSON 结构要求与音频感官说明仍由应用追加，传感器解释与声音分析提示词不受影响；留空保存或与默认一致时恢复内置默认。
- 零合法选项时仍展示三张“只记下这一刻”本地兜底卡（保持原有“始终三个可选项”的规格），`answer` 以单独的“观察与科普”卡片展示。
- AI 传感器解释只针对内置词典未收录的传感器，且只发送元数据；结果按传感器 key 缓存在 `files/sensor_notes.json`，可点击按钮重新请求。
- 抽屉处于展开态时直接按住触碰键进入采集页：`onGloballyPositioned` 只在抽屉收起静止态上报键中心 Y，此时采集页回退到默认 `maxHeight - 300dp`，触碰键会跳到收起态位置（未真机验证该边缘组合）；
- 首页鲸鱼娘静止时完全不可见（只有 0/1 数字瀑布），按住触碰键才从数字流里显形、游出并触碰水幕；代价是首屏看不到角色，品牌形象只体现在图标与触碰过程里。如希望静止时保留一个偏暗的远景剪影，可调整 `WhaleGirlApproach` 中 `approach <= 0.002f` 的早退条件。
- 鲸鱼娘立绘按用户确认的 36 氪全身立绘原图只改姿势生成，角色、画风与质感以原图为准；参考用的第三方原图与临时上传参数不随仓库提交，仓库只保留生成结果与去背景结果。立绘画布底部有一只鞋贴着画布边缘，`WhaleGirlApproach` 对图像底部 14% 做运行期渐隐，让下缘溶进数字流而不是露出硬切边。
- 首页主视觉为“静态背景 `home_backdrop.jpg` + 实时 Canvas 数字雨 + 透明立绘 `whale_girl.webp`”，不依赖视频资源；绿色只用于 0/1 数字瀑布，背景保持深蓝；“四步就绪抽屉”的就绪判定只取模型已配置且相机/麦克风已授权（不含能力扫描与记忆），避免冷启动后状态闪烁；`promo_poster.png` 仍作为海报资源随 APK 打包，但首页不再绘制；宣传海报已改用与首页相同的鲸鱼娘角色（以用户确认的 36 氪全身立绘原图只改姿势的立绘为角色参考重绘底图，再经 `compose_branding.py` 重新叠加中文排版）。

## OpenSpec

变更目录：`openspec/changes/add-ai-senses-android-app/`

```powershell
npx.cmd --yes @fission-ai/openspec@2.4.1 validate add-ai-senses-android-app --strict
npx.cmd --yes @fission-ai/openspec@2.4.1 status --change "add-ai-senses-android-app"
```

规格增量包括：`model-gateway`、`sensory-capture`、`mcp-capability-hub`、`local-memory`、`scene-orchestration`、`brand-experience`。任务清单见 `openspec/changes/add-ai-senses-android-app/tasks.md`。功能与验证完成后，可用 `openspec archive add-ai-senses-android-app --yes` 将增量规格归档进 `openspec/specs/`（归档前请确认无进一步修改意见）。

更多实现细节见 [`docs/architecture.md`](docs/architecture.md)。
