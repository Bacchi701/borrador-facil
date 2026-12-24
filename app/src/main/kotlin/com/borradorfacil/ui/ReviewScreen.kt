package com.borradorfacil.ui

import android.graphics.Bitmap
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borradorfacil.R
import com.borradorfacil.core.Decision
import com.borradorfacil.core.MediaFilter
import com.borradorfacil.core.MediaItem
import com.borradorfacil.core.MediaKind
import com.borradorfacil.core.ReviewSession
import com.borradorfacil.data.BitmapLoader
import com.borradorfacil.data.contentUri
import com.borradorfacil.ui.theme.DeleteRed
import com.borradorfacil.ui.theme.KeepGreen
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

/** Tarjetas en pantalla: sus posiciones y las que van saliendo, que no bloquean a la siguiente. */
private class DeckState {
    val cards = HashMap<Long, SwipeState>()
    val leaving = mutableStateListOf<MediaItem>()
}

@Composable
fun ReviewScreen(state: ReviewUiState, viewModel: ReviewViewModel, bitmaps: BitmapLoader) {
    val session = state.session
    val current = session.current
    val deck = remember { DeckState() }
    val scope = rememberCoroutineScope()

    // Gestos, botones y TalkBack pasan por aquí, con la tarjeta concreta sobre la que actuaron.
    fun commit(item: MediaItem, decision: Decision) {
        if (deck.leaving.any { it.id == item.id }) return
        val card = deck.cards[item.id]
        if (card == null) {
            viewModel.decide(item.id, decision)
            return
        }
        deck.leaving.add(item)
        viewModel.decide(item.id, decision)
        scope.launch {
            try {
                card.exit(decision)
            } finally {
                deck.leaving.remove(item)
            }
            if (viewModel.state.value.session.current?.id == item.id) card.settle()
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(session, onFilter = viewModel::setFilter, onMarked = viewModel::openMarked)
        if (state.access == MediaAccess.PARTIAL) PartialRow()

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp)) {
            val width = constraints.maxWidth
            val height = constraints.maxHeight

            // La segunda ya se decodifica al componerse detrás; aquí se adelanta la tercera.
            val third = session.pending.getOrNull(2)
            LaunchedEffect(third, width, height) {
                if (third != null) bitmaps.full(third, width, height)
            }

            if (current == null) {
                if (state.loading) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                } else {
                    Finished(session, viewModel)
                }
            }

            // Si se deshace a media salida, la tarjeta deja de estar decidida y vuelve a la pila.
            val flying = deck.leaving.filter { it.id in session.decisions }
            for (item in session.pending.take(2).asReversed() + flying) {
                key(item.id) {
                    Card(
                        item = item,
                        deck = deck,
                        top = item.id == current?.id,
                        bitmaps = bitmaps,
                        widthPx = width,
                        heightPx = height,
                        onDecide = { commit(item, it) },
                    )
                }
            }
        }

        if (current != null) Caption(current)

        if (session.items.isNotEmpty()) {
            Actions(
                hasCard = current != null,
                canUndo = session.canUndo,
                onDelete = { current?.let { commit(it, Decision.DELETE) } },
                onUndo = viewModel::undo,
                onKeep = { current?.let { commit(it, Decision.KEEP) } },
            )
        }
    }
}

@Composable
private fun TopBar(session: ReviewSession, onFilter: (MediaFilter) -> Unit, onMarked: () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MediaFilter.entries.forEach { filter ->
                val label = when (filter) {
                    MediaFilter.ALL -> R.string.filter_all
                    MediaFilter.PHOTOS -> R.string.filter_photos
                    MediaFilter.VIDEOS -> R.string.filter_videos
                }
                FilterChip(
                    selected = session.filter == filter,
                    onClick = { onFilter(filter) },
                    label = { Text(stringResource(label), maxLines = 1) },
                )
            }
        }
        TextButton(onClick = onMarked, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.marked_button, session.marked.size))
        }
    }
}

@Composable
private fun PartialRow() {
    // El nuevo acceso lo lee la actividad en onResume.
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {}
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.partial_notice),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { launcher.launch(mediaPermissions()) }) {
            Text(stringResource(R.string.partial_button))
        }
    }
}

/** null mientras carga; con bitmap null, el archivo no se pudo leer. */
private class Loaded(val bitmap: Bitmap?)

@Composable
private fun Card(
    item: MediaItem,
    deck: DeckState,
    top: Boolean,
    bitmaps: BitmapLoader,
    widthPx: Int,
    heightPx: Int,
    onDecide: (Decision) -> Unit,
) {
    val swipe = remember { SwipeState() }
    DisposableEffect(swipe) {
        deck.cards[item.id] = swipe
        onDispose { deck.cards.remove(item.id, swipe) }
    }
    val loaded by produceState(bitmaps.cached(item)?.let(::Loaded), item, widthPx, heightPx) {
        value = Loaded(bitmaps.full(item, widthPx, heightPx))
    }

    val description = stringResource(
        if (item.kind == MediaKind.VIDEO) R.string.video_description else R.string.photo_description,
        item.name,
    )
    val keep = stringResource(R.string.action_keep)
    val delete = stringResource(R.string.action_delete)
    val actions = Modifier.semantics {
        customActions = listOf(
            CustomAccessibilityAction(keep) { onDecide(Decision.KEEP); true },
            CustomAccessibilityAction(delete) { onDecide(Decision.DELETE); true },
        )
    }

    SwipeCard(
        state = swipe,
        enabled = top,
        onDecide = onDecide,
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (top) {
                    actions.semantics(mergeDescendants = true) { contentDescription = description }
                } else {
                    Modifier.clearAndSetSemantics {}
                },
            ),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            val result = loaded
            val bitmap = result?.bitmap
            if (bitmap != null) {
                Image(
                    bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (result != null) {
                Column(
                    Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // En videos el botón de reproducir ocupa el centro: el texto va debajo.
                    if (item.kind == MediaKind.VIDEO) Box(Modifier.size(width = 0.dp, height = 96.dp))
                    Text(item.name, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(R.string.unreadable),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (item.kind == MediaKind.VIDEO) {
                VideoPlayer(remember(item) { item.contentUri() }, active = top, modifier = actions)
            }
        }
    }
}

@Composable
private fun Caption(item: MediaItem) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val where = remember(item, formatter) {
        val date = item.takenAtMillis.takeIf { it > 0 }?.let {
            formatter.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
        }
        listOfNotNull(date, item.album).joinToString(" · ")
    }
    val details = remember(item, context) {
        val duration = if (item.kind == MediaKind.VIDEO) {
            DateUtils.formatElapsedTime(item.durationMillis / 1000)
        } else {
            null
        }
        listOfNotNull(Formatter.formatShortFileSize(context, item.sizeBytes), duration).joinToString(" · ")
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(where, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            details,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun Actions(
    hasCard: Boolean,
    canUndo: Boolean,
    onDelete: () -> Unit,
    onUndo: () -> Unit,
    onKeep: () -> Unit,
) {
    val dark = MaterialTheme.colorScheme.background
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = onDelete,
            enabled = hasCard,
            colors = ButtonDefaults.buttonColors(containerColor = DeleteRed, contentColor = dark),
            contentPadding = PaddingValues(4.dp),
            modifier = Modifier.weight(1f).heightIn(min = 64.dp),
        ) { ActionLabel(R.drawable.ic_delete, R.string.action_delete) }
        OutlinedButton(
            onClick = onUndo,
            enabled = canUndo,
            contentPadding = PaddingValues(4.dp),
            modifier = Modifier.weight(1f).heightIn(min = 64.dp),
        ) { ActionLabel(R.drawable.ic_undo, R.string.action_undo) }
        Button(
            onClick = onKeep,
            enabled = hasCard,
            colors = ButtonDefaults.buttonColors(containerColor = KeepGreen, contentColor = dark),
            contentPadding = PaddingValues(4.dp),
            modifier = Modifier.weight(1f).heightIn(min = 64.dp),
        ) { ActionLabel(R.drawable.ic_keep, R.string.action_keep) }
    }
}

@Composable
private fun RowScope.ActionLabel(icon: Int, text: Int) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(icon), contentDescription = null)
        Text(
            stringResource(text),
            maxLines = 1,
            // Con letra grande en pantallas angostas se reduce en vez de cortarse.
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp),
        )
    }
}

@Composable
private fun Finished(session: ReviewSession, viewModel: ReviewViewModel) {
    val hidden = remember(session) {
        if (session.filter == MediaFilter.ALL) 0 else session.items.count { it.id !in session.decisions }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        if (session.items.isEmpty()) {
            Text(stringResource(R.string.empty_gallery), textAlign = TextAlign.Center)
            return@Column
        }
        val title = when {
            hidden == 0 -> R.string.finished_title
            session.filter == MediaFilter.PHOTOS -> R.string.filtered_title_photos
            else -> R.string.filtered_title_videos
        }
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        if (hidden > 0) {
            Text(pluralStringResource(R.plurals.hidden_pending, hidden, hidden), textAlign = TextAlign.Center)
            Button(onClick = { viewModel.setFilter(MediaFilter.ALL) }) {
                Text(stringResource(R.string.filtered_show_all))
            }
        }
        val kept = session.keptCount
        val marked = session.marked.size
        Text(pluralStringResource(R.plurals.kept_count, kept, kept), textAlign = TextAlign.Center)
        Text(pluralStringResource(R.plurals.to_delete_count, marked, marked), textAlign = TextAlign.Center)
        if (marked > 0) {
            Button(onClick = viewModel::openMarked, modifier = Modifier.heightIn(min = 56.dp)) {
                Text(stringResource(R.string.finished_review_marked), textAlign = TextAlign.Center)
            }
        }
        if (kept > 0) {
            OutlinedButton(onClick = viewModel::reviewKeptAgain, modifier = Modifier.heightIn(min = 56.dp)) {
                Text(stringResource(R.string.finished_review_kept), textAlign = TextAlign.Center)
            }
        }
    }
}
