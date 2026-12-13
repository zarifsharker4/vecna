package com.zarifsharker.vecna.brain

import java.io.IOException
import okhttp3.OkHttpClient

/**
 * Answers chat with the saved Brain keys. It tries the working keys in order; a key that hits a rate limit, a quota or
 * a network problem is marked as failed and the next key is tried at once. After every key has been tried, the
 * downloaded on-phone model is used if it is available, so chat still works without an internet connection.
 */
class BrainChat(
    private val store: BrainStore,
    private val serverKeysProvider: () -> List<BrainKey> = { emptyList() },
    private val client: OkHttpClient = BrainSender.client(),
    private val providers: List<BrainProvider> = BrainProviders.ALL,
    /** Returns the answer from the on-phone model, or null when it cannot answer. */
    private val localModelAnswer: (system: String, user: String) -> String? = { _, _ -> null },
    /** True when the on-phone model is available to answer. */
    private val localModelAvailable: () -> Boolean = { false },
    /** Label shown when the on-phone model answers. */
    private val localModelLabel: String = "On-phone model",
) {

    data class Reply(
        val text: String,
        val providerLabel: String,
        val model: String,
        /** True when the answer came from the on-phone model. */
        val local: Boolean = false,
    )

    /** No saved key produced an answer. [message] is written for the person and points at the Brain screen. */
    class NoBrain(message: String) : Exception(message)

    fun hasKeys(): Boolean = serverKeysProvider().isNotEmpty() || !store.isEmpty() || localModelAvailable()

    fun ask(
        system: String,
        user: String,
        attachments: List<Attachment> = emptyList(),
        onStatus: (String) -> Unit = {},
    ): Reply {
        val server = serverKeysProvider()
        val keys = server + store.ordered()
        val reasons = mutableListOf<String>()
        val quotaFailure = java.util.concurrent.atomic.AtomicBoolean(false)

        // Build the user text, including readable attachments. Images are described by name/type only here; the
        // provider-side vision path is handled by the caller when a key is present.
        val userText = buildUserText(user, attachments)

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
                val text = BrainSender.chat(client, provider, key.key, model, system, userText).trim()
                if (text.isEmpty()) {
                    store.setStatus(key.id, BrainStatus.FAILED, "The provider returned an empty reply.")
                    reasons += "${provider.label}: the provider returned an empty reply."
                    continue
                }
                store.setStatus(key.id, BrainStatus.WORKING)
                return Reply(text, provider.label, model, local = false)
            } catch (e: BrainSender.HttpFailure) {
                store.setStatus(key.id, BrainStatus.FAILED, e.reason)
                reasons += "${provider.label}: ${e.reason}"
                if (e.code == 402 || e.reason.contains("credit", ignoreCase = true) || e.reason.contains("quota", ignoreCase = true)) {
                    quotaFailure.set(true)
                }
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

        // Fall back to the on-phone model last.
        try {
            onStatus("Asking $localModelLabel…")
            val localText = localModelAnswer(system, userText)?.trim()
            if (!localText.isNullOrBlank()) {
                return Reply(localText, localModelLabel, "local", local = true)
            }
        } catch (_: Exception) {
            // local model not available; continue to NoBrain
        }

        if (keys.isEmpty() && !quotaFailure.get()) {
            throw NoBrain(NO_KEYS + " " + reasons.take(2).joinToString(" "))
        }
        throw NoBrain(NO_KEYS + " " + reasons.take(2).joinToString(" "))
    }

    private fun buildUserText(user: String, attachments: List<Attachment>): String {
        if (attachments.isEmpty()) return user
        val sb = StringBuilder()
        if (user.isNotBlank()) {
            sb.append(user).append("\n\n")
        }
        sb.append("Attachments:\n")
        for (a in attachments) {
            sb.append("- ").append(a.name).append(" (").append(a.sizeBytes).append(" bytes, ").append(a.mimeType).append(")")
            if (a.isText && a.text.isNotBlank()) {
                sb.append(":\n").append(a.text)
            } else if (a.isImage) {
                sb.append(" [image]")
            } else {
                sb.append(" [cannot read this file type]")
            }
            sb.append("\n")
        }
        return sb.toString().trim()
    }

    companion object {
        const val NO_KEYS =
            "No saved Brain key could answer. Open the Brain screen in Vecna and add a key, or test the keys you saved."
        /** Shown in chat when the on-phone model answers, because it is slower and less accurate. */
        const val LOCAL_MODEL_WARNING =
            "Answered by the on-phone model. It is slower and less accurate than a cloud key."
    }
}