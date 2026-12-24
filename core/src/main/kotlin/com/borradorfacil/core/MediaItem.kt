package com.borradorfacil.core

enum class MediaKind { PHOTO, VIDEO }

/** Una foto o un video del celular. [id] es el identificador de MediaStore. */
data class MediaItem(
    val id: Long,
    val kind: MediaKind,
    val name: String,
    val album: String?,
    val sizeBytes: Long,
    val takenAtMillis: Long,
    val durationMillis: Long = 0,
)

enum class MediaFilter {
    ALL, PHOTOS, VIDEOS;

    fun accepts(item: MediaItem): Boolean = when (this) {
        ALL -> true
        PHOTOS -> item.kind == MediaKind.PHOTO
        VIDEOS -> item.kind == MediaKind.VIDEO
    }
}

enum class Decision { KEEP, DELETE }
