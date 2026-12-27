package com.aitouchingworld.app.ui.capture

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview as CameraPreview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aitouchingworld.app.data.ModelSettings
import com.aitouchingworld.app.data.SettingsStore
import com.aitouchingworld.app.ui.AppViewModel
import com.aitouchingworld.app.ui.CaptureTarget
import com.aitouchingworld.app.ui.components.AppBackground
import com.aitouchingworld.app.ui.components.GlassCard
import com.aitouchingworld.app.ui.components.Pill
import com.aitouchingworld.app.ui.components.PrimaryButton
import com.aitouchingworld.app.ui.components.SecondaryButton
import com.aitouchingworld.app.ui.components.SecondaryScreen
import com.aitouchingworld.app.ui.components.TOUCH_KEY_CENTER_FROM_BOTTOM
import com.aitouchingworld.app.ui.components.TOUCH_KEY_SIZE
import com.aitouchingworld.app.ui.components.TouchKeyVisual
import com.aitouchingworld.app.ui.theme.DataCyan
import com.aitouchingworld.app.ui.theme.Danger
import com.aitouchingworld.app.ui.theme.HumanGold
import com.aitouchingworld.app.ui.theme.Ink
import com.aitouchingworld.app.ui.theme.Ivory
import com.aitouchingworld.app.ui.theme.Muted
import com.aitouchingworld.app.ui.theme.SuccessGreen
import kotlinx.coroutines.delay
import java.util.Locale

private enum class CaptureStage { Intro, Binding, Ready, Recording, Denied, Error }

/** A take shorter than this is discarded, like WeChat's "说话时间太短". */
private const val MIN_CLIP_MS = 1_000L

@Composable
fun CaptureScreen(
    settings: ModelSettings,
    viewModel: AppViewModel,
    onBack: () -> Unit,
    onProceedToResult: () -> Unit,
    holdFromHome: Boolean = false,
    anyPointerDown: State<Boolean>? = null,
    touchKeyCenterY: State<Float?>? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val maxSeconds = settings.maxCaptureSeconds
        .coerceIn(SettingsStore.MIN_CAPTURE_LIMIT_SECONDS, SettingsStore.MAX_CAPTURE_LIMIT_SECONDS)

    val previewView = remember { PreviewView(context) }

    var stage by remember { mutableStateOf(CaptureStage.Intro) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var videoCaptureRef by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var recordingStarting by remember { mutableStateOf(false) }
    var pendingStop by remember { mutableStateOf(false) }
    var discardClip by remember { mutableStateOf(false) }
    var takeActive by remember { mutableStateOf(false) }
    var holdHint by remember { mutableStateOf<String?>(null) }
    var deniedCamera by remember { mutableStateOf(false) }
    var deniedMic by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var recordingStartElapsed by remember { mutableLongStateOf(0L) }
    var recordingRef by remember { mutableStateOf<Recording?>(null) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var cameraBound by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf(false) }
    var autoStarted by rememberSaveable { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var navigated by remember { mutableStateOf(false) }
    var permissionsVersion by remember { mutableIntStateOf(0) }
    var sessionLabel by remember { mutableStateOf("") }

    // Entered by holding the home touch key: while that finger stays on the screen the
    // capture starts on its own and ends when the finger lifts — one continuous gesture,
    // with no second press on the record button. The nav host root tracks whether any
    // pointer is down, so the release still arrives after the screen swap.
    val holdEntry = remember { holdFromHome }
    val continuousHold = holdEntry && (anyPointerDown?.value ?: false)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        permissionsVersion++
        viewModel.refreshPermissions()
    }

    fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Stops the take as soon as the recorder object exists (release may beat the start event). */
    fun stopIfPending() {
        if (!pendingStop) return
        val recording = recordingRef ?: return
        pendingStop = false
        stopping = true
        runCatching { recording.stop() }
    }

    /** Stops the current take; [discard] drops the clip instead of analysing it. */
    fun requestStop(discard: Boolean) {
        if (discard) discardClip = true
        stopping = true
        val recording = recordingRef
        if (recording != null) {
            runCatching { recording.stop() }
        } else {
            pendingStop = true
        }
    }

    /** Ends the take the way releasing the button does: a take under 1s is discarded. */
    fun finishTake() {
        val recorded = if (recordingStartElapsed > 0L) {
            SystemClock.elapsedRealtime() - recordingStartElapsed
        } else {
            0L
        }
        if (recorded < MIN_CLIP_MS) {
            holdHint = "这次太短了，至少按住 1 秒"
            requestStop(discard = true)
        } else {
            requestStop(discard = false)
        }
    }

    fun startRecording() {
        if (recordingStarting || recordingRef != null) return
        val videoCapture = videoCaptureRef
        if (videoCapture == null) {
            stage = CaptureStage.Error
            errorText = "相机尚未就绪，无法开始录制"
            return
        }
        val target: CaptureTarget? = viewModel.prepareCaptureTarget()
        if (target == null) {
            stage = CaptureStage.Error
            errorText = "无法在应用私有缓存中创建录制目录"
            return
        }
        sessionLabel = target.sessionId
        try {
            val outputOptions = FileOutputOptions.Builder(target.clipFile).build()
            var pending = videoCapture.output.prepareRecording(context, outputOptions)
            if (isGranted(Manifest.permission.RECORD_AUDIO)) {
                pending = pending.withAudioEnabled()
            }
            recordingStarting = true
            val recording = pending.start(executor) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> {
                        if (leaving) return@start
                        stage = CaptureStage.Recording
                        recordingStarting = false
                        takeActive = true
                        recordingStartElapsed = SystemClock.elapsedRealtime()
                        elapsedMs = 0L
                        viewModel.markRecordingStarted()
                        stopIfPending()
                    }
                    is VideoRecordEvent.Finalize -> {
                        recordingRef = null
                        recordingStarting = false
                        takeActive = false
                        if (leaving) return@start
                        val durationMs = event.recordingStats.recordedDurationNanos / 1_000_000L
                        val failed = event.error != VideoRecordEvent.Finalize.ERROR_NONE
                        if (discardClip) {
                            // Too short to be worth analysing: drop it and wait for another take.
                            discardClip = false
                            pendingStop = false
                            stopping = false
                            elapsedMs = 0L
                            viewModel.onRecordingFinalized(false, null, durationMs)
                            stage = CaptureStage.Ready
                            return@start
                        }
                        if (failed) {
                            stage = CaptureStage.Error
                            errorText = "录制失败（错误码 ${event.error}）：" +
                                (event.cause?.message?.take(90) ?: "相机或编码器中断")
                            viewModel.onRecordingFinalized(false, errorText, durationMs)
                        } else {
                            viewModel.onRecordingFinalized(true, null, durationMs)
                            navigated = true
                            onProceedToResult()
                        }
                    }
                }
            }
            recordingRef = recording
            stopIfPending()
        } catch (e: SecurityException) {
            stage = CaptureStage.Error
            errorText = "缺少相机或麦克风权限，无法录制"
            viewModel.cancelCapture()
        } catch (e: Exception) {
            stage = CaptureStage.Error
            errorText = "无法开始录制：${e.message.orEmpty().take(100)}"
            viewModel.cancelCapture()
        }
    }

    // The capture page shows the very same touch key as the home page (semi-transparent
    // over the preview), so its press gesture mirrors the home key gesture.
    val haptic = LocalHapticFeedback.current
    val canPress = rememberUpdatedState(stage == CaptureStage.Ready && !stopping && !recordingStarting)
    val pressStart = rememberUpdatedState<() -> Unit> {
        holdHint = null
        startRecording()
    }
    val pressEnd = rememberUpdatedState<() -> Unit> { finishTake() }

    fun bindCamera() {
        if (stage == CaptureStage.Binding || stage == CaptureStage.Recording) return
        stage = CaptureStage.Binding
        errorText = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                val preview = CameraPreview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val recorder = Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.fromOrderedList(
                            listOf(Quality.FHD, Quality.HD, Quality.SD),
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                        )
                    )
                    .build()
                val videoCapture = VideoCapture.withOutput(recorder)
                var bound = false
                for (selector in listOf(CameraSelector.DEFAULT_BACK_CAMERA, CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    try {
                        provider.unbindAll()
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, videoCapture)
                        bound = true
                        break
                    } catch (e: Exception) {
                        // Try the next camera lens.
                    }
                }
                if (!bound) {
                    throw IllegalStateException("无法绑定后置或前置摄像头")
                }
                cameraBound = true
                videoCaptureRef = videoCapture
                stage = CaptureStage.Ready
            } catch (e: Exception) {
                stage = CaptureStage.Error
                errorText = "相机启动失败：${e.message.orEmpty().take(100)}"
                viewModel.cancelCapture()
            }
        }, executor)
    }

    fun handleCancel() {
        if (leaving) return
        leaving = true
        if (stage == CaptureStage.Recording || recordingRef != null) {
            runCatching { recordingRef?.stop() }
            recordingRef = null
        }
        viewModel.cancelCapture()
        onBack()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        permissionsVersion++
        viewModel.refreshPermissions()
        val camOk = grants[Manifest.permission.CAMERA] == true || isGranted(Manifest.permission.CAMERA)
        val micOk = grants[Manifest.permission.RECORD_AUDIO] == true || isGranted(Manifest.permission.RECORD_AUDIO)
        if (camOk && micOk) {
            if (!autoStarted) {
                autoStarted = true
                bindCamera()
            }
        } else {
            deniedCamera = !camOk
            deniedMic = !micOk
            stage = CaptureStage.Denied
        }
    }

    val hasCamera = remember(permissionsVersion) { isGranted(Manifest.permission.CAMERA) }
    val hasMic = remember(permissionsVersion) { isGranted(Manifest.permission.RECORD_AUDIO) }
    val hasLocation = remember(permissionsVersion) {
        isGranted(Manifest.permission.ACCESS_FINE_LOCATION) || isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    LaunchedEffect(permissionsVersion) {
        if (!autoStarted && hasCamera && hasMic &&
            (stage == CaptureStage.Intro || stage == CaptureStage.Denied)
        ) {
            autoStarted = true
            bindCamera()
        }
    }

    LaunchedEffect(stage) {
        if (stage == CaptureStage.Recording) {
            while (!leaving && takeActive) {
                val elapsed = SystemClock.elapsedRealtime() - recordingStartElapsed
                elapsedMs = elapsed
                if (elapsed >= maxSeconds * 1000L) {
                    holdHint = "已达最长 ${maxSeconds} 秒，自动结束"
                    requestStop(discard = false)
                    break
                }
                delay(40L)
            }
        }
    }

    // Holding the home touch key: begin the take as soon as the camera is ready.
    LaunchedEffect(continuousHold, stage) {
        if (continuousHold && stage == CaptureStage.Ready &&
            !recordingStarting && !stopping && recordingRef == null
        ) {
            holdHint = null
            startRecording()
        }
    }

    // Lifting that same finger ends the take, exactly like releasing the record button.
    LaunchedEffect(continuousHold) {
        if (holdEntry && !continuousHold && (stage == CaptureStage.Recording || recordingStarting)) {
            finishTake()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            leaving = true
            runCatching { recordingRef?.stop() }
            recordingRef = null
            runCatching { cameraProvider?.unbindAll() }
            if (!navigated) {
                viewModel.cancelCapture()
            }
        }
    }

    BackHandler { handleCancel() }

    when (stage) {
        CaptureStage.Intro -> {
            SecondaryScreen(
                title = "触碰世界",
                subtitle = "用手机的全部感官，换取此刻的三个行动选项",
                onBack = { handleCancel() }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 24.dp)
                ) {
                    GlassCard(borderColor = DataCyan.copy(alpha = 0.32f)) {
                        Text(
                            text = "相机是 AI 的眼睛、麦克风是 AI 的耳朵、定位是 AI 的方位感，仅用于本次分析。",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ivory
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "点击“授权并开始”后，会依次请求相机、麦克风与定位权限；定位被拒绝仍可继续采集，只是感知里会缺少位置信息。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    GlassCard {
                        Text("本次要做什么", style = MaterialTheme.typography.labelMedium, color = DataCyan)
                        Spacer(Modifier.height(8.dp))
                        PermissionRow("相机", hasCamera, "录制短视频并抽取最多 4 帧画面")
                        PermissionRow("麦克风", hasMic, "录制环境声与语音提示，转 16 kHz WAV")
                        PermissionRow("定位", hasLocation, "获取一次位置并尝试地理编码（可不授予）")
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "其余全部可注册传感器会在录制窗口内同步采样，结束后立即注销；时间、电量、网络同步记录。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    GlassCard {
                        Text("录制与隐私", style = MaterialTheme.typography.labelMedium, color = DataCyan)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "· 按住下方按钮开始录制、松开结束，时长自由；最长 ${maxSeconds} 秒，至少 1 秒\n" +
                                "· 原始 MP4、抽取的帧与 WAV 只保存在应用私有缓存，离开本会话或超过 24 小时即删除\n" +
                                "· 长期记忆只写文字摘要、位置标签与执行结果，不保存音视频与经纬度\n" +
                                "· 当前模型：${settings.model.ifBlank { "未配置" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(
                        text = "授权并开始",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.CAMERA,
                                    Manifest.permission.RECORD_AUDIO,
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(
                        text = "返回",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { handleCancel() }
                    )
                }
            }
        }

        CaptureStage.Denied -> {
            SecondaryScreen(
                title = "还缺一个感官",
                subtitle = "相机与麦克风是录制带声音短片的必要条件",
                onBack = { handleCancel() }
            ) {
                GlassCard(borderColor = Danger.copy(alpha = 0.4f)) {
                    if (deniedCamera && deniedMic) {
                        Text("需要相机与麦克风权限", style = MaterialTheme.typography.titleMedium, color = Ivory)
                    } else if (deniedCamera) {
                        Text("需要相机权限", style = MaterialTheme.typography.titleMedium, color = Ivory)
                    } else {
                        Text("需要麦克风权限", style = MaterialTheme.typography.titleMedium, color = Ivory)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (deniedMic && !deniedCamera) {
                            "麦克风是 AI 的“听觉”所必需的。本应用不会在缺少麦克风权限的情况下悄悄录制无声视频。"
                        } else {
                            "相机是 AI 的“眼睛”所必需的。没有它就无法看到此刻的场景，因此不会开始录制。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted
                    )
                }
                Spacer(Modifier.height(14.dp))
                PrimaryButton(
                    text = "重新授权",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.CAMERA,
                                Manifest.permission.RECORD_AUDIO,
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                )
                Spacer(Modifier.height(10.dp))
                SecondaryButton(
                    text = "去系统设置授权",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        runCatching {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                SecondaryButton(
                    text = "返回",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { handleCancel() }
                )
            }
        }

        CaptureStage.Error -> {
            SecondaryScreen(
                title = "触碰失败了",
                subtitle = "没有生成可分析的片段",
                onBack = { handleCancel() }
            ) {
                GlassCard(borderColor = Danger.copy(alpha = 0.4f)) {
                    Text(
                        text = errorText ?: "录制失败",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Danger
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "原始媒体已清理。可以返回首页再试一次，或检查相机是否被其他应用占用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted
                )
                Spacer(Modifier.height(16.dp))
                PrimaryButton(
                    text = "返回首页",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { handleCancel() }
                )
            }
        }

        CaptureStage.Binding, CaptureStage.Ready, CaptureStage.Recording -> {
            BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Ink)) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )
                // Top bar: close + countdown ring
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.systemBars)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { handleCancel() },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Ink.copy(alpha = 0.55f))
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Ivory)
                    }
                    Spacer(Modifier.weight(1f))
                    Box(contentAlignment = Alignment.Center) {
                        val fraction = (elapsedMs / (maxSeconds * 1000f)).coerceIn(0f, 1f)
                        Canvas(modifier = Modifier.size(58.dp)) {
                            drawCircle(
                                color = Color.White.copy(alpha = 0.22f),
                                style = Stroke(width = 4.dp.toPx())
                            )
                            drawArc(
                                color = HumanGold,
                                startAngle = -90f,
                                sweepAngle = 360f * fraction,
                                useCenter = false,
                                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        Text(
                            text = String.format(Locale.US, "%.1f", elapsedMs / 1000.0),
                            style = MaterialTheme.typography.labelSmall,
                            color = Ivory
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = when {
                                stage == CaptureStage.Recording -> "录制中"
                                stage == CaptureStage.Ready -> "待录制"
                                else -> "准备中"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (stage == CaptureStage.Recording) HumanGold else DataCyan
                        )
                        Text(
                            text = "已录 ${String.format(Locale.US, "%.1f", elapsedMs / 1000.0)}s / 最长 ${maxSeconds}s",
                            style = MaterialTheme.typography.labelSmall,
                            color = Ivory
                        )
                    }
                }

                // The very same touch button as on the home page, at the very same spot
                // (centre Y reported by the home key), only semi-transparent so the camera
                // preview shows through. A press held from the home key simply keeps
                // holding this button; lifting the finger ends the take.
                val density = LocalDensity.current
                val fallbackCenterY = constraints.maxHeight.toFloat() -
                    with(density) { TOUCH_KEY_CENTER_FROM_BOTTOM.toPx() }
                val keyCenterY = touchKeyCenterY?.value ?: fallbackCenterY
                val keyTop = with(density) {
                    (keyCenterY - TOUCH_KEY_SIZE.toPx() / 2f).roundToInt()
                }
                Column(
                    modifier = Modifier
                        .offset { IntOffset(0, keyTop) }
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TouchKeyVisual(
                        progress = when {
                            stage == CaptureStage.Recording -> elapsedMs / (maxSeconds * 1000f)
                            recordingStarting -> 1f
                            else -> 0f
                        },
                        topLabel = when {
                            stage == CaptureStage.Recording ->
                                String.format(Locale.US, "%.1fs / %ds", elapsedMs / 1000.0, maxSeconds)
                            recordingStarting -> "准备中"
                            else -> "01"
                        },
                        mainLabel = if (stage == CaptureStage.Recording) "松开发送" else "触碰",
                        alpha = 0.72f,
                        modifier = Modifier
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    if (!canPress.value) return@awaitEachGesture
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    pressStart.value()
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null || !change.pressed) break
                                    }
                                    pressEnd.value()
                                }
                            }
                            .semantics { contentDescription = "按住录制，松开结束" }
                    )
                    Spacer(Modifier.height(10.dp))
                    // Same translucent plate as the home caption, now carrying the take state.
                    Text(
                        text = when {
                            stage == CaptureStage.Binding && !cameraBound -> "正在启动相机…"
                            stage == CaptureStage.Binding -> "相机已就绪，按住触碰键开始录制"
                            recordingStarting -> "正在开始录制…"
                            stage == CaptureStage.Recording && holdHint == null -> "松开手指结束录制 · 正在同步采样全部传感器与定位"
                            holdHint != null -> holdHint.orEmpty()
                            else -> "按住触碰键开始录制，松开结束"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (stage == CaptureStage.Recording || holdHint != null) HumanGold else Ivory,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Ink.copy(alpha = 0.62f))
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.systemBars)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!hasLocation) {
                        Text(
                            text = "未授予定位权限：本次感知会缺少位置信息，仍可继续采集",
                            style = MaterialTheme.typography.bodySmall,
                            color = HumanGold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Ink.copy(alpha = 0.62f))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    SecondaryButton(
                        text = "取消",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { handleCancel() }
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "会话 ${sessionLabel.ifBlank { "—" }} · 原始片段仅保存在应用私有缓存",
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, description: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = Ivory,
            modifier = Modifier.padding(end = 8.dp)
        )
        Pill(
            text = if (granted) "已授权" else "未授权",
            color = if (granted) SuccessGreen else HumanGold
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            modifier = Modifier.weight(1f)
        )
    }
}

