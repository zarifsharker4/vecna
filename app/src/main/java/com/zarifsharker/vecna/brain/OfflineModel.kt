package com.zarifsharker.vecna.brain

/**
 * One small language model that can be downloaded to the phone and run with llama.cpp, without an API key or
 * an internet connection once it is on the phone. Each entry is a free GGUF file from Hugging Face.
 *
 * @property id stable key used to store download state.
 * @property name short name shown in the list.
 * @property sizeBytes size of the GGUF file, used to show storage needed and to check free space.
 * @property url download address (HTTPS, Hugging Face).
 * @property fileName file name used on the phone.
 */
data class OfflineModel(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val url: String,
    val fileName: String,
    val description: String = "",
    /** Rough RAM needed to run this model on the phone. */
    val ramBytes: Long = sizeBytes + 500_000_000L,
)

/** The list of small, phone-sized models offered on the Brain screen. */
object OfflineModels {

    /** About 1 to 2 GB each, small enough to run on a phone. */
    val ALL: List<OfflineModel> = listOf(
        OfflineModel(
            id = "qwen2.5-1.5b",
            name = "Qwen 2.5 1.5B Instruct",
            sizeBytes = 1_100_000_000L,
            url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            description = "General chat. About 1.1 GB.",
            ramBytes = 1_500_000_000L,
        ),
        OfflineModel(
            id = "llama-3.2-1b",
            name = "Llama 3.2 1B Instruct",
            sizeBytes = 800_000_000L,
            url = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            fileName = "llama-3.2-1b-instruct-q4_k_m.gguf",
            description = "Small and fast. About 0.8 GB.",
            ramBytes = 1_100_000_000L,
        ),
        OfflineModel(
            id = "gemma-2-2b",
            name = "Gemma 2 2B Instruct",
            sizeBytes = 1_600_000_000L,
            url = "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-Q4_K_M.gguf",
            fileName = "gemma-2-2b-it-q4_k_m.gguf",
            description = "Stronger, a bit slower. About 1.6 GB.",
            ramBytes = 2_100_000_000L,
        ),
        OfflineModel(
            id = "smollm2-1.7b",
            name = "SmolLM2 1.7B Instruct",
            sizeBytes = 1_000_000_000L,
            url = "https://huggingface.co/bartowski/SmolLM2-1.7B-Instruct-GGUF/resolve/main/SmolLM2-1.7B-Instruct-Q4_K_M.gguf",
            fileName = "smollm2-1.7b-instruct-q4_k_m.gguf",
            description = "Tiny and quick. About 1.0 GB.",
            ramBytes = 1_300_000_000L,
        ),
    )

    fun byId(id: String): OfflineModel? = ALL.firstOrNull { it.id == id }

    /** Total storage needed to download every model in the list. */
    val totalSizeBytes: Long get() = ALL.sumOf { it.sizeBytes }
}