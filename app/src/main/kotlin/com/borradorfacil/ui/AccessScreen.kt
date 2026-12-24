package com.borradorfacil.ui

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.borradorfacil.R

@Composable
fun AccessScreen() {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var blocked by rememberSaveable { mutableStateOf(false) }
    // El acceso nuevo lo lee la actividad en onResume; aquí solo importa el rechazo.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        blocked = activity != null &&
            activity.mediaAccess() == MediaAccess.DENIED &&
            activity.mayBePermanentlyDenied()
    }
    val request = { launcher.launch(mediaPermissions()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.access_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.access_why), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(R.string.access_privacy),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (blocked) {
            Text(stringResource(R.string.access_settings_hint), style = MaterialTheme.typography.bodyMedium)
        }
        Button(
            onClick = { if (blocked) context.openAppSettings() else request() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(if (blocked) R.string.access_settings_button else R.string.access_button))
        }
        // Cerrar el diálogo sin responder se ve igual que un bloqueo, así que se puede reintentar.
        if (blocked) {
            TextButton(onClick = request, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.access_button))
            }
        }
    }
}
