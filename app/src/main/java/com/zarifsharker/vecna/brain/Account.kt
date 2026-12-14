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
        val response = post(accountUrl(context), body, "")
            ?: return SignInResult(false, message = "Could not reach The Archive.")
        return if (response.optBoolean("ok", false)) {
            val token = response.optString("token", "")
            if (token.isNotBlank()) {
                ArchiveLink.save(context, endpoint(context), token)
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

    /** Returns true if the stored token is still valid. */
    fun verify(context: Context): Boolean {
        val token = ArchiveLink.token(context)
        if (token.isBlank()) return false
        val body = JSONObject()
            .put("op", "verify")
            .put("token", token)
            .toString()
        val response = post(accountUrl(context), body, token) ?: return false
        return response.optBoolean("ok", false)
    }

    /** Revokes the token on the server and clears it on the phone. */
    fun signOut(context: Context) {
        val token = ArchiveLink.token(context)
        if (token.isNotBlank()) {
            val body = JSONObject()
                .put("op", "signOut")
                .put("token", token)
                .toString()
            post(accountUrl(context), body, token)
        }
        ArchiveLink.clear(context)
    }

    private fun post(url: String, body: String, token: String): JSONObject? {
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