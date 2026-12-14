package com.zarifsharker.vecna.brain

import android.content.Context
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** Result of a sign-in attempt against The Archive. */
data class SignInResult(val ok: Boolean, val token: String = "", val message: String = "")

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
            ?: return SignInResult(false, message = "Could not reach The Archive.")
        return if (response.optBoolean("ok", false)) {
            val token = response.optString("token", "")
            if (token.isNotBlank()) {
                val email = response.optString("email", email.trim())
                val role = response.optString("role", "member")
                ArchiveLink.saveAccount(context, endpoint(context), token, email, role)
                SignInResult(true, token = token)
            } else {
                SignInResult(false, message = response.optString("message", "Sign-in failed."))
            }
        } else {
            SignInResult(false, message = response.optString("message").ifBlank {
                response.optString("error", "Sign-in failed.")
            })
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
            // 401 already handled in post(); treat as expired
            return false
        }
        val email = response.optString("email", ArchiveLink.email(context))
        val role = response.optString("role", ArchiveLink.role(context))
        ArchiveLink.saveAccount(context, ArchiveLink.endpoint(context), token, email, role)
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

    private fun post(context: Context, url: String, body: String, token: String): JSONObject? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                if (token.isNotBlank()) setRequestProperty("X-Vecna-Token", token)
                doOutput = true
                connectTimeout = 15000
                readTimeout = 30000
            }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code == 401) {
                ArchiveLink.clear(context)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    try {
                        val i = android.content.Intent(context.applicationContext, com.zarifsharker.vecna.ui.AccountActivity::class.java)
                            .putExtra(com.zarifsharker.vecna.ui.AccountActivity.EXTRA_GATE, true)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.applicationContext.startActivity(i)
                    } catch (_: Exception) { }
                }
                return null
            }
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            JSONObject(text)
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}