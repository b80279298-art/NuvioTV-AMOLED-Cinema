package com.nuvio.tv.ui.components.posteroptions

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.debrid.DirectDebridResolver
import com.nuvio.tv.core.download.Downloads
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.repository.StreamRepository
import com.nuvio.tv.ui.screens.stream.orderedForMenu
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Long-press > Download: picks the best working direct source for a title and starts the download. */
@Singleton
class PosterDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val streamRepository: StreamRepository,
    private val debrid: DirectDebridResolver
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())

    private fun toast(text: String) = main.post { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }

    fun download(item: MetaPreview, videoId: String? = null, season: Int? = null, episode: Int? = null) {
        val isSeries = item.apiType.equals("series", true) || item.apiType.equals("tv", true) || item.apiType.equals("anime", true)
        if (isSeries && videoId == null) {
            toast("Open an episode to download it")
            return
        }
        toast("Finding the best source…")
        scope.launch {
            var found: List<Stream> = emptyList()
            withTimeoutOrNull(30_000) {
                streamRepository.getStreamsFromAllAddons(
                    type = item.apiType, videoId = videoId ?: item.id, season = season, episode = episode, contentId = item.id
                ).collect { r ->
                    if (r is NetworkResult.Success) found = r.data.flatMap { it.streams }
                }
            }
            val candidates = orderedForMenu(found).filter {
                !it.isUsenet() && it.serverTarget == null && it.youTubeIdToResolve() == null
            }.take(8)
            if (candidates.isEmpty()) {
                toast("No downloadable source found")
                return@launch
            }
            for (stream in candidates) {
                var source = stream
                if (debrid.shouldResolveToPlayableStream(stream)) {
                    val r = debrid.resolveToPlayableStream(stream, season, episode)
                    if (r !is DirectDebridPlayableResult.Success) continue
                    source = r.stream
                }
                val url = source.getStreamUrl()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) } ?: continue
                val raw = source.behaviorHints?.filename?.takeIf { it.isNotBlank() }
                    ?: runCatching { android.net.Uri.parse(url).lastPathSegment }.getOrNull()?.takeIf { it.contains('.') && it.length < 120 }
                    ?: "${item.name}.mkv"
                val name = raw.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().ifEmpty { "video.mkv" }
                val ep = if (season != null && episode != null) " S%02dE%02d".format(season, episode) else ""
                val tree = Downloads.lastTree(context)
                val dest = if (tree == null) Downloads.destinations(context).firstOrNull() else null
                Downloads.enqueue(
                    context, item.name + ep, name, url, source.behaviorHints?.proxyHeaders?.request.orEmpty(),
                    dest, tree, if (tree != null) "Chosen folder" else null
                )
                toast("Downloading ${item.name}")
                return@launch
            }
            toast("No source could be downloaded")
        }
    }
}
