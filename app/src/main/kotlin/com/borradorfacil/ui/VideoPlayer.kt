package com.borradorfacil.ui

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.borradorfacil.R
import java.io.IOException

/**
 * Controles y reproducción sobre la miniatura, que dibuja la tarjeta. Solo existe un reproductor
 * mientras la tarjeta está activa y el usuario pidió ver el video. [modifier] va en cada zona tocable para
 * que TalkBack encuentre ahí las mismas acciones de la tarjeta.
 */
@Composable
fun VideoPlayer(uri: Uri, active: Boolean, modifier: Modifier = Modifier) {
    var started by remember(uri) { mutableStateOf(false) }
    var paused by remember(uri) { mutableStateOf(false) }
    var failed by remember(uri) { mutableStateOf(false) }

    LaunchedEffect(active) { if (!active) started = false }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { started = false }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (!active) return@Box
        if (started) {
            VideoSurface(uri, paused, onError = { failed = true; started = false })
            // Capa que recibe el toque; el arrastre lo sigue tomando la tarjeta.
            Box(
                Modifier
                    .fillMaxSize()
                    .then(modifier)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = stringResource(if (paused) R.string.video_play else R.string.video_pause),
                    ) { paused = !paused },
            )
        }
        if (!started || paused) {
            val label = stringResource(R.string.video_play)
            Icon(
                painter = painterResource(R.drawable.ic_play),
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .then(modifier)
                    .clickable(onClickLabel = label) {
                        failed = false
                        paused = false
                        started = true
                    }
                    .padding(16.dp),
            )
        }
        if (failed) {
            Text(
                stringResource(R.string.video_error),
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(12.dp),
            )
        }
    }
}

@Composable
private fun VideoSurface(uri: Uri, paused: Boolean, onError: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val player = remember(uri) { MediaPlayer() }
    var prepared by remember(player) { mutableStateOf(false) }
    var ratio by remember(player) { mutableFloatStateOf(0f) }
    val currentOnError by rememberUpdatedState(onError)

    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, prepared, paused) {
        if (prepared) if (paused) player.pause() else player.start()
    }

    AndroidView(
        factory = { viewContext ->
            TextureView(viewContext).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var surface: Surface? = null

                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        val first = surface == null
                        val newSurface = Surface(texture).also { surface = it }
                        try {
                            player.setSurface(newSurface)
                            if (!first) return
                            player.setOnVideoSizeChangedListener { _, w, h ->
                                if (w > 0 && h > 0) ratio = w.toFloat() / h
                            }
                            player.setOnPreparedListener { prepared = true }
                            player.setOnErrorListener { _, _, _ ->
                                currentOnError()
                                true
                            }
                            player.isLooping = true
                            player.setDataSource(context, uri)
                            player.prepareAsync()
                        } catch (e: IOException) {
                            currentOnError()
                        } catch (e: RuntimeException) {
                            currentOnError() // SecurityException o estado no válido.
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        surface?.release()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                }
            }
        },
        modifier = if (ratio > 0f) Modifier.aspectRatio(ratio) else Modifier.fillMaxSize(),
    )
}
