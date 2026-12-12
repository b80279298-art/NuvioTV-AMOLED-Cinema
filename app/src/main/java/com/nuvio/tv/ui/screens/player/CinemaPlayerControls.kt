package com.nuvio.tv.ui.screens.player

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.domain.model.StreamBadge
import com.nuvio.tv.ui.components.glass
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.CinemaIcons
import com.nuvio.tv.ui.theme.CinemaTokens
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.localizeEpisodeTitle
import kotlinx.coroutines.delay

/** What the Cinema controls can do. Every action is the one the standard controls call. */
internal class CinemaPlayerActions(
    val playPause: () -> Unit,
    val playNext: () -> Unit,
    val startOver: () -> Unit,
    val subtitles: () -> Unit,
    val toggleSubtitles: () -> Unit,
    val audio: () -> Unit,
    val more: () -> Unit,
    val speed: () -> Unit,
    val aspect: () -> Unit,
    val switchEngine: () -> Unit,
    val external: (() -> Unit)?,
    val streamInfo: () -> Unit,
    val report: () -> Unit,
    val chapters: () -> Unit,
    val episodes: () -> Unit,
    val sources: () -> Unit,
    val discTitles: () -> Unit,
    val party: (() -> Unit)?,
    val resetHideTimer: () -> Unit,
    val hide: () -> Unit
)

/** Skip and next-episode pills sit this far up while the controls are showing. */
internal val CinemaPillLift = 206.dp

private val ControlFill = Color(0x9E46484E)
private val PanelFill = Color(0xE02C2E33)
private val PanelShape = RoundedCornerShape(22.dp)
private val RiseEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/**
 * Title and round buttons above a thin scrubber, pills for the panels below it. OK on the
 * scrubber plays and pauses, so it is where focus starts.
 */
@Composable
internal fun CinemaPlayerControls(
    uiState: PlayerUiState,
    badges: List<StreamBadge>,
    viewModel: PlayerViewModel,
    actions: CinemaPlayerActions,
    partyActive: Boolean,
    reportCodeVisible: Boolean,
    scrubberFocus: FocusRequester,
    playPauseFocus: FocusRequester,
    streamInfoFocus: FocusRequester,
    pillFocus: FocusRequester?,
    modifier: Modifier = Modifier
) {
    val timeline by viewModel.playbackTimeline.collectAsState()
    val isLive = timeline.isLive
    val buttonsFocus = remember { FocusRequester() }
    val tabsFocus = remember { FocusRequester() }
    var infoOpen by remember { mutableStateOf(false) }
    var restoreInfoFocus by remember { mutableStateOf(false) }
    val rise = remember { Animatable(1f) }
    LaunchedEffect(Unit) { rise.animateTo(0f, tween(250, easing = RiseEasing)) }
    LaunchedEffect(infoOpen) {
        if (!infoOpen && restoreInfoFocus) {
            restoreInfoFocus = false
            tabsFocus.requestFocusAfterFrames(frames = 2)
        }
    }

    val toPill: () -> Unit = {
        if (pillFocus == null || !pillFocus.tryFocus()) actions.hide()
    }

    Box(
        modifier = modifier
            .graphicsLayer { translationY = rise.value * 8.dp.toPx() }
            .padding(horizontal = CinemaTokens.SideMargin, vertical = NuvioTheme.spacing.xl),
        contentAlignment = Alignment.BottomStart
    ) {
        AnimatedVisibility(
            visible = !infoOpen,
            enter = fadeIn(tween(250)) + slideInVertically(tween(330, easing = RiseEasing)) { -it / 4 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(250)) { -it / 4 }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // The time line always runs left to right.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        PlayerTitle(uiState, badges, Modifier.weight(1f))
                        RoundButtons(
                            uiState = uiState,
                            actions = actions,
                            isLive = isLive,
                            reportCodeVisible = reportCodeVisible,
                            firstFocus = buttonsFocus,
                            playPauseFocus = playPauseFocus,
                            streamInfoFocus = streamInfoFocus,
                            onUp = toPill,
                            onDown = { (if (isLive) tabsFocus else scrubberFocus).tryFocus() }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    if (isLive) {
                        Text(
                            text = stringResource(
                                R.string.player_live_watched,
                                formatTime(timeline.watchedDurationMs)
                            ),
                            style = timeStyle()
                        )
                    } else {
                        PlayerControlsProgressBarHost(
                            viewModel = viewModel,
                            chapters = uiState.chapters,
                            showChapterTitle = uiState.showChapterTitle,
                            focusRequester = scrubberFocus,
                            secondFocusRequester = playPauseFocus,
                            upFocusRequester = buttonsFocus,
                            downFocusRequester = tabsFocus,
                            onFocused = actions.resetHideTimer,
                            onClick = actions.playPause
                        )
                        PlayerTimes(
                            positionMs = timeline.currentPosition,
                            durationMs = timeline.duration,
                            paused = !uiState.isPlaying && !uiState.isExoBufferingWithPlayIntent
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    PanelPills(
                        uiState = uiState,
                        actions = actions,
                        isLive = isLive,
                        partyActive = partyActive,
                        firstFocus = tabsFocus,
                        onInfo = { infoOpen = true },
                        onUp = { (if (isLive) buttonsFocus else scrubberFocus).tryFocus() }
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = infoOpen,
            enter = fadeIn(tween(250)) + slideInVertically(tween(330, easing = RiseEasing)) { it / 3 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(250)) { it / 3 }
        ) {
            InfoPanel(
                uiState = uiState,
                canStartOver = !isLive,
                actions = actions,
                onClose = {
                    restoreInfoFocus = true
                    infoOpen = false
                }
            )
        }
    }
}

@Composable
private fun PlayerTitle(uiState: PlayerUiState, badges: List<StreamBadge>, modifier: Modifier) {
    val season = uiState.currentSeason
    val episode = uiState.currentEpisode
    val isEpisode = season != null && episode != null
    Column(modifier = modifier) {
        Text(
            text = if (isEpisode) uiState.contentName ?: uiState.title else uiState.title,
            style = TextStyle(fontSize = 25.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val context = LocalContext.current
        val line = if (isEpisode) {
            listOfNotNull(
                stringResource(R.string.season_episode_format, season!!, episode!!),
                uiState.currentEpisodeTitle?.takeIf { it.isNotBlank() }?.localizeEpisodeTitle(context)
            ).joinToString("  ·  ")
        } else {
            uiState.releaseYear.orEmpty()
        }
        if (line.isNotBlank()) {
            Text(
                text = line,
                style = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (badges.isNotEmpty()) {
            PlayerBadges(badges = badges, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun RoundButtons(
    uiState: PlayerUiState,
    actions: CinemaPlayerActions,
    isLive: Boolean,
    reportCodeVisible: Boolean,
    firstFocus: FocusRequester,
    playPauseFocus: FocusRequester,
    streamInfoFocus: FocusRequester,
    onUp: () -> Unit,
    onDown: () -> Unit
) {
    val hasSubtitles = uiState.subtitleTracks.isNotEmpty() || uiState.addonSubtitles.isNotEmpty()
    val hasAudio = uiState.audioTracks.isNotEmpty()

    @Composable
    fun button(
        icon: ImageVector,
        label: String,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)? = null,
        focus: FocusRequester? = null,
        first: Boolean = false,
        lit: Boolean = false
    ) = RoundButton(
        icon = icon,
        label = label,
        onClick = onClick,
        onLongClick = onLongClick,
        lit = lit,
        modifier = Modifier
            .then(if (first) Modifier.focusRequester(firstFocus) else Modifier)
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .playerKeys(onUp, onDown, actions.resetHideTimer)
    )

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isLive) {
            val canPause = uiState.isPlaying || uiState.isExoBufferingWithPlayIntent
            button(
                icon = if (canPause) Icons.Default.Pause else Icons.Default.PlayArrow,
                label = stringResource(if (canPause) R.string.cd_pause else R.string.cd_play),
                onClick = actions.playPause,
                focus = playPauseFocus
            )
        }
        AnimatedVisibility(
            visible = uiState.showMoreDialog,
            enter = fadeIn(tween(200)) + expandHorizontally(tween(250, easing = RiseEasing), Alignment.End),
            exit = fadeOut(tween(120)) + shrinkHorizontally(tween(200), Alignment.End)
        ) {
            Row(
                // Room for the raised button, which the expanding row would cut off.
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                button(Icons.Default.Speed, stringResource(R.string.cd_playback_speed), actions.speed)
                button(Icons.Default.AspectRatio, stringResource(R.string.cd_aspect_ratio), actions.aspect)
                button(
                    Icons.Default.SwapHoriz,
                    stringResource(R.string.cd_switch_player_engine),
                    actions.switchEngine
                )
                actions.external?.let {
                    button(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        stringResource(R.string.cd_open_external_player),
                        it
                    )
                }
                button(
                    Icons.Default.Info,
                    stringResource(R.string.cd_stream_info),
                    actions.streamInfo,
                    focus = streamInfoFocus
                )
                if (uiState.playbackIssueReportsEnabled) {
                    ReportControlButton(
                        reportId = uiState.playbackIssueReportId,
                        showReportId = reportCodeVisible,
                        onClick = actions.report,
                        enabled = uiState.playbackIssueReportStatus != PlaybackIssueReportStatus.Sending &&
                            uiState.playbackIssueReportStatus != PlaybackIssueReportStatus.Sent,
                        upFocusRequester = null,
                        onUpKey = onUp,
                        onDownKey = onDown,
                        onFocused = actions.resetHideTimer
                    )
                }
            }
        }
        if (hasSubtitles) {
            button(
                CinemaIcons.Captions,
                stringResource(R.string.cd_subtitles),
                actions.subtitles,
                onLongClick = actions.toggleSubtitles,
                first = true
            )
        }
        if (hasAudio) {
            button(
                CinemaIcons.AudioBars,
                stringResource(R.string.cd_audio_tracks),
                actions.audio,
                first = !hasSubtitles
            )
        }
        button(
            CinemaIcons.More,
            stringResource(if (uiState.showMoreDialog) R.string.cd_close_more_actions else R.string.cd_more_actions),
            actions.more,
            first = !hasSubtitles && !hasAudio,
            lit = uiState.showMoreDialog
        )
    }
}

@Composable
private fun PanelPills(
    uiState: PlayerUiState,
    actions: CinemaPlayerActions,
    isLive: Boolean,
    partyActive: Boolean,
    firstFocus: FocusRequester,
    onInfo: () -> Unit,
    onUp: () -> Unit
) {
    val canPlayNext = uiState.nextEpisode?.hasAired == true &&
        (uiState.postPlayMode as? PostPlayMode.AutoPlay)?.let { !it.searching && it.countdownSec == null } != false
    val keys = Modifier.playerKeys(onUp, actions.hide, actions.resetHideTimer)
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Pill(stringResource(R.string.player_info_tab), onInfo, Modifier.focusRequester(firstFocus).then(keys))
        if (uiState.currentSeason != null && uiState.currentEpisode != null) {
            Pill(stringResource(R.string.cd_episodes), actions.episodes, keys)
        }
        if (uiState.chapters.isNotEmpty() && !isLive) {
            Pill(stringResource(R.string.player_chapters), actions.chapters, keys)
        }
        Pill(stringResource(R.string.cd_sources), actions.sources, keys)
        if (uiState.discTitles.size > 1 && uiState.internalPlayerEngine != InternalPlayerEngine.MVP_PLAYER) {
            Pill(stringResource(R.string.player_disc_titles), actions.discTitles, keys)
        }
        actions.party?.let { Pill(stringResource(R.string.party_title), it, keys, lit = partyActive) }
        if (canPlayNext) {
            Pill(stringResource(R.string.next_episode_label), actions.playNext, keys, Icons.Default.SkipNext)
        }
    }
}

@Composable
private fun InfoPanel(
    uiState: PlayerUiState,
    canStartOver: Boolean,
    actions: CinemaPlayerActions,
    onClose: () -> Unit
) {
    val focus = remember { FocusRequester() }
    val keepShowing by rememberUpdatedState(actions.resetHideTimer)
    LaunchedEffect(Unit) {
        focus.requestFocusAfterFrames(frames = 2)
        // Reading time: hold the controls for up to a minute, then let them hide as usual.
        repeat(20) {
            keepShowing()
            delay(3_000)
        }
    }
    BackHandler(onBack = onClose)
    val keys = Modifier.playerKeys(onClose, {}, {})
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(PanelShape, fill = PanelFill)
            .padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        uiState.backdrop?.takeIf { it.isNotBlank() }?.let {
            AsyncImage(
                model = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .height(150.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(CinemaTokens.CardRadius))
            )
        }
        Column(modifier = Modifier.weight(1f).height(150.dp)) {
            Text(
                text = uiState.contentName ?: uiState.title,
                style = TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            uiState.releaseYear?.takeIf { it.isNotBlank() }?.let {
                Text(text = it, style = timeStyle())
            }
            Text(
                text = uiState.description.orEmpty(),
                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
                color = Color.White.copy(alpha = 0.75f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 5.dp).weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (canStartOver) {
                    Pill(
                        stringResource(R.string.cw_action_start_from_beginning),
                        {
                            actions.startOver()
                            onClose()
                        },
                        Modifier.focusRequester(focus).then(keys)
                    )
                }
                Pill(
                    stringResource(R.string.cd_stream_info),
                    actions.streamInfo,
                    if (canStartOver) keys else Modifier.focusRequester(focus).then(keys)
                )
            }
        }
    }
}

@Composable
private fun PlayerTimes(positionMs: Long, durationMs: Long, paused: Boolean) {
    Box(modifier = Modifier.fillMaxWidth().padding(top = 3.dp)) {
        Text(formatTime(positionMs), style = timeStyle(), modifier = Modifier.align(Alignment.CenterStart))
        if (paused) {
            Icon(
                imageVector = Icons.Default.Pause,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(15.dp).align(Alignment.Center)
            )
        }
        Text(
            text = "-" + formatTime((durationMs - positionMs).coerceAtLeast(0L)),
            style = timeStyle(),
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

@Composable
internal fun timeStyle() = MaterialTheme.typography.bodySmall.copy(
    fontSize = 12.sp,
    fontWeight = FontWeight.SemiBold,
    fontFeatureSettings = "tnum",
    color = Color.White.copy(alpha = 0.8f)
)

@Composable
private fun RoundButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    lit: Boolean,
    modifier: Modifier
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.size(34.dp),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = controlColors(lit),
        border = controlBorder(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f)
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp).align(Alignment.Center))
    }
}

@Composable
private fun Pill(label: String, onClick: () -> Unit, modifier: Modifier, icon: ImageVector? = null, lit: Boolean = false) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(31.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = controlColors(lit),
        border = controlBorder(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f)
    ) {
        Row(
            modifier = Modifier.align(Alignment.Center).padding(PaddingValues(horizontal = 17.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun controlColors(lit: Boolean) = ClickableSurfaceDefaults.colors(
    containerColor = if (lit) Color.White.copy(alpha = 0.34f) else ControlFill,
    contentColor = Color.White,
    focusedContainerColor = Color.White,
    focusedContentColor = CinemaTokens.TextOnLight,
    pressedContainerColor = Color.White,
    pressedContentColor = CinemaTokens.TextOnLight
)

@Composable
private fun controlBorder(shape: androidx.compose.ui.graphics.Shape) = ClickableSurfaceDefaults.border(
    border = Border(BorderStroke(0.75.dp, CinemaTokens.GlassEdge), shape = shape),
    focusedBorder = Border.None
)

/** Up and down leave the row the way the standard controls do, whatever sits nearest. */
private fun Modifier.playerKeys(onUp: () -> Unit, onDown: () -> Unit, onFocused: () -> Unit) = this
    .onPreviewKeyEvent { event ->
        if (event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
        when (event.nativeKeyEvent.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> onUp()
            KeyEvent.KEYCODE_DPAD_DOWN -> onDown()
            else -> return@onPreviewKeyEvent false
        }
        true
    }
    .onFocusChanged { if (it.isFocused) onFocused() }

private fun FocusRequester.tryFocus(): Boolean = runCatching { requestFocus() }.isSuccess

/** The frosted sheet the subtitle and audio lists sit on. */
internal fun Modifier.cinemaPickerPanel(): Modifier = this
    .glass(PanelShape, fill = PanelFill)
    .padding(horizontal = 18.dp, vertical = 14.dp)

/** List rows in those sheets: clear at rest, white where the focus is, a tick for the choice. */
@Composable
internal fun cinemaListCardColors() = androidx.tv.material3.CardDefaults.colors(
    containerColor = Color.Transparent,
    focusedContainerColor = Color.White,
    pressedContainerColor = Color.White
)
