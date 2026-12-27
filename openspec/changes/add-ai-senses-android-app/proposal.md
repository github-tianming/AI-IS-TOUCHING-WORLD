# Proposal

## Why

手机已经拥有摄像头、麦克风、定位、姿态、光线、网络与时间等大量感官，但这些信号被割裂在各个 App 里，AI 助手通常只能被动等待一句文字指令。AI-is-touching-world 想验证一个更直接的交互：用户长按 AI 键，把接下来几秒的画面、声音、位置与全量传感器交给多模态模型，让 AI 像《创造亚当》里伸出手指那样“触碰”真实世界，并立刻给出三个可执行的本地能力选项。

同时，这类感知数据高度敏感。产品不设服务端，模型密钥、感知上下文、MCP 凭据与长期记忆全部留在设备本地，才能让“AI 用手机当感官”成为可被普通用户接受的产品。

## What Changes

- 从零建立一个原生 Android 应用（Kotlin + Jetpack Compose），应用名 **AI 正在触碰世界**，包名 `com.aitouchingworld.app`。
- **模型配置**：配置 OpenAI 兼容的多模态模型 API URL、API Key 与模型名；密钥用 Android Keystore 加密保存；支持拉取模型列表与连接测试。
- **感官与采集**：枚举设备全部传感器并展示元数据；长按 AI 键后按住录制一段带声音短视频（按住录、松开结束，时长自由，仅有可配置的最长上限），同时采样全部可注册传感器、GPS/网络定位、时间、电量/网络状态。Quick Settings 磁贴与桌面快捷方式也能触发采集。
- **能力发现与 MCP**：扫描已安装的 AI 助手与声明了 MCP 端点/组件的应用；支持手动添加 HTTP MCP 服务器（Streamable HTTP + 旧式 SSE 端点文档），完成 initialize / tools/list / tools/call；内置按已安装应用动态生成的 Android 深链/启动能力目录。
- **场景理解与三选项**：把视频关键帧、音频（可降级）、位置、时间、传感器摘要、本地记忆画像与可用能力目录发送给多模态模型；解析场景判断与恰好三个可执行选项；用户点选后才执行对应 MCP 工具或 Android Intent，并展示执行结果。
- **本地记忆**：以纯本地文件记录每次展示的三个选项、最终选择、执行结果、场景摘要与位置标签；生成偏好画像写入后续提示词，并对历史证据充分的选项做轻量重排和“你曾选过”标注；支持查看与一键清除。
- **品牌与体验**：建立《创造亚当》式“数据流里的鲸鱼娘 AI 伸出手指，穿过涟漪水幕触碰现实人类”的主视觉；生成应用图标与宣传海报；实现四步就绪清单（模型 → 感官 → 能力 → 记忆）、水幕涟漪 AI 键、深色数据流界面。
- 提供完整的 OpenSpec 规格、单元测试、APK 构建脚本、用于本地验证的 Mock 模型 / Mock MCP 服务器，以及使用说明。

**非目标（本变更明确不做）**：不实现任何自建服务端或云同步；不在用户未点选的情况下自动执行 MCP 工具或跳转外部 App；不绕过 Android 权限模型；不调用需要系统特权 `EXECUTE_APP_FUNCTIONS` 的其他应用 AppFunctions（普通第三方应用无法枚举/调用，界面会如实标注）；不保证第三方 App 内具体二级页面的深链可用性，失败时回退到启动应用。

## Capabilities

### New Capabilities

- `model-gateway`: 多模态模型端点的配置、加密存储、模型发现、连接测试，以及向 OpenAI 兼容接口发起带帧/音频/上下文的请求与降级重试。
- `sensory-capture`: 全量传感器枚举与采样、位置与环境上下文、长按 AI 键/快捷入口录制短音视频及权限降级。
- `mcp-capability-hub`: AI 助手与 MCP 声明发现、HTTP MCP 服务器管理与 JSON-RPC 会话、工具目录与调用、内置 Android Intent 能力目录。
- `local-memory`: 仅存本机的决策记忆、偏好画像、三选项轻量重排与历史标注、记忆查看与清除。
- `scene-orchestration`: 感知上下文与能力目录的提示词构造、场景与三选项解析校验、用户确认后的能力执行与结果反馈。
- `brand-experience`: 四步就绪壳层、长按 AI 键与涟漪水幕交互、图标/海报与统一的视觉语言。

### Modified Capabilities

无。本仓库为全新项目，此前没有已归档的主规格。

## Impact

- **新增工程**：`android/` 下的 Gradle 工程、Kotlin 源码、Compose UI、资源文件与本地单元测试；根目录 `scripts/` 下的构建和本地 Mock 验证脚本；根目录 `README.md` 与海报等交付物。
- **技术依赖**：JDK 17、Android SDK 35、Gradle Wrapper、Kotlin、Jetpack Compose Material 3、CameraX、OkHttp、kotlinx.serialization、Coroutines、AndroidX SplashScreen / Core。
- **权限**：`CAMERA`、`RECORD_AUDIO`、`ACCESS_FINE_LOCATION`、`ACCESS_COARSE_LOCATION`、`INTERNET`、`QUERY_ALL_PACKAGES`（侧载 APK 用于扫描全部应用；应用商店分发需另评）、可选 `BODY_SENSORS`；不申请后台定位、通讯录、短信、存储全盘读写等无关权限。
- **数据与隐私**：模型密钥与 MCP Token 经 Android Keystore AES-GCM 加密；设置、MCP 工具缓存、记忆均为应用私有目录文件；原始音视频仅作本次分析输入，分析结束或离开结果页后清理，不写入长期记忆。唯一网络出站是用户配置的模型端点与已启用的 MCP 服务器。
- **兼容性**：`minSdk 26`（Android 8.0），`targetSdk/compileSdk 35`；无系统相机/麦克风、无定位权限、模型端点不支持音频或 JSON 输出时均有明确的可见降级。
