package com.aitouchingworld.app.data

import android.content.Context
import com.aitouchingworld.app.core.AppJson
import com.aitouchingworld.app.core.UrlPolicy
import com.aitouchingworld.app.platform.SecureBox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
data class SettingsFile(
    val apiUrl: String = "",
    val model: String = "",
    val sendAudio: Boolean = true,
    val maxCaptureSeconds: Int = SettingsStore.DEFAULT_CAPTURE_LIMIT_SECONDS,
    val models: List<String> = emptyList(),
    val audioApiUrl: String = "",
    val audioModel: String = "",
    val debugMode: Boolean = true,
    val customSystemPrompt: String = ""
) {
    /** Applies saved model settings while preserving debug mode, custom prompt and cached models. */
    fun saved(
        apiUrl: String,
        model: String,
        sendAudio: Boolean,
        maxCaptureSeconds: Int,
        audioApiUrl: String,
        audioModel: String
    ): SettingsFile = copy(
        apiUrl = apiUrl,
        model = model,
        sendAudio = sendAudio,
        maxCaptureSeconds = maxCaptureSeconds,
        audioApiUrl = audioApiUrl,
        audioModel = audioModel,
        models = models,
        debugMode = debugMode,
        customSystemPrompt = customSystemPrompt
    )
}

data class ModelSettings(
    val apiUrl: String = "",
    val model: String = "",
    val sendAudio: Boolean = true,
    val maxCaptureSeconds: Int = SettingsStore.DEFAULT_CAPTURE_LIMIT_SECONDS,
    val models: List<String> = emptyList(),
    val hasKey: Boolean = false,
    val audioApiUrl: String = "",
    val audioModel: String = "",
    val hasAudioKey: Boolean = false,
    val debugMode: Boolean = true,
    val customSystemPrompt: String = ""
) {
    val configured: Boolean
        get() = apiUrl.isNotBlank() && model.isNotBlank() && hasKey

    /** True when a dedicated audio-analysis endpoint is configured (used before the main model). */
    val audioConfigured: Boolean
        get() = audioApiUrl.isNotBlank() && audioModel.isNotBlank()
}

class SettingsStore(context: Context, private val secure: SecureBox) {
    private val prefs = context.applicationContext.getSharedPreferences("aitw_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<ModelSettings> = _state.asStateFlow()

    fun snapshot(): ModelSettings = _state.value

    fun apiKey(): String? = secure.get(KEY_API)?.takeIf { it.isNotBlank() }

    /** Dedicated key for the audio-analysis endpoint; null means "reuse the main API key". */
    fun audioApiKey(): String? = secure.get(KEY_AUDIO)?.takeIf { it.isNotBlank() }

    private fun readFile(): SettingsFile =
        runCatching {
            AppJson.decodeFromString(SettingsFile.serializer(), prefs.getString(KEY_PUBLIC, "{}") ?: "{}")
        }.getOrDefault(SettingsFile())

    private fun read(): ModelSettings {
        val file = readFile()
        return ModelSettings(
            apiUrl = file.apiUrl,
            model = file.model,
            sendAudio = file.sendAudio,
            maxCaptureSeconds = file.maxCaptureSeconds
                .takeIf { it in MIN_CAPTURE_LIMIT_SECONDS..MAX_CAPTURE_LIMIT_SECONDS }
                ?: DEFAULT_CAPTURE_LIMIT_SECONDS,
            models = file.models,
            hasKey = !apiKey().isNullOrBlank(),
            audioApiUrl = file.audioApiUrl,
            audioModel = file.audioModel,
            hasAudioKey = !audioApiKey().isNullOrBlank(),
            debugMode = file.debugMode,
            customSystemPrompt = file.customSystemPrompt
        )
    }

    private fun writeFile(file: SettingsFile) {
        prefs.edit()
            .putString(KEY_PUBLIC, AppJson.encodeToString(SettingsFile.serializer(), file))
            .apply()
        _state.value = read()
    }

    /**
     * Saves public settings; a non-blank [newApiKey] replaces the stored key, null/blank keeps the
     * existing one. [audioApiUrl] is the resolved audio-analysis endpoint ("" disables the stage).
     */
    fun save(
        apiUrl: String,
        model: String,
        sendAudio: Boolean,
        maxCaptureSeconds: Int,
        newApiKey: String? = null,
        audioApiUrl: String = "",
        audioModel: String = "",
        newAudioKey: String? = null
    ) {
        if (!newApiKey.isNullOrBlank()) {
            secure.put(KEY_API, newApiKey.trim())
        }
        if (!newAudioKey.isNullOrBlank()) {
            secure.put(KEY_AUDIO, newAudioKey.trim())
        }
        val current = readFile()
        writeFile(
            current.saved(
                apiUrl = UrlPolicy.normalizeBase(apiUrl),
                model = model.trim(),
                sendAudio = sendAudio,
                maxCaptureSeconds = maxCaptureSeconds
                    .takeIf { it in MIN_CAPTURE_LIMIT_SECONDS..MAX_CAPTURE_LIMIT_SECONDS }
                    ?: DEFAULT_CAPTURE_LIMIT_SECONDS,
                audioApiUrl = if (audioApiUrl.isBlank()) "" else UrlPolicy.normalizeBase(audioApiUrl),
                audioModel = if (audioApiUrl.isBlank()) "" else audioModel.trim()
            )
        )
    }

    fun setDebugMode(enabled: Boolean) {
        writeFile(readFile().copy(debugMode = enabled))
    }

    /** Stores "" to fall back to the built-in system prompt. */
    fun saveCustomPrompt(text: String) {
        writeFile(readFile().copy(customSystemPrompt = text.trim()))
    }

    fun saveApiKey(apiKey: String) {
        secure.put(KEY_API, apiKey.trim())
        _state.value = read()
    }

    fun clearApiKey() {
        secure.remove(KEY_API)
        _state.value = read()
    }

    fun clearAudioApiKey() {
        secure.remove(KEY_AUDIO)
        _state.value = read()
    }

    fun cacheModels(models: List<String>) {
        val current = readFile()
        writeFile(current.copy(models = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(100)))
    }

    companion object {
        const val KEY_API = "llm_api_key"
        const val KEY_AUDIO = "audio_api_key"
        private const val KEY_PUBLIC = "public_settings_json"
        /** Offered recording-length limits; recording itself is press-and-hold, so this is only a cap. */
        val CAPTURE_LIMIT_OPTIONS = listOf(15, 30, 60)
        const val DEFAULT_CAPTURE_LIMIT_SECONDS = 30
        const val MIN_CAPTURE_LIMIT_SECONDS = 15
        const val MAX_CAPTURE_LIMIT_SECONDS = 60
    }
}
