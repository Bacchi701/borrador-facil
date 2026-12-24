package com.borradorfacil.ui

import com.borradorfacil.core.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwipeOutcomeTest {

    private fun outcome(offset: Float, velocity: Float = 0f) =
        swipeOutcome(offset, velocity, widthPx = 1000f, density = 2f)

    @Test
    fun `pasar el umbral a la derecha conserva y a la izquierda borra`() {
        assertEquals(Decision.KEEP, outcome(301f))
        assertEquals(Decision.DELETE, outcome(-301f))
    }

    @Test
    fun `quedarse en el umbral o antes regresa la tarjeta`() {
        assertNull(outcome(300f))
        assertNull(outcome(-120f, velocity = -200f))
        assertNull(outcome(0f, velocity = 5000f))
    }

    @Test
    fun `un lanzamiento hacia el mismo lado decide aunque el recorrido sea corto`() {
        assertEquals(Decision.KEEP, outcome(40f, velocity = 1600f))
        assertEquals(Decision.DELETE, outcome(-40f, velocity = -1600f))
    }

    @Test
    fun `un lanzamiento de regreso cancela aunque pase el umbral`() {
        assertNull(outcome(600f, velocity = -2000f))
        assertNull(outcome(-600f, velocity = 2000f))
    }

    @Test
    fun `la velocidad minima depende de la densidad`() {
        assertNull(outcome(40f, velocity = 1599f))
    }

    @Test
    fun `sin medida de la tarjeta no decide`() {
        assertNull(swipeOutcome(500f, 5000f, widthPx = 0f, density = 2f))
    }
}
