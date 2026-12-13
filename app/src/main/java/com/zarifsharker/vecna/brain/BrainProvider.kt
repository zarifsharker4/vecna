package com.zarifsharker.vecna.brain

/** The shape of the request a provider expects. */
enum class BrainWire { OPENAI, ANTHROPIC, GEMINI }

/** How the key is sent. */
enum class BrainAuth { BEARER, ANTHROPIC, GOOGLE }

/**
 * One place a key can belong to. The user never picks one: [BrainDetector] asks each in turn and keeps the one that
 * answers correctly.
 *
 * @property baseUrl address of the chat API, e.g. `https://api.openai.com/v1`.
 * @property checkUrl an address that needs the key, used as a cheap test (usually the model list).
 * @property modelsUrl where the model list is; null when [checkUrl] already returned it.
 * @property preferred model-name fragments for the default choice, best first.
 * @property catchAll true for the last-resort group that lets a provider outside the named list work.
 */
data class BrainProvider(
    val id: String,
    val label: String,
    val wire: BrainWire,
    val baseUrl: String,
    val checkUrl: String,
    val modelsUrl: String? = checkUrl,
    val auth: BrainAuth = BrainAuth.BEARER,
    val preferred: List<String> = emptyList(),
    val catchAll: Boolean = false,
)

object BrainProviders {

    /** The five named providers, then the catch-all group. Order matters: the first correct answer wins. */
    val ALL: List<BrainProvider> = listOf(
        BrainProvider(
            "openai", "OpenAI", BrainWire.OPENAI,
            "https://api.openai.com/v1", "https://api.openai.com/v1/models",
            preferred = listOf("gpt-4o-mini", "gpt-4.1-mini", "gpt-4o", "gpt-4.1"),
        ),
        BrainProvider(
            "anthropic", "Anthropic", BrainWire.ANTHROPIC,
            "https://api.anthropic.com/v1", "https://api.anthropic.com/v1/models",
            auth = BrainAuth.ANTHROPIC,
            preferred = listOf("claude-3-5-haiku", "claude-haiku-4", "claude-3-5-sonnet", "claude-sonnet-4", "claude-3-7-sonnet"),
        ),
        BrainProvider(
            "gemini", "Google Gemini", BrainWire.GEMINI,
            "https://generativelanguage.googleapis.com/v1beta",
            "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1",
            modelsUrl = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000",
            auth = BrainAuth.GOOGLE,
            preferred = listOf("flash", "pro"),
        ),
        BrainProvider(
            "openrouter", "OpenRouter", BrainWire.OPENAI,
            "https://openrouter.ai/api/v1", "https://openrouter.ai/api/v1/key",
            modelsUrl = "https://openrouter.ai/api/v1/models",
            preferred = listOf("anthropic/claude-3.5-sonnet", "openai/gpt-4o-mini", "google/gemini-2.0-flash"),
        ),
        BrainProvider(
            "groq", "Groq", BrainWire.OPENAI,
            "https://api.groq.com/openai/v1", "https://api.groq.com/openai/v1/models",
            preferred = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant"),
        ),
        // Catch-all: other services that speak the OpenAI format. A key for a new one still gets found.
        BrainProvider(
            "deepseek", "DeepSeek", BrainWire.OPENAI,
            "https://api.deepseek.com/v1", "https://api.deepseek.com/v1/models",
            preferred = listOf("deepseek-chat"), catchAll = true,
        ),
        BrainProvider(
            "together", "Together AI", BrainWire.OPENAI,
            "https://api.together.xyz/v1", "https://api.together.xyz/v1/models",
            catchAll = true,
        ),
        BrainProvider(
            "mistral", "Mistral", BrainWire.OPENAI,
            "https://api.mistral.ai/v1", "https://api.mistral.ai/v1/models",
            preferred = listOf("mistral-small", "mistral-large"), catchAll = true,
        ),
        BrainProvider(
            "xai", "xAI", BrainWire.OPENAI,
            "https://api.x.ai/v1", "https://api.x.ai/v1/models",
            preferred = listOf("grok-2", "grok-beta"), catchAll = true,
        ),
        BrainProvider(
            "fireworks", "Fireworks", BrainWire.OPENAI,
            "https://api.fireworks.ai/inference/v1", "https://api.fireworks.ai/inference/v1/models",
            catchAll = true,
        ),
        BrainProvider(
            "cerebras", "Cerebras", BrainWire.OPENAI,
            "https://api.cerebras.ai/v1", "https://api.cerebras.ai/v1/models",
            catchAll = true,
        ),
    )

    fun byId(id: String): BrainProvider? = ALL.firstOrNull { it.id == id }
}
