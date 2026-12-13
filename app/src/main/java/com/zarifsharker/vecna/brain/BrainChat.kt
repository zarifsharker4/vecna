package com.zarifsharker.vecna.brain

import java.io.IOException
import okhttp3.OkHttpClient

/**
 * Answers chat with the saved Brain keys. It tries the working keys in order; a key that hits a rate limit, a quota or
 * a network problem is marked as failed and the next key is tried at once.
 */
class BrainChat(
    private val store: BrainStore,
    private val serverKeysProvider: () -> List<BrainKey> = { emptyList() },
    private val client: OkHttpClient = BrainSender.client(),
    private val providers: List<BrainProvider> = BrainProviders.ALL,
) {

    data class Reply(val text: String, val providerLabel: String, val model: String)

    /** No saved key produced an answer. [message] is written for the person and points at the Brain screen. */
    class NoBrain(message: String) : Exception(message)

    fun hasKeys(): Boolean = serverKeysProvider().isNotEmpty() || !store.isEmpty()

    fun ask(system: String, user: String, onStatus: (String) -> Unit = {}): Reply {
        val server = serverKeysProvider()
        val keys = server + store.ordered()
        if (keys.isEmpty()) throw NoBrain(NO_KEYS)
        val reasons = mutableListOf<String>()
        for (key in keys) {
            val provider = providers.firstOrNull { it.id == key.providerId }
            if (provider == null) {
                store.setStatus(key.id, BrainStatus.FAILED, "Vecna does not know this provider.")
                reasons += "${key.providerLabel}: Vecna does not know this provider."
                continue
            }
            val model = key.model.ifBlank { BrainModels.pick(provider, key.models).orEmpty() }
            if (model.isBlank()) {
                store.setStatus(key.id, BrainStatus.FAILED, "No model is chosen for this key.")
                reasons += "${provider.label}: no model is chosen for this key."
                continue
            }
            onStatus("Asking ${provider.label}…")
            try {
                val text = BrainSender.chat(client, provider, key.key, model, system, user).trim()
                if (text.isEmpty()) {
                    store.setStatus(key.id, BrainStatus.FAILED, "The provider returned an empty reply.")
                    reasons += "${provider.label}: the provider returned an empty reply."
                    continue
                }
                store.setStatus(key.id, BrainStatus.WORKING)
                return Reply(text, provider.label, model)
            } catch (e: BrainSender.HttpFailure) {
                store.setStatus(key.id, BrainStatus.FAILED, e.reason)
                reasons += "${provider.label}: ${e.reason}"
            } catch (e: IOException) {
                val reason = BrainFailure.network()
                store.setStatus(key.id, BrainStatus.FAILED, reason)
                reasons += "${provider.label}: $reason"
            } catch (e: RuntimeException) {
                val reason = "The provider sent an answer Vecna could not read."
                store.setStatus(key.id, BrainStatus.FAILED, reason)
                reasons += "${provider.label}: $reason"
            }
        }
        throw NoBrain(NO_KEYS + " " + reasons.take(2).joinToString(" "))
    }

    companion object {
        const val NO_KEYS =
            "No saved Brain key could answer. Open the Brain screen in Vecna and add a key, or test the keys you saved."
    }
}
