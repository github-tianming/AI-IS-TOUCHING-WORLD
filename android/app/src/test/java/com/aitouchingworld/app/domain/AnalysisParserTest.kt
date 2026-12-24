package com.aitouchingworld.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisParserTest {

    private val allowed = setOf("app:alipay_metro", "app:meituan_home", "mcp:s1:open_gate")

    private val validJson = """
        {
          "scene": {"title": "地铁闸机前", "summary": "你正准备进站", "confidence": 0.86, "signals": ["闸机", "地铁", "闸机"]},
          "options": [
            {"ref": "app:alipay_metro", "title": "打开乘车码", "subtitle": "弹出地铁码", "reason": "你在闸机前", "confidence": 0.9},
            {"ref": "mcp:s1:open_gate", "title": "让出行助手开闸", "subtitle": "调用 MCP", "reason": "更顺手", "confidence": 0.7, "arguments": {"gate": "entry"}},
            {"ref": "app:meituan_home", "title": "打开美团", "subtitle": "备选", "reason": "附近商场", "confidence": 0.5}
          ]
        }
    """.trimIndent()

    @Test
    fun parsesPlainJson() {
        val parsed = AnalysisParser.parse(validJson, allowed)
        assertEquals("地铁闸机前", parsed.scene.title)
        assertEquals("你正准备进站", parsed.scene.summary)
        assertEquals(0.86, parsed.scene.confidence, 1e-9)
        assertEquals(listOf("闸机", "地铁"), parsed.scene.signals)
        assertEquals(3, parsed.options.size)
        assertEquals(0, parsed.droppedCount)
        assertEquals("app:alipay_metro", parsed.options[0].ref)
        assertEquals("entry", parsed.options[1].arguments?.get("gate")?.toString()?.trim('"'))
    }

    @Test
    fun parsesJsonInCodeFence() {
        val raw = "这是结果：\n```json\n$validJson\n```\n请查收"
        val parsed = AnalysisParser.parse(raw, allowed)
        assertEquals("地铁闸机前", parsed.scene.title)
        assertEquals(3, parsed.options.size)
    }

    @Test
    fun parsesJsonWrappedInProse() {
        val raw = "好的，我来分析一下：$validJson 希望有帮助。"
        val parsed = AnalysisParser.parse(raw, allowed)
        assertEquals(3, parsed.options.size)
    }

    @Test(expected = AnalysisParseException::class)
    fun invalidJsonThrows() {
        AnalysisParser.parse("抱歉，我无法判断这个场景。", allowed)
    }

    @Test(expected = AnalysisParseException::class)
    fun missingSceneThrows() {
        AnalysisParser.parse("""{"options":[{"ref":"app:alipay_metro","title":"乘车码"}]}""", allowed)
    }

    @Test(expected = AnalysisParseException::class)
    fun emptySceneTitleThrows() {
        AnalysisParser.parse("""{"scene":{"title":"  ","summary":"x"},"options":[]}""", allowed)
    }

    @Test
    fun filtersUnknownDuplicateAndUntitledOptions() {
        val raw = """
            {
              "scene": {"title": "商场", "summary": "周末商场"},
              "options": [
                {"ref": "mcp:ghost:none", "title": "幽灵"},
                {"ref": "app:meituan_home", "title": "打开美团"},
                {"ref": "app:meituan_home", "title": "重复的美团"},
                {"ref": "app:alipay_metro", "title": "  "}
              ]
            }
        """.trimIndent()
        val parsed = AnalysisParser.parse(raw, allowed)
        assertEquals(1, parsed.options.size)
        assertEquals("app:meituan_home", parsed.options[0].ref)
        assertEquals(3, parsed.droppedCount)
    }

    @Test
    fun keepsAtMostThreeValidOptions() {
        val all = (1..5).joinToString(",") { i ->
            """{"ref":"r$i","title":"T$i","confidence":0.5}"""
        }
        val raw = """{"scene":{"title":"场景","summary":"摘要"},"options":[$all]}"""
        val parsed = AnalysisParser.parse(raw, (1..5).map { "r$it" }.toSet())
        assertEquals(3, parsed.options.size)
        assertEquals(listOf("r1", "r2", "r3"), parsed.options.map { it.ref })
        assertEquals(2, parsed.droppedCount)
    }

    @Test
    fun nonObjectArgumentsBecomeNull() {
        val raw = """
            {
              "scene": {"title": "场景", "summary": "摘要"},
              "options": [
                {"ref": "mcp:s1:open_gate", "title": "开闸", "arguments": ["not", "object"]},
                {"ref": "mcp:s1:open_gate", "title": "重复"}
              ]
            }
        """.trimIndent()
        val parsed = AnalysisParser.parse(raw, allowed)
        assertEquals(1, parsed.options.size)
        assertNull(parsed.options[0].arguments)
    }

    @Test
    fun clampsConfidenceAndTruncatesSignals() {
        val raw = """
            {
              "scene": {"title": "场景", "summary": "摘要", "confidence": 3.5,
                "signals": ["a","b","c","d","e","f","g","h","a"]},
              "options": [
                {"ref": "app:alipay_metro", "title": "乘车码", "confidence": -1.2},
                {"ref": "app:meituan_home", "title": "美团", "confidence": 99}
              ]
            }
        """.trimIndent()
        val parsed = AnalysisParser.parse(raw, allowed)
        assertEquals(1.0, parsed.scene.confidence, 1e-9)
        assertEquals(6, parsed.scene.signals.size)
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), parsed.scene.signals)
        assertEquals(0.0, parsed.options[0].confidence!!, 1e-9)
        assertEquals(1.0, parsed.options[1].confidence!!, 1e-9)
    }

    @Test
    fun missingConfidenceStaysNull() {
        val raw = """
            {"scene":{"title":"场景","summary":"摘要"},
             "options":[{"ref":"app:alipay_metro","title":"乘车码"}]}
        """.trimIndent()
        val parsed = AnalysisParser.parse(raw, allowed)
        assertNull(parsed.options[0].confidence)
        assertEquals(0.0, parsed.scene.confidence, 1e-9)
    }

    @Test
    fun extractJsonObjectHandlesBracesInsideStrings() {
        val raw = """prefix {"scene":{"title":"含 } 和 { 的标题","summary":"ok"},"options":[]} suffix"""
        val json = AnalysisParser.extractJsonObject(raw)
        assertTrue(json != null && json.startsWith("{") && json.endsWith("}"))
        val parsed = AnalysisParser.parse(raw, allowed)
        assertEquals("含 } 和 { 的标题", parsed.scene.title)
    }

    @Test
    fun zeroValidOptionsIsAllowedForFallbackPadding() {
        val raw = """{"scene":{"title":"未知场景","summary":"没有可用能力"},"options":[{"ref":"ghost","title":"x"}]}"""
        val parsed = AnalysisParser.parse(raw, allowed)
        assertEquals(0, parsed.options.size)
        val ranked = OptionRanker.rank(parsed.options, MemoryProfileBuilder.build(emptyList()))
        assertEquals(3, ranked.size)
        assertTrue(ranked.all { it.isFallback })
    }

    @Test
    fun parsesAnswerObjectWhenNoToolsMatch() {
        val raw = """
            {"scene":{"title":"一朵花","summary":"镜头对着一朵花"},
             "answer":{"title":"这是一朵花","content":"花是植物的繁殖器官，用颜色和气味吸引昆虫传粉。"},
             "options":[]}
        """.trimIndent()
        val parsed = AnalysisParser.parse(raw, emptySet())
        assertEquals(0, parsed.options.size)
        assertEquals("这是一朵花", parsed.answer?.title)
        assertTrue(parsed.answer!!.content.contains("传粉"))
    }

    @Test
    fun parsesPlainStringAnswerAndDefaultsTitle() {
        val raw = """
            {"scene":{"title":"电脑","summary":"桌面上有一台电脑"},
             "answer":"这是一台笔记本电脑，用来办公和上网。","options":[]}
        """.trimIndent()
        val parsed = AnalysisParser.parse(raw, allowed)
        assertEquals("观察与科普", parsed.answer?.title)
        assertEquals("这是一台笔记本电脑，用来办公和上网。", parsed.answer?.content)
    }

    @Test
    fun blankAnswerBecomesNullWhileOptionsStillParse() {
        val raw = """
            {"scene":{"title":"地铁","summary":"闸机前"},
             "answer":{"title":"x","content":"   "},
             "options":[{"ref":"app:alipay_metro","title":"乘车码"}]}
        """.trimIndent()
        val parsed = AnalysisParser.parse(raw, allowed)
        assertNull(parsed.answer)
        assertEquals(1, parsed.options.size)
    }

    @Test
    fun truncatesLongAnswerTitleAndContent() {
        val longTitle = "标".repeat(60)
        val longContent = "文".repeat(900)
        val raw = """{"scene":{"title":"场景","summary":"摘要"},"answer":{"title":"$longTitle","content":"$longContent"},"options":[]}"""
        val parsed = AnalysisParser.parse(raw, emptySet())
        assertEquals(AnalysisParser.MAX_ANSWER_TITLE_CHARS, parsed.answer!!.title.length)
        assertEquals(AnalysisParser.MAX_ANSWER_CHARS, parsed.answer!!.content.length)
    }
}
