package com.borradorfacil.ui

import android.graphics.Color
import android.os.Bundle
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.borradorfacil.BorradorApplication
import com.borradorfacil.R
import com.borradorfacil.core.MediaItem
import com.borradorfacil.data.BitmapLoader
import com.borradorfacil.ui.theme.BorradorTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val container by lazy { (application as BorradorApplication).container }
    private val viewModel: ReviewViewModel by viewModels { ReviewViewModel.Factory }

    private val trashDialog = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        viewModel.onTrashResult(it.resultCode == RESULT_OK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // La app es siempre oscura: iconos claros en las barras aunque el sistema esté en modo claro.
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.trashBatches.collect { batch ->
                    // El lote ya salió del canal: aunque la pantalla se detenga, no puede perderse.
                    withContext(NonCancellable) { openTrashDialog(batch) }
                }
            }
        }

        setContent {
            BorradorTheme { BorradorApp(viewModel, container.bitmaps) }
        }
    }

    override fun onResume() {
        super.onResume()
        // El permiso y la galería pueden cambiar mientras la app no está al frente.
        viewModel.onAccess(mediaAccess())
    }

    private suspend fun openTrashDialog(batch: List<MediaItem>) {
        try {
            val sender = container.trashRequests.create(batch)
            trashDialog.launch(IntentSenderRequest.Builder(sender).build())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            viewModel.onTrashFailed()
        }
    }
}

@Composable
private fun BorradorApp(viewModel: ReviewViewModel, bitmaps: BitmapLoader) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current

    LaunchedEffect(state.failed, state.lastTrashedBytes) {
        val bytes = state.lastTrashedBytes
        val message = when {
            state.failed -> resources.getString(R.string.message_failed)
            bytes != null ->
                resources.getString(R.string.message_trashed, Formatter.formatShortFileSize(context, bytes))
            else -> return@LaunchedEffect
        }
        snackbar.showSnackbar(message)
        viewModel.dismissMessage()
    }

    Surface(Modifier.fillMaxSize()) {
        Box {
            when {
                state.access == MediaAccess.DENIED -> AccessScreen()
                state.screen == Screen.MARKED -> MarkedScreen(state, viewModel, bitmaps)
                else -> ReviewScreen(state, viewModel, bitmaps)
            }
            // Por encima de los botones de abajo, para no taparlos.
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 88.dp))
        }
    }
}
