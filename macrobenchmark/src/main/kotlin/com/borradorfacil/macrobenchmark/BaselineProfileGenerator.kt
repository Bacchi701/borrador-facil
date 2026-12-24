package com.borradorfacil.macrobenchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Genera el perfil que Android compila de antemano al instalar la app. El resultado se copia a
 * `app/src/main/baseline-prof.txt`.
 *
 * Desliza un poco y suelta: ejercita el gesto sin decidir sobre ninguna foto del teléfono.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val profileRule = BaselineProfileRule()

    @Test
    fun startupAndSwipe() = profileRule.collect(
        packageName = TARGET_PACKAGE,
        // Un recorrido tan corto se estabiliza en pocas vueltas.
        maxIterations = 5,
        stableIterations = 2,
        includeInStartupProfile = true,
        filterPredicate = { "Lcom/borradorfacil/" in it },
    ) {
        pressHome()
        startActivityAndWait()
        waitForReview()
        val x = device.displayWidth / 2
        val y = device.displayHeight / 2
        device.swipe(x, y, x + device.displayWidth / 10, y, 40)
        device.waitForIdle()
    }
}
