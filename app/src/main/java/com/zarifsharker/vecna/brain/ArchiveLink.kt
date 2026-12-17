package com.zarifsharker.vecna.brain

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** A key fetched from the owner's server-side brain store. */
data class ServerBrainKey(
    val id: String,
    val providerId: String,
    val key: String,
    val model: String,
    val models: List<String>,
    val maskedLabel: String,
    val status: String,
)

/** Result of a capability permission request. */
sealed class CapabilityResult {
    data class Granted(val approvalId: String? = null) : CapabilityResult()
    data class Pending(val approvalId: String) : CapabilityResult()
    data class Denied(val reason: String) : CapabilityResult()
    data class Error(val reason: String) : CapabilityResult()
}

/**
 * Talks to The Archive's token-checked Vecna endpoint. The link token and endpoint URL are stored in
 * SharedPreferences under "vecna_archive". Nothing runs if the Archive cannot be reached: every
 * capability is refused, not allowed.
 */
object ArchiveLink {
    private const val PREFS = "vecna_archive"
    private const val KEY_ENDPOINT = "endpoint"
    private const val KEY_TOKEN = "token"
    private const val KEY_EMAIL = "email"
    private const val KEY_ROLE = "role"
    private const val KEY_TAG = "tag"

    /** The Archive's Convex HTTP API base URL, used when none was entered by hand. */
    const val DEFAULT_ENDPOINT = "https://dashing-duck-771.convex.site"

    fun endpoint(context: Context): String {
        val stored = prefs(context).getString(KEY_ENDPOINT, "").orEmpty().trim()
        return if (stored.isNotBlank()) stored else DEFAULT_ENDPOINT
    }

    fun token(context: Context): String =
        prefs(context).getString(KEY_TOKEN, "").orEmpty().trim()

    fun email(context: Context): String =
        prefs(context).getString(KEY_EMAIL, "").orEmpty().trim()

    fun role(context: Context): String =
        prefs(context).getString(KEY_ROLE, "").orEmpty().trim().ifBlank { "member" }

    fun tag(context: Context): String =
        prefs(context).getString(KEY_TAG, "").orEmpty().trim()

    fun isLinked(context: Context): Boolean =
        token(context).isNotBlank()

    /** True when the stored token is accepted by The Archive. */
    fun ping(context: Context): Boolean = pingError(context).isBlank()

    /** Empty string on success; otherwise the server's real error message. */
    fun pingError(context: Context): String {
        if (!isLinked(context)) return "Archive is not linked."
        val url = endpoint(context).trimEnd('/') + "/vecna/link"
        val body = JSONObject().put("op", "ping").toString()
        val response = post(context, url, body, token(context))
            ?: return "Archive could not be reached."
        if (response.optBoolean("ok", false)) return ""
        return response.optString("message").ifBlank { response.optString("error", "Archive request failed.") }
    }

    fun save(context: Context, endpoint: String, token: String) {
        saveAccount(context, endpoint, token, email(context), role(context), tag(context))
    }

    fun saveAccount(context: Context, endpoint: String, token: String, email: String = "", role: String = "", tag: String = "") {
        prefs(context).edit()
            .putString(KEY_ENDPOINT, endpoint.trim())
            .putString(KEY_TOKEN, token.trim())
            .putString(KEY_EMAIL, email.trim())
            .putString(KEY_ROLE, role.trim())
            .putString(KEY_TAG, tag.trim())
            .commit()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().commit()
    }

    fun fetchBrainKeys(context: Context): List<ServerBrainKey> {
        if (!isLinked(context)) return emptyList()
        val url = endpoint(context).trimEnd('/') + "/vecna/link"
        val body = JSONObject().put("op", "brainKeys").toString()
        val response = post(context, url, body, token(context)) ?: return emptyList()
        val keys = response.optJSONArray("keys") ?: return emptyList()
        val out = mutableListOf<ServerBrainKey>()
        for (i in 0 until keys.length()) {
            val k = keys.optJSONObject(i) ?: continue
            val models = mutableListOf<String>()
            val arr = k.optJSONArray("models")
            if (arr != null) for (j in 0 until arr.length()) models.add(arr.optString(j))
            out.add(
                ServerBrainKey(
                    id = k.optString("id"),
                    providerId = k.optString("provider"),
                    key = k.optString("key"),
                    model = k.optString("model"),
                    models = models,
                    maskedLabel = k.optString("maskedLabel"),
                    status = k.optString("status", "untested"),
                )
            )
        }
        return out
    }

    fun requestCapability(context: Context, capability: String, summary: String): CapabilityResult {
        if (!isLinked(context)) return CapabilityResult.Error("Archive is not linked.")
        val url = endpoint(context).trimEnd('/') + "/vecna/link"
        val body = JSONObject()
            .put("op", "capability")
            .put("capability", capability)
            .put("summary", summary)
            .toString()
        val response = post(context, url, body, token(context))
            ?: return CapabilityResult.Error("Archive could not be reached.")
        if (response.optBoolean("ok", false)) {
            return CapabilityResult.Granted(response.optString("approvalId").ifBlank { null })
        }
        val code = response.optString("code")
        val approvalId = response.optString("approvalId")
        return when (code) {
            "permission_required" -> {
                if (approvalId.isNotBlank()) CapabilityResult.Pending(approvalId)
                else CapabilityResult.Denied("Permission required.")
            }
            else -> CapabilityResult.Denied(response.optString("error", "Refused."))
        }
    }

    fun pollApproval(context: Context, approvalId: String): String {
        if (!isLinked(context)) return "error"
        val url = endpoint(context).trimEnd('/') + "/vecna/link"
        val body = JSONObject()
            .put("op", "approval")
            .put("approvalId", approvalId)
            .toString()
        val response = post(context, url, body, token(context)) ?: return "error"
        return response.optJSONObject("approval")?.optString("status") ?: "error"
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun post(context: Context, url: String, body: String, token: String): JSONObject? {
        val maxAttempts = 3
        var attempt = 0
        while (attempt < maxAttempts) {
            attempt++
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    if (token.isNotBlank()) setRequestProperty("X-Vecna-Token", token)
                    doOutput = true
                    connectTimeout = 10000
                    readTimeout = 20000
                }
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                if (code == 401) {
                    // Keep the saved session/token; show the server's real error.
                    val stream = connection.errorStream
                    val text = if (stream != null) BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() } else ""
                    return if (text.isNotBlank()) {
                        try { JSONObject(text) } catch (_: Exception) {
                            org.json.JSONObject("{\"ok\":false,\"code\":\"unauthorized\",\"message\":\"The server refused the session.\"}")
                        }
                    } else org.json.JSONObject("{\"ok\":false,\"code\":\"unauthorized\",\"message\":\"The server refused the session.\"}")
                }
                // Retry server errors with backoff.
                if (code in 500..599 && attempt < maxAttempts) {
                    Thread.sleep(500L * attempt)
                    continue
                }
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                return JSONObject(text)
            } catch (_: Exception) {
                if (attempt >= maxAttempts) return null
                Thread.sleep(500L * attempt)
            } finally {
                connection?.disconnect()
            }
        }
        return null
    }
}
