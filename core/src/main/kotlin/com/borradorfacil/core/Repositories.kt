package com.borradorfacil.core

/** Lee la galería. No puede borrar: eso lo confirma siempre el usuario en el diálogo del sistema. */
interface MediaLibrary {
    /**
     * Cambia cuando Android reconstruye su índice y reasigna los identificadores.
     * Las decisiones guardadas con otra versión no valen: apuntarían a otras fotos.
     */
    suspend fun version(): String

    /** Lo que el usuario deja ver, de más reciente a más antiguo. Sin lo que ya está en la papelera. */
    suspend fun load(): List<MediaItem>
}

/** Recuerda lo decidido para poder cerrar la app y seguir otro día. */
interface DecisionStore {
    /** Devuelve lo guardado para [libraryVersion]; si se guardó con otra versión, lo descarta. */
    suspend fun load(libraryVersion: String): Map<Long, Decision>
    suspend fun put(id: Long, decision: Decision)
    suspend fun remove(ids: Collection<Long>)
}
