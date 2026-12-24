package com.borradorfacil.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.borradorfacil.BorradorApplication
import com.borradorfacil.core.Decision
import com.borradorfacil.core.DecisionStore
import com.borradorfacil.core.MediaFilter
import com.borradorfacil.core.MediaItem
import com.borradorfacil.core.MediaLibrary
import com.borradorfacil.core.ReviewSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ReviewViewModel(
    private val library: MediaLibrary,
    private val decisions: DecisionStore,
) : ViewModel() {

    private val _state = MutableStateFlow(ReviewUiState())
    val state: StateFlow<ReviewUiState> = _state.asStateFlow()

    private val batches = Channel<List<MediaItem>>(Channel.BUFFERED)

    /** Cada lista pide a la pantalla que abra el diálogo del sistema. */
    val trashBatches: Flow<List<MediaItem>> = batches.receiveAsFlow()

    // El Mutex atiende por orden de llegada: la base recibe las operaciones como se pidieron.
    private val storeLock = Mutex()

    /** Versión de la galería cuyas decisiones están en memoria; null si aún no se cargaron. */
    private var loadedVersion: String? = null
    private var loadJob: Job? = null
    private var loadFailed = false

    private var pendingBatch: List<MediaItem>? = null
    private var trashedBytes = 0L

    fun onAccess(access: MediaAccess) {
        _state.update { it.copy(access = access) }
        if (_state.value.trashing) return
        loadJob?.cancel()
        if (access == MediaAccess.DENIED) return
        if (_state.value.session.items.isEmpty()) _state.update { it.copy(loading = true) }
        loadJob = viewModelScope.launch {
            try {
                reload()
                if (loadFailed) {
                    loadFailed = false
                    _state.update { it.copy(failed = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loadFailed = true
                _state.update { it.copy(failed = true, loading = false) }
            }
        }
    }

    fun decide(id: Long, decision: Decision) {
        val previous = change { it.decide(id, decision) }
        if (previous.current?.id == id) write { decisions.put(id, decision) }
    }

    fun undo() {
        val id = change { it.undo() }.history.lastOrNull() ?: return
        write { decisions.remove(listOf(id)) }
    }

    fun rescue(id: Long) {
        val previous = change { it.rescue(id) }
        if (previous.decisions[id] == Decision.DELETE) write { decisions.put(id, Decision.KEEP) }
    }

    fun setFilter(filter: MediaFilter) {
        change { it.withFilter(filter) }
    }

    fun reviewKeptAgain() {
        val previous = change { it.reviewKeptAgain() }
        val kept = previous.decisions.filterValues { it == Decision.KEEP }.keys
        if (kept.isNotEmpty()) write { decisions.remove(kept) }
    }

    fun openMarked() = _state.update { it.copy(screen = Screen.MARKED) }

    fun closeMarked() = _state.update { it.copy(screen = Screen.REVIEW) }

    fun requestTrash() {
        if (_state.value.trashing) return
        loadJob?.cancel()
        trashedBytes = 0
        _state.update { it.copy(trashing = true, failed = false, lastTrashedBytes = null) }
        emitNextBatch()
    }

    fun onTrashResult(accepted: Boolean) {
        val batch = pendingBatch ?: return
        pendingBatch = null
        if (!accepted) {
            _state.update {
                it.copy(trashing = false, lastTrashedBytes = trashedBytes.takeIf { bytes -> bytes > 0 })
            }
            return
        }
        val ids = batch.mapTo(HashSet()) { it.id }
        trashedBytes += batch.sumOf { it.sizeBytes }
        change { it.trashed(ids) }
        write { decisions.remove(ids) }
        if (_state.value.session.marked.isEmpty()) finishTrash() else emitNextBatch()
    }

    fun onTrashFailed() {
        pendingBatch = null
        _state.update { it.copy(trashing = false, failed = true) }
    }

    fun dismissMessage() = _state.update { it.copy(failed = false, lastTrashedBytes = null) }

    /** Relee antes de cada tanda: pedir el borrado de algo que ya no existe falla entero. */
    private fun emitNextBatch() {
        viewModelScope.launch {
            try {
                reload()
                val batch = _state.value.session.marked.take(BATCH_SIZE)
                if (batch.isEmpty()) {
                    finishTrash()
                } else {
                    pendingBatch = batch
                    batches.send(batch)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(trashing = false, failed = true, loading = false) }
            }
        }
    }

    private fun finishTrash() {
        _state.update {
            if (trashedBytes > 0) {
                it.copy(trashing = false, screen = Screen.REVIEW, lastTrashedBytes = trashedBytes)
            } else {
                it.copy(trashing = false)
            }
        }
    }

    private suspend fun reload() {
        val version = library.version()
        if (version == loadedVersion) {
            val items = library.load()
            // Sobre la sesión más reciente: no se pierde lo decidido mientras se leía.
            _state.update { it.copy(loading = false, session = it.session.withItems(items)) }
            return
        }
        // Primera carga, o los identificadores cambiaron: sin tarjeta no se puede decidir
        // nada hasta saber qué decisiones siguen valiendo.
        loadedVersion = null
        _state.update {
            it.copy(loading = true, session = ReviewSession(filter = it.session.filter))
        }
        val items = library.load()
        val saved = storeLock.withLock { decisions.load(version) }
        _state.update {
            it.copy(loading = false, session = ReviewSession(items, saved, it.session.filter))
        }
        loadedVersion = version
    }

    /** Aplica [transform] a la sesión y devuelve la anterior. */
    private fun change(transform: (ReviewSession) -> ReviewSession): ReviewSession =
        _state.getAndUpdate { it.copy(session = transform(it.session)) }.session

    private fun write(operation: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                storeLock.withLock { operation() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(failed = true, loading = false) }
            }
        }
    }

    companion object {
        const val BATCH_SIZE = 500

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                val container = (app as BorradorApplication).container
                ReviewViewModel(container.library, container.decisions)
            }
        }
    }
}
