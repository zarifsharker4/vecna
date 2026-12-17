package com.zarifsharker.vecna.brain

import android.content.Context
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** Result of a sign-in attempt against The Archive. */
data class SignInResult(val ok: Boolean, val token: String = "", val message: String = "", val code: String = "")

/**
 * Signs Vecna in with an A_ccount from The Archive. The only thing kept on the phone is the returned
 * token (ac_...); the PIN is never stored or logged.
 */
object Account {

    fun endpoint(context: Context): String = ArchiveLink.endpoint(context).trimEnd('/')

    fun accountUrl(context: Context): String = endpoint(context) + "/vecna/account"

    /** Signs in. Runs network I/O; call from a background thread. */
    fun signIn(context: Context, email: String, pin: String): SignInResult {
        val body = JSONObject()
            .put("op", "signIn")
            .put("email", email.trim())
            .put("pin", pin.trim())
            .toString()
        val response = post(context, accountUrl(context), body, "")
            ?: return SignInResult(false, message = "No network: could not reach The Archive.", code = "no_network")
        val code = response.optString("code", response.optString("error", ""))
        return if (response.optBoolean("ok", false)) {
            val token = firstToken(response)
            if (token.isNotBlank()) {
                val email = firstString(response, "email", email.trim())
                val role = firstString(response, "role", "member")
                val tag = firstString(response, "tag", "")
                ArchiveLink.saveAccount(context, endpoint(context), token, email, role, tag)
                SignInResult(true, token = token, code = code)
            } else {
                SignInResult(false, message = "Sign-in failed.", code = code.ifBlank { "no_token" })
            }
        } else {
            val message = response.optString("message").ifBlank { response.optString("error", "Sign-in failed.") }
            val fixed = if (code.equals("no_pin", true) || message.contains("PIN", ignoreCase = true) && message.contains("create", ignoreCase = true)) {
                "Create your PIN in The Archive first: https://thearchiveapp.vercel.app"
            } else message
            SignInResult(false, message = fixed, code = code)
        }
    }

    /** Returns true if the stored token is still valid. Network failure keeps the session. */
    fun verify(context: Context): Boolean {
        val token = ArchiveLink.token(context)
        if (token.isBlank()) return false
        val body = JSONObject()
            .put("op", "verify")
            .put("token", token)
            .toString()
        val response = post(context, accountUrl(context), body, token)
        if (response == null) return true // network failure: keep session
        if (!response.optBoolean("ok", false)) {
            val code = response.optString("code")
            // A refused session ends the link; other failures keep it alive. The token is never wiped here.
            return code != "unauthorized" && code != "invalid_token"
        }
        val email = response.optString("email", ArchiveLink.email(context))
        val role = response.optString("role", ArchiveLink.role(context))
        val tag = response.optString("tag", ArchiveLink.tag(context))
        ArchiveLink.saveAccount(context, ArchiveLink.endpoint(context), token, email, role, tag)
        return true
    }

    /** Revokes the token on the server and clears it on the phone. */
    fun signOut(context: Context) {
        val token = ArchiveLink.token(context)
        if (token.isNotBlank()) {
            val body = JSONObject()
                .put("op", "signOut")
                .put("token", token)
                .toString()
            post(context, accountUrl(context), body, token)
        }
        ArchiveLink.clear(context)
    }

    private fun firstToken(response: JSONObject): String {
        for (key in listOf("token", "accessToken", "sessionToken", "acToken")) {
            val value = response.optString(key, "").trim()
            if (value.isNotBlank()) return value
        }
        val nested = response.optJSONObject("session") ?: response.optJSONObject("data")
        if (nested != null) return firstToken(nested)
        return ""
    }

    private fun firstString(response: JSONObject, key: String, fallback: String): String {
        val value = response.optString(key, "").trim()
        return if (value.isNotBlank()) value else fallback
    }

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
                    val stream = connection.errorStream
                    val text = if (stream != null) BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() } else ""
                    return if (text.isNotBlank()) {
                        try { JSONObject(text) } catch (_: Exception) {
                            org.json.JSONObject("{\"ok\":false,\"code\":\"unauthorized\",\"message\":\"The server refused the session.\"}")
                        }
                    } else org.json.JSONObject("{\"ok\":false,\"code\":\"unauthorized\",\"message\":\"The server refused the session.\"}")
                }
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