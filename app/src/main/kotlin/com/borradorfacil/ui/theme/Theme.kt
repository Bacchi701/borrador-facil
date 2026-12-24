package com.borradorfacil.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import com.borradorfacil.R

val DeleteRed = Color(0xFFEF6A52)
val KeepGreen = Color(0xFF55BD7F)

/** Siempre oscuro: las fotos se ven mejor y no cambia con el tema del sistema. */
@Composable
fun BorradorTheme(content: @Composable () -> Unit) {
    val background = colorResource(R.color.background)
    val neutral = Color(0xFFF2F0EC)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = neutral,
            onPrimary = background,
            secondaryContainer = Color(0xFF34343A),
            onSecondaryContainer = neutral,
            background = background,
            onBackground = neutral,
            surface = background,
            onSurface = neutral,
            onSurfaceVariant = Color(0xFFB4B2AE),
            surfaceContainer = Color(0xFF1C1C1F),
            surfaceContainerHigh = Color(0xFF26262A),
            outline = Color(0xFF5A5A60),
            error = DeleteRed,
        ),
        content = content,
    )
}
