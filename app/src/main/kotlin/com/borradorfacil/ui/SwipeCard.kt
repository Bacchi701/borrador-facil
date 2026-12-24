package com.borradorfacil.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.borradorfacil.R
import com.borradorfacil.core.Decision
import com.borradorfacil.ui.theme.DeleteRed
import com.borradorfacil.ui.theme.KeepGreen
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private const val COMMIT_FRACTION = 0.3f
private const val FLING_DP_PER_SECOND = 800f
private const val MAX_ROTATION_DEGREES = 8f
private const val EXIT_MILLIS = 200

/**
 * Qué decide un gesto al soltarlo. Un lanzamiento rápido manda sobre la distancia: hacia el mismo lado
 * confirma y de vuelta al centro cancela.
 */
fun swipeOutcome(offsetX: Float, velocityX: Float, widthPx: Float, density: Float): Decision? {
    if (widthPx <= 0f || offsetX == 0f) return null
    val commits = if (abs(velocityX) >= FLING_DP_PER_SECOND * density) {
        sign(velocityX) == sign(offsetX)
    } else {
        abs(offsetX) > widthPx * COMMIT_FRACTION
    }
    if (!commits) return null
    return if (offsetX > 0f) Decision.KEEP else Decision.DELETE
}

/** Posición de una tarjeta. Se lee solo al dibujar, para no recomponer en cada fotograma. */
class SwipeState {
    val offset = Animatable(Offset.Zero, Offset.VectorConverter)
    var widthPx = 0f

    suspend fun exit(decision: Decision) {
        val direction = if (decision == Decision.KEEP) 1f else -1f
        offset.animateTo(
            Offset(direction * widthPx * 1.5f, offset.value.y),
            tween(EXIT_MILLIS, easing = FastOutLinearInEasing),
        )
    }

    suspend fun settle() {
        offset.animateTo(Offset.Zero, spring(dampingRatio = 0.8f, stiffness = 500f))
    }
}

/** La escala de animación del sistema la aplica Compose: desactivada, los movimientos son instantáneos. */
@Composable
fun SwipeCard(
    state: SwipeState,
    enabled: Boolean,
    onDecide: (Decision) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentOnDecide by rememberUpdatedState(onDecide)

    // Al deshacer a media salida, la misma tarjeta regresa desde donde iba.
    LaunchedEffect(state, enabled) {
        if (enabled && state.offset.value != Offset.Zero) state.settle()
    }

    val gesture = if (!enabled) Modifier else Modifier.pointerInput(state) {
        val tracker = VelocityTracker()
        var position = Offset.Zero
        var past = false
        detectDragGestures(
            onDragStart = {
                tracker.resetTracking()
                position = state.offset.value
                past = abs(position.x) > state.widthPx * COMMIT_FRACTION
            },
            onDrag = { change, amount ->
                change.consume()
                tracker.addPosition(change.uptimeMillis, change.position)
                position += amount
                val nowPast = abs(position.x) > state.widthPx * COMMIT_FRACTION
                if (nowPast && !past) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                past = nowPast
                val target = position
                scope.launch { state.offset.snapTo(target) }
            },
            onDragEnd = {
                val decision = swipeOutcome(position.x, tracker.calculateVelocity().x, state.widthPx, density)
                if (decision != null) currentOnDecide(decision) else scope.launch { state.settle() }
            },
            onDragCancel = { scope.launch { state.settle() } },
        )
    }

    Box(
        modifier = modifier
            .onSizeChanged { state.widthPx = it.width.toFloat() }
            // El gesto va antes de la capa para medir sin la traslación ni el giro.
            .then(gesture)
            .graphicsLayer {
                val offset = state.offset.value
                translationX = offset.x
                translationY = offset.y
                if (size.width > 0f) rotationZ = offset.x / size.width * MAX_ROTATION_DEGREES
            },
    ) {
        content()
        Stamp(state, 1f, stringResource(R.string.stamp_keep), KeepGreen, Modifier.align(Alignment.TopStart))
        Stamp(state, -1f, stringResource(R.string.stamp_delete), DeleteRed, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun Stamp(state: SwipeState, direction: Float, text: String, color: Color, modifier: Modifier) {
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Black,
        maxLines = 1,
        modifier = modifier
            .padding(16.dp)
            .graphicsLayer {
                val threshold = state.widthPx * COMMIT_FRACTION
                alpha = if (threshold > 0f) (state.offset.value.x * direction / threshold).coerceIn(0f, 1f) else 0f
            }
            .border(3.dp, color, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clearAndSetSemantics {},
    )
}
