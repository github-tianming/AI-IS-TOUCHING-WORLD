package com.aitouchingworld.app.data

import com.aitouchingworld.app.core.AppJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsFileTest {

    @Test
    fun legacyJsonWithoutNewFieldsUsesDefaults() {
        val decoded = AppJson.decodeFromString(
            SettingsFile.serializer(),
            """{"apiUrl":"https://api.example.com/v1","model":"m","sendAudio":true,"captureSeconds":6}"""
        )
        assertTrue(decoded.debugMode)
        assertEquals("", decoded.customSystemPrompt)
    }

    @Test
    fun savedPreservesDebugModeCustomPromptAndCachedModels() {
        val current = SettingsFile(
            apiUrl = "https://old.example.com/v1",
            model = "old-model",
            models = listOf("m1", "m2"),
            audioApiUrl = "https://old.example.com/v1/speech_to_text",
            audioModel = "asr-old",
            debugMode = false,
            customSystemPrompt = "自定义系统提示词"
        )
        val next = current.saved(
            apiUrl = "https://new.example.com/v1",
            model = "new-model",
            sendAudio = false,
            captureSeconds = 5,
            audioApiUrl = "",
            audioModel = ""
        )
        assertEquals("https://new.example.com/v1", next.apiUrl)
        assertEquals("new-model", next.model)
        assertFalse(next.sendAudio)
        assertEquals(5, next.captureSeconds)
        assertEquals("", next.audioApiUrl)
        assertFalse(next.debugMode)
        assertEquals("自定义系统提示词", next.customSystemPrompt)
        assertEquals(listOf("m1", "m2"), next.models)
    }
}
