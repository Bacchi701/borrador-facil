package com.borradorfacil.macrobenchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until

internal const val TARGET_PACKAGE = "com.borradorfacil.benchmark"
private const val UI_TIMEOUT_MS = 5_000L

/**
 * El permiso se concede a mano antes de medir, para que quien prueba elija qué fotos ve la app:
 * con acceso limitado basta. Sin permiso, la medida falla aquí en vez de medir otra pantalla.
 */
internal fun MacrobenchmarkScope.waitForReview() {
    check(device.wait(Until.hasObject(By.text("Conservar")), UI_TIMEOUT_MS)) {
        "No apareció la revisión: abre la app $TARGET_PACKAGE y permite el acceso a las fotos"
    }
}
