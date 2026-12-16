package com.zarifsharker.vecna.brain

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Saves the keys under one preferences entry, with the secret sealed by [SecretBox]. The provider, model and status
 * stay readable; the key itself does not.
 */
class BrainStore(private val kv: Kv, private val box: SecretBox) {

    /** The smallest storage this needs, so unit tests can use a map. */
    interface Kv {
        fun get(key: String): String?
        fun put(key: String, value: String)
    }

    fun all(): List<BrainKey> = runCatching {
        val raw = kv.get(ENTRY) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val keys = mutableListOf<BrainKey>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val sealed = o.optString("secret")
            if (sealed.isEmpty()) continue
            // An entry that cannot be opened (another phone, a reset Keystore) is skipped, never shown as an error.
            val secret = runCatching { box.open(sealed) }.getOrNull() ?: continue
            keys += BrainKey(
                id = o.optString("id"),
                key = secret,
                providerId = o.optString("provider"),
                providerLabel = o.optString("label"),
                model = o.optString("model"),
                models = o.optJSONArray("models")?.let { list -> (0 until list.length()).map { list.optString(it) } }.orEmpty(),
                status = runCatching { BrainStatus.valueOf(o.optString("status")) }.getOrDefault(BrainStatus.UNTESTED),
                reason = o.optString("reason"),
                addedAt = o.optLong("added"),
            )
        }
        keys.sortedBy { it.addedAt }
    }.getOrDefault(emptyList())

    /** Working keys first, then untested ones, then keys that failed last time. The order inside each group is kept. */
    fun ordered(): List<BrainKey> {
        val rank = mapOf(BrainStatus.WORKING to 0, BrainStatus.UNTESTED to 1, BrainStatus.FAILED to 2)
        return all().sortedBy { rank[it.status] ?: 1 }
    }

    fun save(key: BrainKey): BrainKey {
        val entry = JSONObject()
            .put("id", key.id)
            .put("provider", key.providerId)
            .put("label", key.providerLabel)
            .put("model", key.model)
            .put("models", JSONArray(key.models))
            .put("status", key.status.name)
            .put("reason", key.reason)
            .put("added", if (key.addedAt > 0) key.addedAt else System.currentTimeMillis())
            .put("secret", box.seal(key.key))
        val list = all().filter { it.id != key.id } + key
        write(list.map { entryFor(it) })
        return key.copy(addedAt = entry.optLong("added"))
    }

    fun delete(id: String) = write(all().filter { it.id != id }.map { entryFor(it) })

    fun setStatus(id: String, status: BrainStatus, reason: String = "") =
        update(id) { it.copy(status = status, reason = reason) }

    fun setModel(id: String, model: String) = update(id) { it.copy(model = model) }

    fun isEmpty(): Boolean = all().isEmpty()

    private fun update(id: String, change: (BrainKey) -> BrainKey) {
        var found = false
        val next = all().map { key -> if (key.id == id) change(key).also { found = true } else key }
        if (found) write(next.map { entryFor(it) })
    }

    private fun entryFor(key: BrainKey) = JSONObject()
        .put("id", key.id)
        .put("provider", key.providerId)
        .put("label", key.providerLabel)
        .put("model", key.model)
        .put("models", JSONArray(key.models))
        .put("status", key.status.name)
        .put("reason", key.reason)
        .put("added", if (key.addedAt > 0) key.addedAt else System.currentTimeMillis())
        .put("secret", box.seal(key.key))

    private fun write(entries: List<JSONObject>) = kv.put(ENTRY, JSONArray(entries).toString())

    private class PrefsKv(context: Context) : Kv {
        private val prefs = context.applicationContext.getSharedPreferences("vecna_brain", Context.MODE_PRIVATE)
        override fun get(key: String): String? = prefs.getString(key, null)
        override fun put(key: String, value: String) {
            prefs.edit().putString(key, value).commit()
        }
    }

    companion object {
        private const val ENTRY = "keys"

        /** The store used by the app: preferences plus the Keystore key. */
        fun forContext(context: Context, box: SecretBox = KeystoreSecretBox()): BrainStore =
            BrainStore(PrefsKv(context), box)
    }
}
