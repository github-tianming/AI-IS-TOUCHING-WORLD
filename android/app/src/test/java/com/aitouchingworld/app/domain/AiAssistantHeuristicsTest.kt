package com.aitouchingworld.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAssistantHeuristicsTest {

    @Test
    fun knownPackagesAreRecognized() {
        assertEquals("ChatGPT", AiAssistantHeuristics.knownName("com.openai.chatgpt"))
        assertEquals("豆包", AiAssistantHeuristics.knownName("com.larus.nova"))
        assertEquals("Kimi", AiAssistantHeuristics.knownName("com.moonshot.kimichat"))
        assertNull(AiAssistantHeuristics.knownName("com.example.notai"))
    }

    @Test
    fun chineseAndEnglishKeywordsMatchLabels() {
        assertNotNull(AiAssistantHeuristics.matchNameKeyword("豆包"))
        assertNotNull(AiAssistantHeuristics.matchNameKeyword("Kimi 智能助手"))
        assertNotNull(AiAssistantHeuristics.matchNameKeyword("通义千问"))
        assertNotNull(AiAssistantHeuristics.matchNameKeyword("讯飞星火"))
        assertNotNull(AiAssistantHeuristics.matchNameKeyword("智谱清言"))
        assertNotNull(AiAssistantHeuristics.matchNameKeyword("小爱同学"))
        assertNotNull(AiAssistantHeuristics.matchNameKeyword("Gemini"))
        assertNotNull(AiAssistantHeuristics.matchNameKeyword("DeepSeek"))
    }

    @Test
    fun standaloneAiTokenMatchesButSubstringsDoNot() {
        assertEquals("AI", AiAssistantHeuristics.matchNameKeyword("AI 助手"))
        assertEquals("AI", AiAssistantHeuristics.matchNameKeyword("My AI"))
        assertNull(AiAssistantHeuristics.matchNameKeyword("MAIL"))
        assertNull(AiAssistantHeuristics.matchNameKeyword("Moai Player"))
        assertNull(AiAssistantHeuristics.matchNameKeyword("PAINT"))
    }

    @Test
    fun nonAssistantAppsDoNotMatch() {
        assertNull(AiAssistantHeuristics.matchNameKeyword("美团"))
        assertNull(AiAssistantHeuristics.matchNameKeyword("支付宝"))
        assertNull(AiAssistantHeuristics.matchNameKeyword("高德地图"))
        assertNull(AiAssistantHeuristics.matchNameKeyword("计算器"))
        assertNull(AiAssistantHeuristics.matchNameKeyword("   "))
        assertTrue(AiAssistantHeuristics.KNOWN_PACKAGES.size >= 12)
    }
}
