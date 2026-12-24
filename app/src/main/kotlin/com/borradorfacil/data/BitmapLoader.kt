package com.borradorfacil.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.util.LruCache
import android.util.Size
import com.borradorfacil.core.MediaItem
import com.borradorfacil.core.MediaKind
import java.io.IOException
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

class BitmapLoader(context: Context) {

    private val context = context.applicationContext
    private val resolver = this.context.contentResolver

    // Cada decodificación ocupa mucha memoria: pocas a la vez.
    private val permits = Semaphore(3)

    private class Entry(val bitmap: Bitmap, val widthPx: Int, val heightPx: Int)

    // Los bitmaps de hardware viven fuera del heap, pero igual se limitan por su tamaño.
    private val cache = object : LruCache<MediaItem, Entry>(
        (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
    ) {
        override fun sizeOf(key: MediaItem, value: Entry): Int = value.bitmap.allocationByteCount
    }

    fun cached(item: MediaItem): Bitmap? = cache.get(item)?.bitmap

    suspend fun full(item: MediaItem, widthPx: Int, heightPx: Int): Bitmap? {
        if (widthPx <= 0 || heightPx <= 0) return null
        fun hit() = cache.get(item)
            ?.takeIf { it.widthPx >= widthPx && it.heightPx >= heightPx }
            ?.bitmap
        hit()?.let { return it }
        return decode {
            hit() ?: when (item.kind) {
                MediaKind.PHOTO -> photo(item, widthPx, heightPx)
                MediaKind.VIDEO -> frame(item, widthPx, heightPx) ?: thumbnail(item, Size(widthPx, heightPx))
            }.also { cache.put(item, Entry(it, widthPx, heightPx)) }
        }
    }

    suspend fun thumb(item: MediaItem, sizePx: Int): Bitmap? {
        if (sizePx <= 0) return null
        return decode { thumbnail(item, Size(sizePx, sizePx)) }
    }

    private suspend fun decode(block: suspend () -> Bitmap): Bitmap? = permits.withPermit {
        withContext(Dispatchers.IO) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e // Es un RuntimeException: debe ir antes.
            } catch (e: OperationCanceledException) {
                currentCoroutineContext().ensureActive()
                null
            } catch (e: IOException) {
                null
            } catch (e: RuntimeException) {
                null // SecurityException y archivos que el decodificador no entiende.
            } catch (e: OutOfMemoryError) {
                null
            }
        }
    }

    private fun photo(item: MediaItem, widthPx: Int, heightPx: Int): Bitmap {
        val source = ImageDecoder.createSource(resolver, item.contentUri())
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            // Nunca se amplía.
            val scale = min(1f, min(widthPx.toFloat() / width, heightPx.toFloat() / height))
            if (scale < 1f) {
                decoder.setTargetSize(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
    }

    /** La miniatura del sistema para videos es de baja resolución: a pantalla completa se ve borrosa. */
    private fun frame(item: MediaItem, widthPx: Int, heightPx: Int): Bitmap? = try {
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(context, item.contentUri())
            retriever.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, widthPx, heightPx)
        }
    } catch (e: RuntimeException) {
        null // Formato que el teléfono no sabe leer.
    }

    /** loadThumbnail bloquea el hilo: solo la señal puede detenerlo si la corrutina se cancela. */
    private suspend fun thumbnail(item: MediaItem, size: Size): Bitmap {
        val signal = CancellationSignal()
        return coroutineScope {
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    signal.cancel()
                }
            }
            try {
                resolver.loadThumbnail(item.contentUri(), size, signal)
            } finally {
                watcher.cancel()
            }
        }
    }
}
