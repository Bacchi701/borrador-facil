package com.borradorfacil.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewSessionTest {

    private fun photo(id: Long, size: Long = 10) =
        MediaItem(id, MediaKind.PHOTO, "f$id.jpg", "Camara", size, 1000 - id)

    private fun video(id: Long, size: Long = 100) =
        MediaItem(id, MediaKind.VIDEO, "v$id.mp4", "Camara", size, 1000 - id, durationMillis = 5000)

    private val session = ReviewSession(listOf(photo(1), video(2), photo(3)))

    private fun ids(items: List<MediaItem>) = items.map { it.id }

    @Test
    fun conservarYBorrarAvanzanLaCola() {
        val kept = session.decide(1, Decision.KEEP)
        assertEquals(2L, kept.current?.id)
        val deleted = kept.decide(2, Decision.DELETE)
        assertEquals(3L, deleted.current?.id)
        assertEquals(1, deleted.keptCount)
        assertEquals(listOf(2L), ids(deleted.marked))
        assertNull(deleted.decide(3, Decision.KEEP).current)
    }

    @Test
    fun decidirSobreOtraTarjetaNoHaceNada() {
        assertSame(session, session.decide(2, Decision.DELETE))
        assertSame(session, session.decide(99, Decision.DELETE))
        // Un gesto repetido no decide sobre la siguiente.
        val once = session.decide(1, Decision.KEEP)
        assertSame(once, once.decide(1, Decision.DELETE))
    }

    @Test
    fun deshacerDevuelveLasTarjetasUnaPorUna() {
        val two = session.decide(1, Decision.KEEP).decide(2, Decision.DELETE)
        val one = two.undo()
        assertEquals(2L, one.current?.id)
        assertTrue(one.marked.isEmpty())
        val none = one.undo()
        assertEquals(1L, none.current?.id)
        assertFalse(none.canUndo)
        assertTrue(none.decisions.isEmpty())
    }

    @Test
    fun deshacerSinHistorialNoHaceNada() {
        assertFalse(session.canUndo)
        assertSame(session, session.undo())
    }

    @Test
    fun deshacerAlgoOcultoPorElFiltroVuelveAMostrarTodo() {
        val undone = session.decide(1, Decision.DELETE).withFilter(MediaFilter.VIDEOS).undo()
        assertEquals(MediaFilter.ALL, undone.filter)
        assertEquals(1L, undone.current?.id)
    }

    @Test
    fun deshacerAlgoVisibleConservaElFiltro() {
        val undone = session.withFilter(MediaFilter.PHOTOS).decide(1, Decision.KEEP).undo()
        assertEquals(MediaFilter.PHOTOS, undone.filter)
    }

    @Test
    fun losMarcadosIgnoranElFiltro() {
        val marked = session.decide(1, Decision.DELETE).withFilter(MediaFilter.VIDEOS)
        assertEquals(listOf(1L), ids(marked.marked))
    }

    @Test
    fun losBytesMarcadosSumanSoloLoQueSeBorra() {
        val result = session
            .decide(1, Decision.DELETE)
            .decide(2, Decision.DELETE)
            .decide(3, Decision.KEEP)
        assertEquals(110L, result.markedBytes)
        assertEquals(0L, session.markedBytes)
    }

    @Test
    fun rescatarPasaAConservadoYSaleDelHistorial() {
        val rescued = session.decide(1, Decision.DELETE).rescue(1)
        assertEquals(Decision.KEEP, rescued.decisions[1])
        assertTrue(rescued.marked.isEmpty())
        assertFalse(rescued.canUndo)
        assertEquals(2L, rescued.current?.id)
    }

    @Test
    fun rescatarAlgoNoMarcadoNoHaceNada() {
        val kept = session.decide(1, Decision.KEEP)
        assertSame(kept, kept.rescue(1))
        assertSame(kept, kept.rescue(2))
    }

    @Test
    fun revisarLoConservadoDejaLasMarcasDeBorrado() {
        val again = session
            .decide(1, Decision.KEEP)
            .decide(2, Decision.DELETE)
            .decide(3, Decision.KEEP)
            .reviewKeptAgain()
        assertEquals(mapOf(2L to Decision.DELETE), again.decisions)
        assertEquals(listOf(2L), again.history)
        assertEquals(listOf(1L, 3L), ids(again.pending))
    }

    @Test
    fun loEnviadoALaPapeleraDesaparece() {
        val result = session.decide(1, Decision.DELETE).decide(2, Decision.KEEP).trashed(setOf(1L))
        assertEquals(listOf(2L, 3L), ids(result.items))
        assertEquals(mapOf(2L to Decision.KEEP), result.decisions)
        assertEquals(listOf(2L), result.history)
    }

    @Test
    fun alReleerLaGaleriaSePodaElHistorialPeroNoLasDecisiones() {
        val reloaded = session
            .decide(1, Decision.DELETE)
            .decide(2, Decision.KEEP)
            .withItems(listOf(photo(4), video(2)))
        assertEquals(listOf(2L), reloaded.history)
        // Las decisiones sobreviven: el archivo puede volver a ser visible.
        assertEquals(Decision.DELETE, reloaded.decisions[1])
        assertEquals(4L, reloaded.current?.id)
    }

    @Test
    fun cadaFiltroDejaPasarSoloSuTipo() {
        assertEquals(listOf(1L, 2L, 3L), ids(session.withFilter(MediaFilter.ALL).pending))
        assertEquals(listOf(1L, 3L), ids(session.withFilter(MediaFilter.PHOTOS).pending))
        assertEquals(listOf(2L), ids(session.withFilter(MediaFilter.VIDEOS).pending))
    }
}
