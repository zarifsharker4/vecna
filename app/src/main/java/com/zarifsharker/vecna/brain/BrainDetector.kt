package com.zarifsharker.vecna.brain

import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Works out which provider a pasted key belongs to, by asking each in turn with a real, cheap request. There is no
 * picker anywhere: the key alone decides.
 */
class BrainDetector(
    private val client: OkHttpClient = BrainSender.client(),
    private val providers: List<BrainProvider> = BrainProviders.ALL,
) {

    sealed interface Result {
        /** The key works at [provider]. [models] is what it returned, and [model] is the chosen default. */
        data class Detected(
            val provider: BrainProvider,
            val model: String,
            val models: List<String>,
        ) : Result

        /** No provider accepted the key. [reason] is one short plain sentence. */
        data class Rejected(val reason: String) : Result
    }

    private sealed interface Probe {
        data class Found(val model: String, val models: List<String>) : Probe
        data object RateLimited : Probe
        data object Unreachable : Probe
        data class Refused(val reason: String) : Probe
    }

    fun detect(rawKey: String): Result {
        val key = rawKey.trim()
        if (key.length < 8) return Result.Rejected(SHORT)
        var rateLimited = false
        var reached = false
        var refusal = ""
        for (provider in providers) {
            when (val probe = probe(provider, key)) {
                is Probe.Found -> return Result.Detected(provider, probe.model, probe.models)
                Probe.RateLimited -> { rateLimited = true; reached = true }
                is Probe.Refused -> { reached = true; refusal = probe.reason }
                Probe.Unreachable -> {}
            }
        }
        val reason = when {
            rateLimited -> "A provider recognised this key but is rate-limiting it right now. Try again in a minute."
            refusal.isNotEmpty() -> refusal
            reached -> "No provider accepted this key. Check that it is complete and still active."
            else -> "Vecna could not reach any provider. Check your connection and try again."
        }
        return Result.Rejected(reason)
    }

    private fun probe(provider: BrainProvider, key: String): Probe {
        val check = runCatching { fetch(provider, provider.checkUrl, key) }.getOrElse { error ->
            return when (error) {
                is IOException -> Probe.Unreachable
                is BrainSender.HttpFailure -> classify(provider, key, error.code)
                else -> Probe.Refused("Vecna could not read the provider's answer.")
            }
        }
        if (check.code !in 200..299) return classify(provider, key, check.code)

        // The check passed, so the key belongs to this provider. Read the model list it returns.
        val body = if (provider.modelsUrl != null && provider.modelsUrl != provider.checkUrl) {
            runCatching { fetch(provider, provider.modelsUrl, key) }.getOrNull()
                ?.takeIf { it.code in 200..299 }?.body.orEmpty()
        } else check.body
        var models = BrainModels.parse(provider, body)
        var model = BrainModels.pick(provider, models).orEmpty()

        // A provider with no model list still has to prove that it can answer. One short completion is the test.
        if (model.isEmpty()) {
            model = provider.preferred.firstOrNull().orEmpty()
            if (model.isEmpty()) return Probe.Refused("${provider.label} accepted the key but returned no models.")
            val works = runCatching {
                BrainSender.chat(client, provider, key, model, "Reply with OK.", "OK?", maxTokens = 1)
            }.isSuccess
            if (!works) {
                return Probe.Refused("${provider.label} accepted the key but did not answer. Add a model by hand.")
            }
            models = listOf(model)
        }
        return Probe.Found(model, models)
    }

    private fun classify(provider: BrainProvider, key: String, code: Int): Probe = when {
        code == 401 || code == 403 -> Probe.Refused("") // a normal "not this provider"
        code == 429 -> Probe.RateLimited
        // The address exists but has no model list; prove the key with one completion instead.
        code == 404 || code == 405 -> pingProbe(provider, key)
        else -> Probe.Refused(BrainFailure.of(code))
    }

    private fun pingProbe(provider: BrainProvider, key: String): Probe {
        val model = provider.preferred.firstOrNull()
            ?: return Probe.Refused("${provider.label} answered, but Vecna found no model to test.")
        return runCatching { BrainSender.chat(client, provider, key, model, "Reply with OK.", "OK?", maxTokens = 1) }
            .fold(
                onSuccess = { Probe.Found(model, listOf(model)) },
                onFailure = { error ->
                    when (error) {
                        is IOException -> Probe.Unreachable
                        is BrainSender.HttpFailure ->
                            if (error.code == 429) Probe.RateLimited
                            else Probe.Refused(BrainFailure.of(error.code))
                        else -> Probe.Refused("Vecna could not read the provider's answer.")
                    }
                },
            )
    }

    private class Answer(val code: Int, val body: String)

    private fun fetch(provider: BrainProvider, url: String, key: String): Answer {
        val request = Request.Builder().url(url).get()
            .apply {
                when (provider.auth) {
                    BrainAuth.BEARER -> header("Authorization", "Bearer $key")
                    BrainAuth.ANTHROPIC -> {
                        header("x-api-key", key)
                        header("anthropic-version", "2023-06-01")
                    }
                    BrainAuth.GOOGLE -> header("x-goog-api-key", key)
                }
            }
            .build()
        client.newCall(request).execute().use { response ->
            // Cap the read: a list is small, and a huge answer must not sit in memory.
            val body = response.peekBody(512 * 1024).string()
            return Answer(response.code, body)
        }
    }

    companion object {
        private const val SHORT = "That key is too short. Paste the whole key."
    }
}
