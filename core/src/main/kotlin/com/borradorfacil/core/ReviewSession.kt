package com.borradorfacil.core

/**
 * Estado de la revisión. Es inmutable: cada acción devuelve una sesión nueva.
 * Nada de aquí borra archivos; solo lleva la cuenta de lo que el usuario decidió.
 */
data class ReviewSession(
    val items: List<MediaItem> = emptyList(),
    val decisions: Map<Long, Decision> = emptyMap(),
    val filter: MediaFilter = MediaFilter.ALL,
    /** Decisiones de esta sesión, la última al final. Es lo que se puede deshacer. */
    val history: List<Long> = emptyList(),
) {
    /** Lo que falta por revisar con el filtro actual. El primero es la tarjeta visible. */
    val pending: List<MediaItem> by lazy {
        items.filter { it.id !in decisions && filter.accepts(it) }
    }

    /** Lo marcado para borrar, sin importar el filtro: nada marcado debe quedar oculto. */
    val marked: List<MediaItem> by lazy { items.filter { decisions[it.id] == Decision.DELETE } }

    val markedBytes: Long by lazy { marked.sumOf { it.sizeBytes } }

    val keptCount: Int by lazy { items.count { decisions[it.id] == Decision.KEEP } }

    val current: MediaItem? get() = pending.firstOrNull()

    val canUndo: Boolean get() = history.isNotEmpty()

    /** Ignora lo que no sea la tarjeta visible: un gesto repetido no decide sobre la siguiente. */
    fun decide(id: Long, decision: Decision): ReviewSession {
        if (id != current?.id) return this
        return copy(decisions = decisions + (id to decision), history = history + id)
    }

    /** Devuelve la última tarjeta a la cola. Si el filtro la escondería, vuelve a mostrar todo. */
    fun undo(): ReviewSession {
        val id = history.lastOrNull() ?: return this
        val item = items.firstOrNull { it.id == id }
        return copy(
            decisions = decisions - id,
            history = history.dropLast(1),
            filter = if (item == null || filter.accepts(item)) filter else MediaFilter.ALL,
        )
    }

    /** Salva algo marcado para borrar: pasa a conservado. */
    fun rescue(id: Long): ReviewSession {
        if (decisions[id] != Decision.DELETE) return this
        return copy(decisions = decisions + (id to Decision.KEEP), history = history - id)
    }

    /** Vuelve a poner en la cola todo lo conservado. */
    fun reviewKeptAgain(): ReviewSession {
        val kept = decisions.filterValues { it == Decision.KEEP }.keys
        return copy(decisions = decisions - kept, history = history.filterNot { it in kept })
    }

    /** Los archivos de [ids] ya están en la papelera del sistema. */
    fun trashed(ids: Set<Long>): ReviewSession = copy(
        items = items.filterNot { it.id in ids },
        decisions = decisions - ids,
        history = history.filterNot { it in ids },
    )

    /** Galería recién leída: pudo cambiar mientras la app estaba en segundo plano. */
    fun withItems(newItems: List<MediaItem>): ReviewSession {
        val ids = newItems.mapTo(HashSet()) { it.id }
        return copy(items = newItems, history = history.filter { it in ids })
    }

    fun withFilter(newFilter: MediaFilter): ReviewSession = copy(filter = newFilter)
}
