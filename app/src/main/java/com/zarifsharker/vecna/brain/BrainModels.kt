package com.zarifsharker.vecna.brain

import org.json.JSONObject

/** Reads the model names a provider returned, and picks a sensible default. */
object BrainModels {

    private val NOT_CHAT = listOf(
        "whisper", "tts", "dall-e", "gpt-image", "text-embedding", "embedding", "moderation",
        "sora", "audio", "realtime", "transcribe", "imagen", "veo", "aqa", "learnlm",
    )

    /** Model names from a model-list answer. Unknown shapes give an empty list, never a crash. */
    fun parse(provider: BrainProvider, body: String): List<String> {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val names = if (provider.wire == BrainWire.GEMINI) {
            val models = json.optJSONArray("models") ?: return emptyList()
            (0 until models.length()).mapNotNull { i ->
                val o = models.optJSONObject(i) ?: return@mapNotNull null
                val methods = o.optJSONArray("supportedGenerationMethods")
                val canChat = methods == null || (0 until methods.length()).any { methods.optString(it) == "generateContent" }
                if (!canChat) return@mapNotNull null
                o.optString("name").removePrefix("models/").takeIf { it.isNotBlank() }
            }
        } else {
            val data = json.optJSONArray("data") ?: return emptyList()
            (0 until data.length()).mapNotNull { i ->
                data.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() }
            }
        }
        return names.filter { name -> NOT_CHAT.none { name.lowercase().contains(it) } }.distinct()
    }

    /** A cheap, capable default: the first preferred fragment that matches, else a small model, else the first one. */
    fun pick(provider: BrainProvider, models: List<String>): String? {
        if (models.isEmpty()) return null
        provider.preferred.forEach { want ->
            models.firstOrNull { it.lowercase().contains(want) }?.let { return it }
        }
        val small = listOf("mini", "flash", "haiku", "instant", "small", "8b", "lite")
        models.firstOrNull { m -> small.any { m.lowercase().contains(it) } }?.let { return it }
        return models.first()
    }
}
