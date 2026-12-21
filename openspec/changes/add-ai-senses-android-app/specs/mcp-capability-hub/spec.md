# Spec Delta

## Purpose

定义应用如何发现手机上可被 AI 调用的能力：识别已安装的 AI 助手与声明了 MCP 的应用组件，管理并连接用户配置的 HTTP MCP 服务器，维护工具目录并执行调用，同时把已安装应用的 Android 深链/启动入口作为内置能力提供给模型。

## ADDED Requirements

### Requirement: 发现已安装的 AI 助手
系统 SHALL 扫描设备上已安装的应用，通过已知 AI 助手包名、应用名称中的助手关键词，以及系统默认助手/语音交互角色识别 AI 助手，并展示应用名称、包名与识别依据。扫描 MUST 在后台线程执行，且 MUST NOT 仅因应用未导出 MCP 组件而把它从 AI 助手列表中移除。

#### Scenario: 识别已安装的 AI 助手
- **WHEN** 用户打开“能力”页面且设备安装了 ChatGPT 与豆包
- **THEN** AI 助手列表包含这两个应用的应用名、包名及“已知助手包名”或“名称关键词”等识别依据

#### Scenario: 没有安装 AI 助手
- **WHEN** 设备上没有任何命中规则的 AI 助手应用
- **THEN** 页面显示“未发现 AI 助手应用”，仍展示内置 Android 能力与手动添加 MCP 服务器的入口

### Requirement: 扫描应用声明的 MCP 能力
系统 SHALL 扫描所有已安装应用的导出组件（Activity、Service、Receiver、Provider）的 intent filter 与 meta-data：当 action 或 data scheme 含 `mcp`（不区分大小写），或 meta-data 键名含 `mcp` 且值为 `http(s)` URL 时，记为该应用的 MCP 声明。带 HTTP(S) 端点的声明 SHALL 作为可连接的候选服务器展示；只有组件声明而没有端点的 MUST 标记为“仅声明，需手动填写端点”，不得假装可直接调用。页面 MUST 说明 Android 16+ 的其他应用 AppFunctions 需要系统特权 `EXECUTE_APP_FUNCTIONS`，本应用不会也不能枚举或调用它们。

#### Scenario: 从 meta-data 发现 MCP 端点
- **WHEN** 已安装应用 `com.example.transit` 的导出 Service 声明 meta-data `mcp.endpoint=https://mcp.example.com/mcp`
- **THEN** MCP 发现结果列出该应用与端点，并提供“添加并连接”操作

#### Scenario: 仅发现组件声明
- **WHEN** 某导出 Activity 的 intent filter 使用 `mcp://` scheme，但其清单中没有 HTTP(S) 端点
- **THEN** 结果中该应用标记为“仅声明，需手动填写端点”，不自动向任何地址发起连接

#### Scenario: AppFunctions 可见性说明
- **WHEN** 用户查看 MCP 发现说明
- **THEN** 页面明确写出其他应用的 AppFunctions 无法被普通第三方应用枚举或调用，系统不会把未发现的 AppFunctions 显示为可用工具

### Requirement: 管理 HTTP MCP 服务器
用户 SHALL 能新增、编辑、删除和启用/停用 HTTP MCP 服务器配置，每项包含名称、URL 与可选 Bearer Token；URL 必须为 `https` 或本机开发地址。Token MUST 经 Android Keystore AES-GCM 加密保存且不写入日志或工具缓存；重复的 URL MUST 被拒绝。自动发现的候选端点经用户确认添加后 SHALL 进入同一服务器列表。

#### Scenario: 添加并加密保存服务器
- **WHEN** 用户填写名称“出行助手”、URL `https://mcp.example.com/mcp` 与 Token `tok-secret-1` 并保存
- **THEN** 服务器列表出现该条目，持久化配置中不含 `tok-secret-1` 明文，后续连接在 `Authorization: Bearer` 请求头携带解密后的 Token

#### Scenario: 拒绝重复 URL
- **WHEN** 用户再次添加与现有服务器完全相同的 URL
- **THEN** 系统拒绝保存并提示该 MCP 服务器已存在

#### Scenario: 删除服务器
- **WHEN** 用户删除已连接的服务器
- **THEN** 该服务器及其缓存工具从列表和模型能力目录中移除，其加密 Token 一并删除

### Requirement: 完成 MCP 握手并缓存工具目录
连接已启用服务器时，系统 SHALL 按 Streamable HTTP 方式发送 `initialize`（携带协议版本与客户端信息），记录响应中的协议版本与 `Mcp-Session-Id`，发送 `notifications/initialized`，再调用 `tools/list` 并跟随 `nextCursor` 获取全部分页工具。客户端 MUST 同时支持 `application/json` 与 `text/event-stream` 响应，缓存每个工具的名称、描述与输入 schema，并在界面显示服务器状态、工具数量与失败原因。

#### Scenario: JSON 响应完成握手并列出工具
- **WHEN** 服务器对 `initialize` 返回 JSON 与 `Mcp-Session-Id: s1`，随后 `tools/list` 返回两个工具
- **THEN** 服务器状态变为已连接并显示 2 个工具，后续请求携带 `Mcp-Session-Id: s1`

#### Scenario: SSE 响应解析
- **WHEN** 服务器以 `text/event-stream` 返回 `initialize` 与 `tools/list` 的 JSON-RPC 响应
- **THEN** 客户端从 SSE `data:` 事件中解析匹配请求 ID 的消息并正常完成握手

#### Scenario: 工具分页合并
- **WHEN** 第一次 `tools/list` 返回 `nextCursor: "p2"`，第二次请求携带该游标后返回剩余工具且无游标
- **THEN** 服务器缓存的工具列表包含两页的全部工具且没有重复

#### Scenario: 鉴权失败
- **WHEN** 服务器返回 HTTP 401
- **THEN** 该服务器状态显示为连接失败并提示检查 Token，界面不把旧缓存显示为本次连接成功

### Requirement: 仅在用户选择后调用 MCP 工具
系统 SHALL 只在用户点选某个 MCP 选项后发送 `tools/call`，请求包含工具名与模型生成的参数对象；调用进行期间 MUST 禁用该选项以防重复执行。收到结果后系统 SHALL 解析文本/结构化内容与 `isError` 标志并显示成功摘要或失败原因；若服务器以 HTTP 404 表示会话失效，客户端 MAY 重新握手并重试至多一次。

#### Scenario: 工具调用成功
- **WHEN** 用户点选引用 `mcp:server1:open_gate` 的选项且服务器返回带文本内容且 `isError` 为 false 的结果
- **THEN** 界面显示成功状态与该工具返回的文本摘要，并在本地记忆记录 `success=true`

#### Scenario: 工具返回业务错误
- **WHEN** 服务器返回 `result.isError=true` 及错误文本
- **THEN** 界面显示失败原因，不把该次执行记为成功

#### Scenario: 会话过期
- **WHEN** `tools/call` 返回 HTTP 404 且响应表明会话不存在
- **THEN** 客户端重新执行一次 `initialize` 与 `notifications/initialized`，再重试该 `tools/call` 一次；再次失败则报告错误

#### Scenario: 调用进行中防止重复点击
- **WHEN** 用户点选 MCP 选项后请求尚未返回时再次点击同一选项
- **THEN** 第二次点击被忽略，只会发出一次 `tools/call`

### Requirement: 内置 Android 能力目录
系统 SHALL 按已安装应用动态生成内置 Android 能力目录，至少覆盖支付宝乘车码、系统钱包（华为/小米/OPPO/三星/Google 钱包中已安装者）、微信、支付宝、美团、大众点评、饿了么、高德地图、滴滴出行、携程旅行、铁路 12306、淘宝、京东与 Google 地图；每个条目 MUST 有稳定引用 ID、中文名称、说明、目标包名与可选 URI。未安装应用对应的条目 MUST NOT 出现在能力目录或模型提示词中。执行 URI 失败时 SHALL 尝试启动目标应用，仍失败则返回可见错误。

#### Scenario: 按安装状态生成目录
- **WHEN** 设备安装了支付宝与美团但未安装饿了么
- **THEN** 能力目录包含“支付宝乘车码”“打开支付宝”“打开美团”，不包含“打开饿了么”

#### Scenario: URI 失败时回退启动应用
- **WHEN** 用户点选“支付宝乘车码”选项但 `alipays://` URI 无法被任何 Activity 处理，而支付宝的启动 Intent 可用
- **THEN** 系统改以支付宝启动 Intent 打开支付宝，并记为“已打开（回退到应用主页）”

#### Scenario: 目标应用不可启动
- **WHEN** 用户点选内置 Android 选项时目标应用因被停用或卸载而无法启动
- **THEN** 系统显示“无法打开该应用”并附上系统错误摘要，在本地记忆记录 `success=false`
