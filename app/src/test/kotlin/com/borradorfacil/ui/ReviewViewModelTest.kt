package com.borradorfacil.ui

import com.borradorfacil.core.Decision
import com.borradorfacil.core.DecisionStore
import com.borradorfacil.core.MediaFilter
import com.borradorfacil.core.MediaItem
import com.borradorfacil.core.MediaKind
import com.borradorfacil.core.MediaLibrary
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModelTest {

    private class FakeLibrary(var items: List<MediaItem>) : MediaLibrary {
        var version = "v1"
        var error: Exception? = null
        var gate: CompletableDeferred<Unit>? = null
        var loads = 0

        override suspend fun version(): String {
            error?.let { throw it }
            return version
        }

        override suspend fun load(): List<MediaItem> {
            loads++
            gate?.await()
            return items
        }
    }

    private class FakeStore : DecisionStore {
        var version: String? = null
        val rows = LinkedHashMap<Long, Decision>()
        var error: Exception? = null
        var loadGate: CompletableDeferred<Unit>? = null

        /** La primera escritura tarda más: si no se serializan, llegarían al revés. */
        var slowPut = 0L

        override suspend fun load(libraryVersion: String): Map<Long, Decision> {
            loadGate?.await()
            error?.let { throw it }
            if (version != libraryVersion) {
                rows.clear()
                version = libraryVersion
            }
            return rows.toMap()
        }

        override suspend fun put(id: Long, decision: Decision) {
            val wait = slowPut
            slowPut = 0
            delay(wait)
            error?.let { throw it }
            rows[id] = decision
        }

        override suspend fun remove(ids: Collection<Long>) {
            error?.let { throw it }
            ids.forEach { rows.remove(it) }
        }
    }

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun item(id: Long, kind: MediaKind = MediaKind.PHOTO) =
        MediaItem(id, kind, "f$id", null, 10, 10_000 - id)

    private fun items(count: Int) = (1L..count).map { item(it) }

    private val library = FakeLibrary(items(3))
    private val store = FakeStore()
    private val batches = mutableListOf<List<MediaItem>>()

    private fun test(block: suspend TestScope.(ReviewViewModel) -> Unit) = runTest(dispatcher) {
        val model = ReviewViewModel(library, store)
        // Sin confinar: advanceUntilIdle no espera a las tareas de fondo.
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.trashBatches.collect { batches += it }
        }
        block(model)
    }

    private fun TestScope.open(model: ReviewViewModel) {
        model.onAccess(MediaAccess.FULL)
        advanceUntilIdle()
    }

    private val ReviewViewModel.session get() = state.value.session

    private fun TestScope.mark(model: ReviewViewModel, count: Int) {
        repeat(count) { model.decide(model.session.current!!.id, Decision.DELETE) }
        advanceUntilIdle()
    }

    // Como MediaStore: lo enviado a la papelera ya no aparece al releer.
    private fun accept(model: ReviewViewModel) {
        val ids = batches.last().map { it.id }.toSet()
        library.items = library.items.filterNot { it.id in ids }
        model.onTrashResult(true)
    }

    @Test
    fun sinPermisoNoLeeNada() = test { model ->
        model.onAccess(MediaAccess.DENIED)
        advanceUntilIdle()
        assertEquals(0, library.loads)
        assertEquals(MediaAccess.DENIED, model.state.value.access)
    }

    @Test
    fun cargaLaGaleriaConLoGuardado() = test { model ->
        store.version = "v1"
        store.rows[1] = Decision.KEEP
        open(model)
        assertFalse(model.state.value.loading)
        assertEquals(2L, model.session.current?.id)
    }

    @Test
    fun noSeDecideNiSeGuardaAntesDeCargarLoGuardado() = test { model ->
        store.loadGate = CompletableDeferred()
        model.onAccess(MediaAccess.FULL)
        advanceUntilIdle()
        model.decide(1, Decision.DELETE)
        advanceUntilIdle()
        assertTrue(model.state.value.loading)
        assertNull(model.session.current)
        store.loadGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(store.rows.isEmpty())
        assertEquals(1L, model.session.current?.id)
    }

    @Test
    fun cadaDecisionSeGuardaYDeshacerBorraLaFila() = test { model ->
        open(model)
        model.decide(1, Decision.DELETE)
        model.decide(2, Decision.KEEP)
        advanceUntilIdle()
        assertEquals(mapOf(1L to Decision.DELETE, 2L to Decision.KEEP), store.rows.toMap())
        model.undo()
        advanceUntilIdle()
        assertEquals(mapOf(1L to Decision.DELETE), store.rows.toMap())
        model.undo()
        model.undo()
        advanceUntilIdle()
        assertTrue(store.rows.isEmpty())
        assertEquals(1L, model.session.current?.id)
    }

    @Test
    fun unaDecisionIgnoradaNoSeGuarda() = test { model ->
        open(model)
        model.decide(3, Decision.DELETE)
        advanceUntilIdle()
        assertTrue(store.rows.isEmpty())
    }

    @Test
    fun lasEscriturasLleganEnElOrdenDeLasLlamadas() = test { model ->
        open(model)
        store.slowPut = 1000
        model.decide(1, Decision.DELETE)
        model.undo()
        advanceUntilIdle()
        assertTrue(store.rows.isEmpty())
    }

    @Test
    fun rescatarYRevisarLoConservadoSeGuardan() = test { model ->
        open(model)
        model.decide(1, Decision.DELETE)
        model.decide(2, Decision.DELETE)
        model.openMarked()
        assertEquals(Screen.MARKED, model.state.value.screen)
        model.rescue(1)
        model.closeMarked()
        advanceUntilIdle()
        assertEquals(Screen.REVIEW, model.state.value.screen)
        assertEquals(Decision.KEEP, store.rows[1])
        model.reviewKeptAgain()
        advanceUntilIdle()
        assertEquals(mapOf(2L to Decision.DELETE), store.rows.toMap())
        assertEquals(1L, model.session.current?.id)
    }

    @Test
    fun elFiltroCambiaLaTarjetaVisible() = test { model ->
        library.items = listOf(item(1), item(2, MediaKind.VIDEO))
        open(model)
        model.setFilter(MediaFilter.VIDEOS)
        assertEquals(2L, model.session.current?.id)
    }

    @Test
    fun recargarNoVuelveAMostrarLaCarga() = test { model ->
        open(model)
        library.gate = CompletableDeferred()
        library.items = items(4)
        model.onAccess(MediaAccess.PARTIAL)
        advanceUntilIdle()
        assertFalse(model.state.value.loading)
        assertEquals(MediaAccess.PARTIAL, model.state.value.access)
        library.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(4, model.session.items.size)
    }

    @Test
    fun loDecididoDuranteUnaRecargaNoSePierde() = test { model ->
        open(model)
        library.gate = CompletableDeferred()
        model.onAccess(MediaAccess.FULL)
        advanceUntilIdle()
        model.decide(1, Decision.DELETE)
        library.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(Decision.DELETE, model.session.decisions[1])
        assertEquals(2L, model.session.current?.id)
        assertEquals(Decision.DELETE, store.rows[1])
    }

    @Test
    fun siCambiaLaVersionSeDescartanLasDecisiones() = test { model ->
        open(model)
        model.decide(1, Decision.DELETE)
        advanceUntilIdle()
        library.version = "v2"
        open(model)
        assertTrue(model.session.decisions.isEmpty())
        assertTrue(store.rows.isEmpty())
        assertEquals("v2", store.version)
        assertFalse(model.state.value.loading)
    }

    @Test
    fun borrarEnviaLoMarcadoYLimpiaElRegistro() = test { model ->
        open(model)
        mark(model, 2)
        model.openMarked()
        model.requestTrash()
        assertTrue(model.state.value.trashing)
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L), batches.single().map { it.id })
        accept(model)
        advanceUntilIdle()
        val state = model.state.value
        assertFalse(state.trashing)
        assertEquals(Screen.REVIEW, state.screen)
        assertEquals(20L, state.lastTrashedBytes)
        assertEquals(listOf(3L), state.session.items.map { it.id })
        assertTrue(store.rows.isEmpty())
        model.dismissMessage()
        assertNull(model.state.value.lastTrashedBytes)
    }

    @Test
    fun cancelarElDialogoConservaLasMarcas() = test { model ->
        open(model)
        mark(model, 2)
        model.openMarked()
        model.requestTrash()
        advanceUntilIdle()
        model.onTrashResult(false)
        advanceUntilIdle()
        assertFalse(model.state.value.trashing)
        assertNull(model.state.value.lastTrashedBytes)
        assertEquals(Screen.MARKED, model.state.value.screen)
        assertEquals(2, model.session.marked.size)
        assertEquals(2, store.rows.size)
    }

    @Test
    fun masDeQuinientosVanEnTandas() = test { model ->
        library.items = items(1201)
        open(model)
        mark(model, 1201)
        model.requestTrash()
        advanceUntilIdle()
        repeat(3) {
            accept(model)
            advanceUntilIdle()
        }
        assertEquals(listOf(500, 500, 201), batches.map { it.size })
        assertFalse(model.state.value.trashing)
        assertEquals(12_010L, model.state.value.lastTrashedBytes)
        assertTrue(model.session.items.isEmpty())
        assertTrue(store.rows.isEmpty())
    }

    @Test
    fun cancelarLaSegundaTandaAnunciaLaPrimera() = test { model ->
        library.items = items(600)
        open(model)
        mark(model, 600)
        model.requestTrash()
        advanceUntilIdle()
        accept(model)
        advanceUntilIdle()
        model.onTrashResult(false)
        advanceUntilIdle()
        assertFalse(model.state.value.trashing)
        assertEquals(5_000L, model.state.value.lastTrashedBytes)
        assertEquals(100, model.session.marked.size)
        assertEquals(100, store.rows.size)
    }

    @Test
    fun loQueYaNoExisteNoSePideBorrar() = test { model ->
        open(model)
        mark(model, 2)
        library.items = listOf(item(2), item(3))
        model.requestTrash()
        advanceUntilIdle()
        assertEquals(listOf(2L), batches.single().map { it.id })
    }

    @Test
    fun siYaNoQuedaNadaMarcadoNoSeAbreElDialogo() = test { model ->
        open(model)
        mark(model, 1)
        library.items = listOf(item(2), item(3))
        model.requestTrash()
        advanceUntilIdle()
        assertTrue(batches.isEmpty())
        assertFalse(model.state.value.trashing)
        assertNull(model.state.value.lastTrashedBytes)
    }

    @Test
    fun conLaVersionCambiadaNoSePideBorrarNada() = test { model ->
        open(model)
        mark(model, 2)
        library.version = "v2"
        model.requestTrash()
        advanceUntilIdle()
        assertTrue(batches.isEmpty())
        assertFalse(model.state.value.trashing)
    }

    @Test
    fun mientrasSeBorraNoSeRecarga() = test { model ->
        open(model)
        mark(model, 1)
        model.requestTrash()
        advanceUntilIdle()
        val loads = library.loads
        open(model)
        assertEquals(loads, library.loads)
    }

    @Test
    fun siElDialogoFallaSeAvisaYSeConservanLasMarcas() = test { model ->
        open(model)
        mark(model, 1)
        model.requestTrash()
        advanceUntilIdle()
        model.onTrashFailed()
        assertTrue(model.state.value.failed)
        assertFalse(model.state.value.trashing)
        assertEquals(1, model.session.marked.size)
        model.dismissMessage()
        assertFalse(model.state.value.failed)
    }

    @Test
    fun unErrorAlLeerNoCierraLaAppYSePuedeReintentar() = test { model ->
        library.error = SecurityException()
        open(model)
        assertTrue(model.state.value.failed)
        assertFalse(model.state.value.loading)
        library.error = null
        open(model)
        assertFalse(model.state.value.failed)
        assertEquals(3, model.session.items.size)
    }

    @Test
    fun unErrorAlCargarLoGuardadoNoDejaDecidir() = test { model ->
        store.error = IOException()
        open(model)
        assertTrue(model.state.value.failed)
        assertFalse(model.state.value.loading)
        assertNull(model.session.current)
    }

    @Test
    fun unErrorAlGuardarSeAvisa() = test { model ->
        open(model)
        store.error = IOException()
        model.decide(1, Decision.KEEP)
        advanceUntilIdle()
        assertTrue(model.state.value.failed)
    }

    @Test
    fun unErrorAlReleerAntesDeBorrarSeAvisa() = test { model ->
        open(model)
        mark(model, 1)
        library.error = IOException()
        model.requestTrash()
        advanceUntilIdle()
        assertTrue(model.state.value.failed)
        assertFalse(model.state.value.trashing)
        assertTrue(batches.isEmpty())
    }

    @Test
    fun elEstadoInicialNoTienePermiso() = test { model ->
        assertEquals(MediaAccess.DENIED, model.state.first().access)
    }
}
