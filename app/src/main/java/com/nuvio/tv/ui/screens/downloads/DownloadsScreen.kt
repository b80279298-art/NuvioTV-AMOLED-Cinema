package com.nuvio.tv.ui.screens.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.core.download.DownloadItem
import com.nuvio.tv.core.download.DownloadStatus
import com.nuvio.tv.core.download.Downloads
import com.nuvio.tv.ui.theme.CinemaTokens

@Composable
fun DownloadsScreen(onPlay: (DownloadItem) -> Unit) {
    val context = LocalContext.current
    remember { Downloads.init(context); true }
    val items by Downloads.items.collectAsState()
    Box(Modifier.fillMaxSize().background(CinemaTokens.Page)) {
        if (items.isEmpty()) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Nothing downloaded yet", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Hold OK on a source in Choose a Source to download it",
                    color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(top = 96.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = CinemaTokens.SideMargin, end = CinemaTokens.SideMargin, bottom = 30.dp
                ),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
            ) {
                items(items.asReversed(), key = { it.id }) { item -> DownloadRow(item, onPlay) }
            }
        }
    }
}

@Composable
private fun DownloadRow(item: DownloadItem, onPlay: (DownloadItem) -> Unit) {
    val context = LocalContext.current
    val pct = if (item.total > 0) (item.done.toFloat() / item.total).coerceIn(0f, 1f) else 0f
    val status = when (item.status) {
        DownloadStatus.DONE -> "Saved · ${size(item.done)}"
        DownloadStatus.RUNNING -> if (item.total > 0) "${(pct * 100).toInt()}% · ${size(item.done)} of ${size(item.total)}" else "Downloading · ${size(item.done)}"
        DownloadStatus.QUEUED -> "Waiting"
        DownloadStatus.PAUSED -> "Paused · ${size(item.done)}"
        DownloadStatus.FAILED -> "Failed · ${item.error ?: ""}"
    }
    Row(
        Modifier.fillMaxWidth().height(66.dp).background(CinemaTokens.RowFill, RoundedCornerShape(33.dp)).padding(start = 26.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "$status · ${item.storageLabel} · ${item.fileName}", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (item.status != DownloadStatus.DONE) {
                Box(Modifier.padding(top = 5.dp).fillMaxWidth(0.7f).height(3.dp).background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(pct).background(Color.White, RoundedCornerShape(2.dp)))
                }
            }
        }
        val primary = when (item.status) {
            DownloadStatus.DONE -> "Play"
            DownloadStatus.RUNNING, DownloadStatus.QUEUED -> "Pause"
            else -> "Resume"
        }
        Pill(primary) {
            when (item.status) {
                DownloadStatus.DONE -> onPlay(item)
                DownloadStatus.RUNNING, DownloadStatus.QUEUED -> Downloads.pause(context, item.id)
                else -> Downloads.resume(context, item.id)
            }
        }
        Spacer(Modifier.width(8.dp))
        Pill(if (item.status == DownloadStatus.DONE) "Delete" else "Cancel") { Downloads.remove(context, item.id) }
    }
}

@Composable
private fun Pill(label: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier
            .height(40.dp).width(92.dp)
            .background(if (focused) CinemaTokens.RowFocused else Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (focused) CinemaTokens.TextOnLight else Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun size(bytes: Long) =
    if (bytes >= 1_073_741_824L) "%.2f GB".format(bytes / 1_073_741_824.0) else "%.0f MB".format(bytes / 1_048_576.0)
