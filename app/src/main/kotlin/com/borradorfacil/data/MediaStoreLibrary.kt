package com.borradorfacil.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import com.borradorfacil.core.MediaItem
import com.borradorfacil.core.MediaKind
import com.borradorfacil.core.MediaLibrary
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaStoreLibrary(context: Context) : MediaLibrary {

    private val context = context.applicationContext

    override suspend fun version(): String = withContext(Dispatchers.IO) {
        MediaStore.getVersion(context)
    }

    override suspend fun load(): List<MediaItem> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            FileColumns._ID,
            FileColumns.MEDIA_TYPE,
            FileColumns.DISPLAY_NAME,
            FileColumns.BUCKET_DISPLAY_NAME,
            FileColumns.SIZE,
            FileColumns.DATE_TAKEN,
            FileColumns.DATE_MODIFIED,
            FileColumns.DURATION,
        )
        val cursor = context.contentResolver.query(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
            projection,
            "${FileColumns.MEDIA_TYPE} IN (?, ?)",
            arrayOf(
                FileColumns.MEDIA_TYPE_IMAGE.toString(),
                FileColumns.MEDIA_TYPE_VIDEO.toString(),
            ),
            null,
        ) ?: throw IOException("MediaStore no respondió") // Una lista vacía diría que no hay fotos.

        cursor.use {
            val id = it.getColumnIndexOrThrow(FileColumns._ID)
            val type = it.getColumnIndexOrThrow(FileColumns.MEDIA_TYPE)
            val name = it.getColumnIndexOrThrow(FileColumns.DISPLAY_NAME)
            val album = it.getColumnIndexOrThrow(FileColumns.BUCKET_DISPLAY_NAME)
            val size = it.getColumnIndexOrThrow(FileColumns.SIZE)
            val taken = it.getColumnIndexOrThrow(FileColumns.DATE_TAKEN)
            val modified = it.getColumnIndexOrThrow(FileColumns.DATE_MODIFIED)
            val duration = it.getColumnIndexOrThrow(FileColumns.DURATION)

            val items = ArrayList<MediaItem>(it.count)
            while (it.moveToNext()) {
                items += MediaItem(
                    id = it.getLong(id),
                    kind = if (it.getInt(type) == FileColumns.MEDIA_TYPE_VIDEO) {
                        MediaKind.VIDEO
                    } else {
                        MediaKind.PHOTO
                    },
                    name = it.getString(name).orEmpty(),
                    album = it.getString(album),
                    sizeBytes = it.getLong(size),
                    // DATE_TAKEN falta en capturas y descargas; DATE_MODIFIED viene en segundos.
                    takenAtMillis = it.getLong(taken).takeIf { millis -> millis > 0 }
                        ?: (it.getLong(modified) * 1000),
                    durationMillis = it.getLong(duration),
                )
            }
            // El orden depende de la fecha ya corregida, por eso no lo hace la consulta.
            items.sortByDescending { item -> item.takenAtMillis }
            items
        }
    }
}

/** createTrashRequest rechaza las URI de Files: hay que usar la colección de imágenes o de videos. */
fun MediaItem.contentUri(): Uri {
    val collection = when (kind) {
        MediaKind.PHOTO -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        MediaKind.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    }
    return ContentUris.withAppendedId(collection, id)
}
