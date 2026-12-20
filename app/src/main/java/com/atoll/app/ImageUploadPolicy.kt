package com.atoll.app

internal object ImageUploadPolicy {
    const val MAX_BYTES: Long = 10L * 1024L * 1024L

    private val allowedMimeTypes = setOf(
        "image/jpeg",
        "image/png",
        "image/webp",
        "image/heic",
        "image/heif"
    )

    fun normalizeMimeType(value: String?): String? {
        val normalized = value?.trim()?.lowercase() ?: return null
        return if (normalized == "image/jpg") "image/jpeg" else normalized
    }

    fun isAllowedMimeType(value: String?): Boolean =
        value != null && value in allowedMimeTypes

    // Android content providers may report UNKNOWN_LENGTH (-1).
    // Unknown sizes are allowed here; Firebase Storage rules enforce the hard limit.
    fun isAllowedSize(bytes: Long): Boolean =
        bytes == -1L || (bytes >= 0L && bytes < MAX_BYTES)
}
