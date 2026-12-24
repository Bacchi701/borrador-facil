package com.borradorfacil

import android.content.Context
import com.borradorfacil.core.DecisionStore
import com.borradorfacil.core.MediaLibrary
import com.borradorfacil.data.BitmapLoader
import com.borradorfacil.data.MediaStoreLibrary
import com.borradorfacil.data.SqliteDecisionStore
import com.borradorfacil.data.TrashRequests

/** Inyección a mano: cada objeto se crea la primera vez que se usa. */
class AppContainer(context: Context) {
    private val context = context.applicationContext

    val library: MediaLibrary by lazy { MediaStoreLibrary(this.context) }
    val decisions: DecisionStore by lazy { SqliteDecisionStore(this.context) }
    val bitmaps: BitmapLoader by lazy { BitmapLoader(this.context) }
    val trashRequests: TrashRequests by lazy { TrashRequests(this.context) }
}
