package com.zarifsharker.vecna.runtime

import java.security.SecureRandom

/** Fixed settings for the on-device model server. Pure, so the command line can be unit-tested. */
object RuntimeConfig {
    const val MODEL_FILE = "qwen2.5-1.5b-instruct-q4_k_m.gguf"
    /** Name sent to the local server. It must match the server's --alias, so any downloaded GGUF works. */
    const val MODEL_ALIAS = "local"
    const val MODEL_NAME = MODEL_ALIAS
    const val BINARY = "libllama_server.so"
    const val BUILTIN_PROFILE_ID = "builtin-on-device-qwen"

    /** Tried in order. Both are public Hugging Face repositories for the same model (Qwen2.5-1.5B-Instruct, Q4_K_M). */
    val MODEL_URLS = listOf(
        "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
        "https://huggingface.co/bartowski/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
    )

    /** Two threads suit a weak phone and keep the rest of the phone responsive. */
    fun threadsFor(cores: Int): Int = 2

    /** The listener is a filesystem socket inside the application's private directory. */
    fun args(model: String, socketPath: String, apiKey: String, threads: Int, context: Int = 2048): List<String> = listOf(
        "-m", model,
        "--alias", MODEL_ALIAS,
        "--host", socketPath,
        "-c", context.toString(),
        "-t", threads.toString(),
        "-np", "1",
        "--cache-ram", "256",
        "--api-key", apiKey,
        "--no-webui",
    )

    fun newApiKey(): String {
        val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
    }
}