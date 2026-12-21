package com.aitouchingworld.app.domain

object AiAssistantHeuristics {
    /** Well-known assistant package names -> display names. Unknown ones still match by label. */
    val KNOWN_PACKAGES: Map<String, String> = mapOf(
        "com.openai.chatgpt" to "ChatGPT",
        "com.google.android.apps.bard" to "Gemini",
        "com.anthropic.claude" to "Claude",
        "com.deepseek.chat" to "DeepSeek",
        "com.larus.nova" to "豆包",
        "com.moonshot.kimichat" to "Kimi",
        "com.aliyun.tongyi" to "通义",
        "com.baidu.newapp" to "文心一言",
        "com.tencent.hunyuan.app.chat" to "腾讯元宝",
        "com.iflytek.spark" to "讯飞星火",
        "com.zhipu.chatglm" to "智谱清言",
        "com.microsoft.copilot" to "Microsoft Copilot",
        "ai.perplexity.app.android" to "Perplexity",
        "ai.x.grok" to "Grok",
        "com.samsung.android.bixby.agent" to "Bixby",
        "com.miui.voiceassist" to "小爱同学"
    )

    private val NAME_KEYWORDS = listOf(
        "ChatGPT", "OpenAI", "Gemini", "Claude", "DeepSeek", "Kimi", "Copilot",
        "Perplexity", "Grok", "Bixby", "豆包", "通义", "千问", "文心", "元宝",
        "讯飞星火", "星火", "智谱清言", "清言", "小爱同学", "小爱", "小布助手",
        "AI助手", "智能助手"
    )

    private val AI_TOKEN = Regex("(?i)(?<![A-Za-z])AI(?![A-Za-z])")

    fun knownName(packageName: String): String? = KNOWN_PACKAGES[packageName]

    /** Returns the matched keyword, or null when the label does not look like an AI assistant. */
    fun matchNameKeyword(label: String): String? {
        val text = label.trim()
        if (text.isEmpty()) return null
        for (keyword in NAME_KEYWORDS) {
            if (text.contains(keyword, ignoreCase = true)) return keyword
        }
        if (AI_TOKEN.containsMatchIn(text)) return "AI"
        return null
    }
}
