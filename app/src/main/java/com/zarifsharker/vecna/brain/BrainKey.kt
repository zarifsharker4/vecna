package com.zarifsharker.vecna.brain

/** How the last real request with this key ended. */
enum class BrainStatus { WORKING, FAILED, UNTESTED }

/**
 * One saved key. [key] is the secret itself and is never written down in this form; [BrainStore] seals it first.
 */
data class BrainKey(
    val id: String,
    val key: String,
    val providerId: String,
    val providerLabel: String,
    val model: String,
    val models: List<String> = emptyList(),
    val status: BrainStatus = BrainStatus.UNTESTED,
    /** Short plain reason for the last failure, e.g. "The key was rejected." */
    val reason: String = "",
    val addedAt: Long = 0L,
) {
    /** First four and last four characters only, for the key list. */
    val masked: String get() = mask(key)

    companion object {
        fun mask(secret: String): String {
            val s = secret.trim()
            if (s.length <= 8) return "•".repeat(s.length.coerceAtLeast(4))
            return s.take(4) + "…" + s.takeLast(4)
        }
    }
}
