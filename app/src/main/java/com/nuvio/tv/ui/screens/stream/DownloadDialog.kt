package com.nuvio.tv.ui.screens.stream

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import com.nuvio.tv.core.download.DownloadDest
import com.nuvio.tv.core.download.Downloads
import com.nuvio.tv.ui.components.LightweightBoxCard
import com.nuvio.tv.ui.theme.CinemaTokens

/** Where to save: internal storage, each SD card or USB drive, or any folder from the system picker. */
@Composable
internal fun DownloadDialog(
    sourceName: String,
    onDismiss: () -> Unit,
    onPick: (dest: DownloadDest?, treeUri: String?, treeLabel: String?) -> Unit
) {
    val context = LocalContext.current
    val dests = remember { Downloads.destinations(context) }
    val first = remember { FocusRequester() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        val label = runCatching { DocumentsContract.getTreeDocumentId(uri).substringAfter(':').ifEmpty { "Folder" } }.getOrDefault("Folder")
        onPick(null, uri.toString(), label)
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(420.dp)
                .background(CinemaTokens.GlassPanelFallback, RoundedCornerShape(CinemaTokens.PanelRadius))
                .padding(22.dp)
        ) {
            Text("Download to", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                sourceName, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 14.dp)
            )
            dests.forEachIndexed { i, d ->
                Choice(
                    title = d.label + if (d.removable) " (removable)" else "",
                    detail = d.detail,
                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier
                ) { onPick(d, null, null) }
            }
            Choice("Choose a folder…", "Pick any folder or USB drive", Modifier) {
                runCatching { picker.launch(null) }.onFailure {
                    Toast.makeText(context, "No folder picker on this device", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

@Composable
private fun Choice(title: String, detail: String, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) CinemaTokens.TextOnLight else Color.White
    LightweightBoxCard(
        onClick = onClick,
        shape = RoundedCornerShape(26.dp),
        containerColor = Color.Transparent,
        cinemaScale = 1.018f,
        modifier = modifier
            .padding(vertical = 3.dp)
            .fillMaxWidth()
            .height(52.dp)
            .onFocusChanged { focused = it.hasFocus }
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(if (focused) CinemaTokens.RowFocused else CinemaTokens.RowFill)
                .padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
            Text(detail, color = ink.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1)
        }
    }
}

