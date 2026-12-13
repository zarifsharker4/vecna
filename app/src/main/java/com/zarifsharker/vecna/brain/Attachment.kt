package com.zarifsharker.vecna.brain

/**
 * One file attached to a chat message. The name, size and type are always kept; the contents are read when the type
 * allows it (text files), and images are forwarded to a vision-capable provider.
 */
data class Attachment(
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val uri: String? = null,
    /** Text read from the file, when it is a text or code file. Empty otherwise. */
    val text: String = "",
) {
    val isImage: Boolean get() = mimeType.startsWith("image/")
    val isText: Boolean get() = mimeType.startsWith("text/") ||
        name.endsWith(".txt") || name.endsWith(".md") || name.endsWith(".json") ||
        name.endsWith(".kt") || name.endsWith(".java") || name.endsWith(".py") ||
        name.endsWith(".js") || name.endsWith(".ts") || name.endsWith(".xml") ||
        name.endsWith(".csv") || name.endsWith(".log")
    val isAudio: Boolean get() = mimeType.startsWith("audio/")
    val isPdf: Boolean get() = mimeType == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)
}

/** What Vecna can do with an attachment, given the brains that are available. */
enum class AttachmentSupport { FULL, TEXT_ONLY, NONE }

object AttachmentPolicy {
    /** A local-only brain cannot read attachments: it has no vision and no file reader. */
    fun support(hasKey: Boolean, localOnly: Boolean): AttachmentSupport = when {
        localOnly && !hasKey -> AttachmentSupport.NONE
        hasKey -> AttachmentSupport.FULL
        else -> AttachmentSupport.TEXT_ONLY
    }

    const val LOCAL_ONLY_NOTICE =
        "Attachments need an API key. You can still send text to the on-phone model."
}