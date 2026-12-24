package com.aitouchingworld.app

import android.app.Application
import android.content.Context
import com.aitouchingworld.app.data.McpServerStore
import com.aitouchingworld.app.data.MemoryStore
import com.aitouchingworld.app.data.SensorNoteStore
import com.aitouchingworld.app.data.SettingsStore
import com.aitouchingworld.app.platform.AudioWavExtractor
import com.aitouchingworld.app.platform.CaptureFiles
import com.aitouchingworld.app.platform.DebugTraceStore
import com.aitouchingworld.app.platform.EnvironmentSampler
import com.aitouchingworld.app.platform.IntentDispatcher
import com.aitouchingworld.app.platform.LocationSampler
import com.aitouchingworld.app.platform.McpHttpClient
import com.aitouchingworld.app.platform.ModelGateway
import com.aitouchingworld.app.platform.PackageCapabilityScanner
import com.aitouchingworld.app.platform.SecureBox
import com.aitouchingworld.app.platform.SensorCollector
import com.aitouchingworld.app.platform.SpeechClient
import com.aitouchingworld.app.platform.VideoFrameExtractor
import java.io.File

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val secureBox = SecureBox(appContext)
    val settingsStore = SettingsStore(appContext, secureBox)
    val memoryStore = MemoryStore(File(appContext.filesDir, "memory.json"))
    val mcpServerStore = McpServerStore(File(appContext.filesDir, "mcp_servers.json"), secureBox)
    val sensorNoteStore = SensorNoteStore(File(appContext.filesDir, "sensor_notes.json"))
    val debugTraceStore = DebugTraceStore(enabledProvider = { settingsStore.snapshot().debugMode })

    val modelGateway = ModelGateway(traceStore = debugTraceStore)
    val speechClient = SpeechClient(traceStore = debugTraceStore)
    val mcpClient = McpHttpClient()
    val capabilityScanner = PackageCapabilityScanner(appContext)
    val sensorCollector = SensorCollector(appContext)
    val locationSampler = LocationSampler(appContext)
    val environmentSampler = EnvironmentSampler(appContext)
    val intentDispatcher = IntentDispatcher(appContext)
    val frameExtractor = VideoFrameExtractor()
    val audioExtractor = AudioWavExtractor()
    val cacheDir: File = appContext.cacheDir

    init {
        runCatching { CaptureFiles.cleanupExpired(cacheDir, System.currentTimeMillis()) }
    }
}

class AiTouchingApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
