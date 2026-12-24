package com.borradorfacil.data

import android.content.Context
import android.content.IntentSender
import android.provider.MediaStore
import com.borradorfacil.core.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Prepara el diálogo del sistema que confirma el envío a la papelera. */
class TrashRequests(context: Context) {

    private val resolver = context.applicationContext.contentResolver

    suspend fun create(items: List<MediaItem>): IntentSender = withContext(Dispatchers.IO) {
        MediaStore.createTrashRequest(resolver, items.map { it.contentUri() }, true).intentSender
    }
}
