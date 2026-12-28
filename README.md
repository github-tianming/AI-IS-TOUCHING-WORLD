# AI 正在触碰世界 · AI-is-touching-world

**以手机为感官，让 AI 触碰真实世界。**

[![GitHub release](https://img.shields.io/github/v/release/github-tianming/AI-IS-TOUCHING-WORLD?label=release)](https://github.com/github-tianming/AI-IS-TOUCHING-WORLD/releases/latest)
![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4)
![OpenSpec](https://img.shields.io/badge/spec-OpenSpec-58E6FF)

一款本地优先的 Android 应用：长按首页水幕 AI 键录制一段带声音的短视频，同时采集全量传感器、定位、时间、电量与网络状态；由你配置的 OpenAI 兼容多模态模型判断此刻场景，给出**恰好三个**可执行选项（没有合适工具时返回「观察与科普」回答）——只有当你点选后，它才会调用 HTTP MCP 工具或拉起 Android 深链。

> 没有账号，没有服务端，没有遥测。API Key 由 Android Keystore 加密保存在本机，原始音视频只在应用私有缓存短暂停留。

<p align="center">
  <img src="docs/screenshots/47_home_rest.png" width="200" alt="首页：数字瀑布、水幕与四步就绪抽屉" />
  <img src="docs/screenshots/50_home_hold_1050ms.png" width="200" alt="长按：鲸鱼娘游出并触碰水幕" />
  <img src="docs/screenshots/61_continuous_hold_recording.png" width="200" alt="采集页：与首页同位置的触碰键" />
  <img src="docs/screenshots/62_continuous_hold_analysis.png" width="200" alt="结果页：三个可执行选项" />
</p>

## ✨ 特性

- **一按到底的录制**：长按首页水幕 AI 键不放，直接延续进采集页自动开录，松手即结束；采集页复用与首页**同一个触碰键、同一屏幕位置**（半透明覆盖在相机预览上），不另设底部录制按钮。不足 1 秒自动丢弃，最长录制上限可选 15 / 30 / 60 秒。
- **恰好三个可执行选项**：多模态模型综合 4 帧画面、声音与传感器判断场景；点选后才执行 MCP 工具或 Android 深链。没有合适工具时返回「观察与科普」卡片，并以本地「只记下这一刻」兜底。
- **声音也能单独理解**：可选配独立声音分析模型——ASR 转写（如 MiniMax `asr-1.0`）或音频理解（OpenAI 兼容 `input_audio`）；失败不回退，不会把录音悄悄发给主模型。
- **把手机的全部感官交出去**：全部可注册传感器同步采样并聚合（min/max/avg/last/count），自带中文名与作用说明；词典未收录的传感器可「让 AI 解释」。另有定位、时间、电量与网络。
- **发现身边的 AI 能力**：扫描已安装应用里的 AI 助手与 MCP 声明，管理 Streamable HTTP MCP 服务器；模型只能看到能力目录中的 ref、标题、描述与 schema。
- **本地记忆**：记录每次展示、选择与执行结果，生成 ≤1200 字的本地画像注入提示词，并按偏好做轻量重排（「你曾选择 N 次」）。
- **可观察、可定制**：调试模式（仅内存、最多 30 条、自动脱敏 base64 与 Key）与自定义系统提示词。
- **有辨识度的首页**：绿色 0/1 数字瀑布与只在按住时显形游出的鲸鱼娘，隔着透明水幕与暖金人手相触；「四步就绪」收进贴底可拖动抽屉，未就绪自动展开、就绪后自动收起。

## 📥 下载安装

| 项 | 值 |
| --- | --- |
| 最新版 | [Releases · v1.0.0](https://github.com/github-tianming/AI-IS-TOUCHING-WORLD/releases/latest) → `ai-is-touching-world-1.0.0.apk` |
| 系统要求 | Android 8.0+（minSdk 26，targetSdk 35） |
| 大小 / SHA-256 | 24,323,578 字节（≈23.2 MB） / `F77C2445F3141A141BF0B09332F74CE61202206655A5A656EB62B94680D0765C` |
| 签名 | Debug 证书（原型 / 侧载取向，可直接安装；首次需允许“安装未知来源应用”） |

```powershell
adb install -r ai-is-touching-world-1.0.0.apk
```

## 🚀 快速上手

1. **配置模型**：在「模型」页填入任意 OpenAI 兼容端点（API URL / API Key / 模型名），可拉取模型列表并「测试连接」；声音分析模型可选，URL 填 `…/speech_to_text`（ASR）或 `…/chat/completions`（音频理解）。
2. **检查感官与能力**（可选）：「感官」页查看传感器中文说明；「能力」页扫描 AI 助手 / MCP 声明，或手动添加一个 HTTP MCP 服务器。
3. **触碰世界**：回到首页，按住水幕 AI 键约 1 秒不放 → 进入采集页自动开录 → 松手 → 等待分析 → 在三个选项里点选一个执行。

## 🏗 技术栈

Kotlin 2.1 · Jetpack Compose (Material 3) · CameraX 1.4 · OkHttp 4.12 · kotlinx.serialization · AGP 8.7 / Gradle 8.11 · minSdk 26 / targetSdk 35

## 🔧 从源码构建

环境：JDK 17、Android SDK（platform 35、build-tools 35.0.0）、Windows PowerShell（脚本为可选；也可直接使用 Gradle Wrapper）。

```powershell
# 定位工具链 → 跑 JVM 单测 → 构建 Debug APK 并复制到 artifacts/
powershell -ExecutionPolicy Bypass -File scripts\build-android.ps1

# 只构建（跳过测试）
powershell -ExecutionPolicy Bypass -File scripts\build-android.ps1 -SkipTests
```

或直接使用 Gradle Wrapper（先在 `android/local.properties` 写入 `sdk.dir=`）：

```powershell
cd android
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
```

脚本的自定义路径参数见 `scripts/build-android.ps1` 头部注释。

## 🧪 本地 Mock 开发（无需真实 API Key）

附带零依赖的 Node 脚本：OpenAI 兼容模型 Mock（含 ASR 转写、音频理解、科普兜底与失败注入）与 Streamable HTTP MCP Mock。

```powershell
node scripts\mock-model-server.mjs   # :8787  模型 Mock
node scripts\mock-mcp-server.mjs     # :8788  MCP Mock
node scripts\verify-mocks.mjs        # 启动两个 Mock 并自检（42 项断言）
```

真机连接：`adb reverse tcp:8787 tcp:8787` 与 `adb reverse tcp:8788 tcp:8788`，应用内模型 URL 填 `http://127.0.0.1:8787/v1`、模型名 `mock-multimodal`、API Key 填任意非空字符串；MCP URL 填 `http://127.0.0.1:8788/mcp`。全部端点、环境变量开关与行为见 [docs/mock-servers.md](docs/mock-servers.md)。

## 📁 项目结构

```
.
├── android/       Android 工程（Kotlin / Compose / CameraX）
├── artifacts/     构建产物：APK、宣传海报、512 图标
├── design/        无文字品牌源图（图标、海报底图、鲸鱼娘立绘、首页背景）
├── docs/          架构文档、验证记录、Mock 说明、品牌资产说明与真机截图
├── openspec/      OpenSpec 规格增量与变更记录
└── scripts/       构建脚本、Mock 服务、品牌图合成脚本（Pillow）
```

## 🔒 权限与隐私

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

## 📚 文档

| 文档 | 内容 |
| --- | --- |
| [docs/architecture.md](docs/architecture.md) | 模块图、数据流、模型网关与降级、MCP 发现边界、记忆公式、品牌资产管线、常用命令 |
| [docs/verification.md](docs/verification.md) | 单测与 Mock 自检结果、各轮真机验证记录与未覆盖项 |
| [docs/mock-servers.md](docs/mock-servers.md) | 本地 Mock 模型 / MCP 的全部端点、环境变量开关与行为 |
| [docs/brand-assets.md](docs/brand-assets.md) | 视觉概念、首页分层主视觉与品牌资产生成 |
| [docs/limitations.md](docs/limitations.md) | MCP / AppFunctions 能力边界与已知取舍 |
| [openspec/changes/add-ai-senses-android-app/](openspec/changes/add-ai-senses-android-app/proposal.md) | 本次变更的 proposal / design / tasks 与规格增量 |
| [docs/screenshots/](docs/screenshots/) | 55 张真机截图 |

宣传海报见 [artifacts/promo_poster.png](artifacts/promo_poster.png)。

## 🧭 已知限制

- **原型 / 侧载取向**：未做应用商店上架适配（`QUERY_ALL_PACKAGES` 用于发现已安装的 AI 助手与 MCP 声明）；APK 为 Debug 证书签名。
- **网络安全**：模型与 MCP 端点默认只允许 HTTPS；仅 `localhost` / `127.0.0.1` / `10.0.2.2` 允许 HTTP（真机调试用 `adb reverse`）。
- **MCP 边界**：仅支持 Streamable HTTP 单端点，不支持 stdio、OAuth 或旧式双端点 SSE；会话只保存在内存，进程重启后需重新连接。
- **AppFunctions**：Android 16+ AppFunctions 需要系统特权 `EXECUTE_APP_FUNCTIONS`，普通第三方应用无法枚举或调用，应用内已如实说明。
- **深链回退**：内建能力除支付宝乘车码外以启动目标应用为主，具体深链可能随第三方应用版本变化而失效并自动回退。
- 更多实现取舍见 [docs/limitations.md](docs/limitations.md)。

## 📄 许可

本项目目前未附带开源许可证文件；如需使用请先联系仓库作者。
