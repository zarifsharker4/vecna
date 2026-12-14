package com.zarifsharker.vecna.brain

/**
 * One model file the user added to the phone and can run with llama.cpp, without an API key or an internet
 * connection once it is on the phone.
 *
 * @property id stable key used to store download state.
 * @property name short name shown in the list.
 * @property sizeBytes size of the GGUF file.
 * @property fileName file name used on the phone.
 */
data class OfflineModel(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val url: String = "",
    val fileName: String,
    val description: String = "",
    /** Rough RAM needed to run this model on the phone. */
    val ramBytes: Long = sizeBytes + 500_000_000L,
)

/** No built-in models any more: the user adds a file they downloaded. */
object OfflineModels {
    val ALL: List<OfflineModel> = emptyList()
    fun byId(id: String): OfflineModel? = ALL.firstOrNull { it.id == id }
    val totalSizeBytes: Long get() = ALL.sumOf { it.sizeBytes }
}