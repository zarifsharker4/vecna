package com.zarifsharker.vecna.brain

import java.io.IOException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Sends one chat request to one provider. Used by detection and by [BrainChat]. Never logs the key or the address. */
object BrainSender {

    /** The provider answered with an error code. [reason] is short and safe to show. */
    class HttpFailure(val code: Int, val reason: String) : Exception(reason)

    private val JSON = "application/json".toMediaType()

    fun client(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private fun headers(provider: BrainProvider, key: String): Map<String, String> = when (provider.auth) {
        BrainAuth.BEARER -> mapOf("Authorization" to "Bearer $key")
        BrainAuth.ANTHROPIC -> mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")
        BrainAuth.GOOGLE -> mapOf("x-goog-api-key" to key)
    }

    /** Asks [provider] one question and returns its answer. Throws [HttpFailure], [IOException] or [RuntimeException]. */
    fun chat(
        client: OkHttpClient,
        provider: BrainProvider,
        key: String,
        model: String,
        system: String,
        user: String,
        maxTokens: Int = 1024,
    ): String {
        val (url, body) = when (provider.wire) {
            BrainWire.OPENAI -> provider.baseUrl.trimEnd('/') + "/chat/completions" to JSONObject()
                .put("model", model)
                .put("messages", JSONArray().apply {
                    if (system.isNotBlank()) put(JSONObject().put("role", "system").put("content", system))
                    put(JSONObject().put("role", "user").put("content", user))
                })
                .put("max_tokens", maxTokens)

            BrainWire.ANTHROPIC -> provider.baseUrl.trimEnd('/') + "/messages" to JSONObject()
                .put("model", model)
                .put("max_tokens", maxTokens)
                .put("system", system)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", user)))

            BrainWire.GEMINI -> provider.baseUrl.trimEnd('/') + "/models/" + model.removePrefix("models/") + ":generateContent" to JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))))
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                .put("generationConfig", JSONObject().put("maxOutputTokens", maxTokens))
        }

        val request = Request.Builder().url(url).post(body.toString().toRequestBody(JSON))
            .apply { headers(provider, key).forEach { (name, value) -> header(name, value) } }
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw HttpFailure(response.code, BrainFailure.of(response.code))
            val text = response.body?.string().orEmpty()
            return read(provider.wire, text)
        }
    }

    private fun read(wire: BrainWire, body: String): String {
        val json = JSONObject(body)
        return when (wire) {
            BrainWire.OPENAI -> {
                val message = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                    ?: return ""
                when (val content = message.opt("content")) {
                    is String -> content
                    is JSONArray -> (0 until content.length())
                        .mapNotNull { content.optJSONObject(it)?.optString("text")?.takeIf { t -> t.isNotBlank() } }
                        .joinToString("")
                    else -> ""
                }
            }

            BrainWire.ANTHROPIC -> {
                val parts = json.optJSONArray("content") ?: return ""
                (0 until parts.length())
                    .mapNotNull { parts.optJSONObject(it)?.takeIf { p -> p.optString("type") == "text" }?.optString("text") }
                    .joinToString("")
            }

            BrainWire.GEMINI -> {
                val parts = json.optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
                (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optString("text") }.joinToString("")
            }
        }
    }
}

/** Short, plain reasons for a failed request. Never a stack trace, never the response body. */
object BrainFailure {
    fun of(code: Int): String = when (code) {
        401, 403 -> "The key was rejected."
        402 -> "This key has no credit left."
        404 -> "The provider could not find that model."
        409 -> "The provider is busy. Try again."
        429 -> "The provider is rate-limiting this key right now."
        in 500..599 -> "The provider had a server problem."
        else -> "The provider refused the request (HTTP $code)."
    }

    fun network(): String = "Vecna could not reach the provider. Check your connection."
}
