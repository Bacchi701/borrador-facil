package com.borradorfacil.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.borradorfacil.R
import com.borradorfacil.core.MediaItem
import com.borradorfacil.core.MediaKind
import com.borradorfacil.data.BitmapLoader

private val CELL_SIZE = 104.dp

@Composable
fun MarkedScreen(state: ReviewUiState, viewModel: ReviewViewModel, bitmaps: BitmapLoader) {
    BackHandler(onBack = viewModel::closeMarked)
    val context = LocalContext.current
    val marked = state.session.marked
    val bytes = state.session.markedBytes
    val size = remember(bytes, context) { Formatter.formatShortFileSize(context, bytes) }
    val sizePx = with(LocalDensity.current) { CELL_SIZE.roundToPx() }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = viewModel::closeMarked) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.back))
            }
            Column(Modifier.padding(start = 8.dp, end = 12.dp)) {
                Text(
                    stringResource(R.string.marked_title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val count = pluralStringResource(R.plurals.marked_count, marked.size, marked.size)
                Text(
                    stringResource(R.string.marked_summary, count, size),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (marked.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.marked_empty), textAlign = TextAlign.Center)
            }
        } else {
            Text(
                stringResource(R.string.marked_hint),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(CELL_SIZE),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(marked, key = { it.id }, contentType = { it.kind }) { item ->
                    Thumb(item, sizePx, bitmaps, onClick = { viewModel.rescue(item.id) })
                }
            }
        }

        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                stringResource(R.string.marked_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Button(
                onClick = viewModel::requestTrash,
                enabled = !state.trashing && marked.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(
                    pluralStringResource(R.plurals.move_to_trash, marked.size, marked.size),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun Thumb(item: MediaItem, sizePx: Int, bitmaps: BitmapLoader, onClick: () -> Unit) {
    val bitmap by produceState(bitmaps.cached(item), item, sizePx) {
        value = bitmaps.thumb(item, sizePx)
    }
    val label = stringResource(R.string.marked_rescue, item.name)
    Box(
        Modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val current = bitmap
        if (current != null) {
            Image(
                bitmap = remember(current) { current.asImageBitmap() },
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                item.name,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(4.dp),
            )
        }
        if (item.kind == MediaKind.VIDEO) {
            Icon(
                painterResource(R.drawable.ic_play),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(20.dp),
            )
        }
    }
}
