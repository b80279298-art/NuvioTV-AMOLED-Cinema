package com.nuvio.tv.ui.screens.home.cinema

import androidx.compose.ui.graphics.drawscope.clipRect
import kotlin.math.roundToInt
import coil3.toBitmap
import coil3.transform.Transformation
import coil3.request.transformations
import coil3.request.SuccessResult
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.CompositingStrategy
import android.os.Build
import android.graphics.Shader
import android.graphics.RectF
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.Bitmap
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Immutable
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.nuvio.tv.ui.components.CinemaMenuIcons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.glass
import com.nuvio.tv.ui.components.heroAgeRatingBadgeText
import com.nuvio.tv.ui.theme.CinemaDevice
import com.nuvio.tv.ui.theme.CinemaTokens
import com.nuvio.tv.ui.util.StableList
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.formatHeroRuntime
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.localizedGenreLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow

private const val AUTO_ADVANCE_MS = 8_000L
/** How far a banner picture travels while the edge between two of them crosses the screen. */
private const val PICTURE_DRIFT = 0.19f
private const val BACKDROP_REQUEST_WIDTH = 1280
private const val BACKDROP_REQUEST_HEIGHT = 720
private val YEAR_REGEX = Regex("""\b(19|20)\d{2}\b""")

private const val BUTTON_PLAY = 0
private const val BUTTON_LIBRARY = 1
private const val BUTTON_DETAILS = 2
private const val BUTTON_PROFILE = 3

/** The active profile as shown in the corner of the hero. */
@Immutable
class CinemaProfile(
    val name: String,
    val colorHex: String,
    val avatarImageUrl: String?,
    val avatarId: String?,
    val onChooseAvatar: (String?) -> Unit,
    val onSwitch: () -> Unit,
    val onOpenSidebar: () -> Unit
)

/** Null when the app has no profile to show. */
val LocalCinemaProfile = compositionLocalOf<CinemaProfile?> { null }

/**
 * The full-screen carousel at the top of the Cinema home. Only the text, buttons and page dots are
 * here; the picture is [CinemaHeroBackdrop], which stays behind the rows while they scroll.
 *
 * The whole hero is one focus target and tracks which button is highlighted itself. Moving past the
 * last button pages to the next title, moving before the first pages back, and Left on the first
 * title is left unhandled so the sidebar opens. Up reaches the profile picture in the corner.
 */
@Composable
internal fun CinemaHero(
    items: StableList<MetaPreview>,
    height: Dp,
    initialActiveIndex: Int,
    showImdbRatings: Boolean,
    isInLibrary: (MetaPreview) -> Boolean,
    scrollFraction: State<Float>,
    onPlay: (MetaPreview) -> Unit,
    onToggleLibrary: (MetaPreview) -> Unit,
    onOpenDetails: (MetaPreview) -> Unit,
    onItemFocus: (MetaPreview) -> Unit,
    onActiveItemChanged: (MetaPreview) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return

    var activeIndex by remember { mutableIntStateOf(initialActiveIndex.coerceIn(0, items.size - 1)) }
    val index = activeIndex.coerceIn(0, items.size - 1)
    val item = items[index]
    var selectedButton by remember { mutableIntStateOf(BUTTON_PLAY) }
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    // Set while the sidebar is open from the picture, so closing it comes back here.
    var returnToProfile by remember { mutableStateOf(false) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val profile = LocalCinemaProfile.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    val latestItem by rememberUpdatedState(item)
    val latestOnPlay by rememberUpdatedState(onPlay)
    val latestOnToggleLibrary by rememberUpdatedState(onToggleLibrary)
    val latestOnOpenDetails by rememberUpdatedState(onOpenDetails)
    val latestOnItemFocus by rememberUpdatedState(onItemFocus)
    val latestOnActiveItemChanged by rememberUpdatedState(onActiveItemChanged)

    LaunchedEffect(index, items) { latestOnActiveItemChanged(item) }
    LaunchedEffect(index, focused) { if (focused) latestOnItemFocus(item) }
    LaunchedEffect(index, focused, items.size, selectedButton == BUTTON_PROFILE) {
        if (!focused || selectedButton == BUTTON_PROFILE || items.size <= 1) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(AUTO_ADVANCE_MS)
            activeIndex = (index + 1) % items.size
        }
    }

    fun runSelected(button: Int) {
        when (button) {
            BUTTON_PLAY -> latestOnPlay(latestItem)
            BUTTON_LIBRARY -> latestOnToggleLibrary(latestItem)
            BUTTON_PROFILE -> profile?.let {
                returnToProfile = true
                it.onOpenSidebar()
            }
            else -> latestOnOpenDetails(latestItem)
        }
    }

    /** Returns false when there is nowhere to go, so the key reaches the sidebar handler. */
    fun move(delta: Int): Boolean {
        // Nothing sits beside the profile picture; toward the start still opens the sidebar.
        if (selectedButton == BUTTON_PROFILE) return delta > 0
        val next = selectedButton + delta
        return when {
            next in BUTTON_PLAY..BUTTON_DETAILS -> { selectedButton = next; true }
            delta > 0 -> {
                if (items.size > 1) {
                    activeIndex = (index + 1) % items.size
                }
                true
            }
            index > 0 -> { activeIndex = index - 1; true }
            else -> false
        }
    }

    val playLabel = stringResource(R.string.hero_play)
    val inLibrary = isInLibrary(item)
    val libraryLabel = stringResource(
        if (inLibrary) R.string.hero_remove_from_library else R.string.hero_add_to_library
    )
    val profileLabel = stringResource(R.string.cinema_switch_profile)
    val detailsLabel = stringResource(R.string.cw_action_go_to_details)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                if (focused != it.isFocused) {
                    focused = it.isFocused
                    if (!it.isFocused) {
                        pressed = false
                        if (selectedButton == BUTTON_PROFILE) selectedButton = BUTTON_PLAY
                    } else if (returnToProfile) {
                        returnToProfile = false
                        selectedButton = BUTTON_PROFILE
                    }
                    onFocusChanged(it.isFocused)
                }
            }
            .onKeyEvent { event ->
                val native = event.nativeKeyEvent
                val down = native.action == AndroidKeyEvent.ACTION_DOWN
                when (native.keyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> down && move(if (isRtl) -1 else 1)
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> down && move(if (isRtl) 1 else -1)
                    AndroidKeyEvent.KEYCODE_DPAD_UP -> if (down && profile != null && selectedButton != BUTTON_PROFILE) {
                        selectedButton = BUTTON_PROFILE
                        true
                    } else {
                        false
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> if (down && selectedButton == BUTTON_PROFILE) {
                        selectedButton = BUTTON_PLAY
                        true
                    } else {
                        false
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                    AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (down) {
                            if (native.repeatCount == 0) pressed = true
                        } else if (pressed) {
                            // Only a press that began here counts, not one released onto the hero.
                            pressed = false
                            runSelected(selectedButton)
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .semantics {
                role = Role.Button
                contentDescription = item.name
                onClick(label = playLabel) { latestOnPlay(latestItem); true }
                customActions = listOfNotNull(
                    profile?.let { CustomAccessibilityAction(profileLabel) { it.onSwitch(); true } },
                    CustomAccessibilityAction(libraryLabel) { latestOnToggleLibrary(latestItem); true },
                    CustomAccessibilityAction(detailsLabel) { latestOnOpenDetails(latestItem); true }
                )
            }
            .graphicsLayer {
                alpha = (1f - scrollFraction.value * 1.5f).coerceIn(0f, 1f)
                // Fades each piece on its own instead of through a screen-sized buffer.
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = CinemaTokens.SideMargin, end = CinemaTokens.SideMargin, bottom = 50.dp)
        ) {
            AnimatedContent(
                targetState = item,
                contentKey = { it.id },
                transitionSpec = {
                    fadeIn(tween(350, delayMillis = 300))
                        .togetherWith(fadeOut(tween(120)))
                        .using(SizeTransform(clip = false) { _, _ -> tween(0) })
                },
                contentAlignment = Alignment.BottomStart,
                label = "cinemaHeroText"
            ) { shown -> HeroText(shown, showImdbRatings) }

            Spacer(Modifier.height(18.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HeroButton(
                    icon = CinemaMenuIcons.Play,
                    label = playLabel,
                    highlighted = focused && selectedButton == BUTTON_PLAY,
                    pressed = pressed && selectedButton == BUTTON_PLAY,
                    solid = true
                )
                HeroButton(
                    icon = if (inLibrary) CinemaMenuIcons.Added else CinemaMenuIcons.Add,
                    label = null,
                    highlighted = focused && selectedButton == BUTTON_LIBRARY,
                    pressed = pressed && selectedButton == BUTTON_LIBRARY,
                    solid = false
                )
                HeroButton(
                    icon = CinemaMenuIcons.Details,
                    label = null,
                    highlighted = focused && selectedButton == BUTTON_DETAILS,
                    pressed = pressed && selectedButton == BUTTON_DETAILS,
                    solid = false
                )
            }
        }
        if (profile != null) {
            HeroProfile(
                profile = profile,
                highlighted = focused && selectedButton == BUTTON_PROFILE,
                pressed = pressed && selectedButton == BUTTON_PROFILE,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 40.dp, start = CinemaTokens.SideMargin)
            )
        }
        if (items.size > 1) {
            PageDots(
                count = items.size,
                active = index,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 17.dp)
            )
        }
    }
}

@Composable
private fun HeroProfile(
    profile: CinemaProfile,
    highlighted: Boolean,
    pressed: Boolean,
    modifier: Modifier = Modifier
) {
    val scale = animateFloatAsState(
        targetValue = if (pressed) 0.98f else if (highlighted) 1.12f else 1f,
        animationSpec = CinemaTokens.focusSpring,
        label = "heroProfileScale"
    )
    val ring = animateFloatAsState(if (highlighted) 1f else 0f, tween(180), label = "heroProfileRing")
    ProfileAvatarCircle(
        name = profile.name,
        colorHex = profile.colorHex,
        size = 42.dp,
        avatarImageUrl = profile.avatarImageUrl,
        imageCrossfade = false,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .drawWithContent {
                drawContent()
                val width = 2.dp.toPx()
                drawCircle(
                    color = Color.White.copy(alpha = 0.35f + 0.65f * ring.value),
                    radius = (size.minDimension - width) / 2f,
                    style = Stroke(width)
                )
            }
    )
}

@Composable
private fun HeroText(item: MetaPreview, showImdbRatings: Boolean) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var logoFailed by remember(item.logo) { mutableStateOf(false) }
    val logoModel = remember(item.logo, density) {
        item.logo?.takeIf { it.isNotBlank() }?.let { url ->
            with(density) {
                ImageRequest.Builder(context)
                    .data(url)
                    .crossfade(false)
                    .size(320.dp.roundToPx(), 96.dp.roundToPx())
                    .build()
            }
        }
    }
    val meta = remember(item, showImdbRatings, context) {
        listOfNotNull(
            localizedContentType(context, item.apiType).takeIf { it.isNotBlank() },
            item.genres.firstOrNull()?.takeIf { it.isNotBlank() }?.let { localizedGenreLabel(context, it) },
            item.releaseInfo?.let { YEAR_REGEX.find(it)?.value },
            formatHeroRuntime(item.runtime),
            item.imdbRating?.takeIf { showImdbRatings }?.let { String.format(java.util.Locale.US, "IMDb %.1f", it) }
        ).joinToString("  ·  ")
    }
    val ageRating = remember(item.ageRating) { heroAgeRatingBadgeText(item.ageRating) }

    Column(modifier = Modifier.fillMaxWidth(0.5f)) {
        if (logoModel != null && !logoFailed) {
            AsyncImage(
                model = logoModel,
                contentDescription = item.name,
                onError = { logoFailed = true },
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
                    .height(96.dp)
            )
        } else {
            Text(
                text = item.name,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Bold,
                    textDirection = item.name.contentTextDirection()
                ),
                color = CinemaTokens.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = meta,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (ageRating != null) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = ageRating,
                    style = MaterialTheme.typography.labelSmall,
                    color = CinemaTokens.TextPrimary,
                    maxLines = 1,
                    modifier = Modifier
                        .glass(RoundedCornerShape(5.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
        item.description?.takeIf { it.isNotBlank() }?.let { description ->
            Spacer(Modifier.height(10.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium.copy(
                    lineHeight = 20.sp,
                    textDirection = description.contentTextDirection()
                ),
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HeroButton(
    icon: ImageVector,
    label: String?,
    highlighted: Boolean,
    pressed: Boolean,
    solid: Boolean
) {
    val shape = if (label != null) RoundedCornerShape(CinemaTokens.PillRadius) else CircleShape
    val scale = animateFloatAsState(
        targetValue = when {
            pressed -> CinemaTokens.PRESSED_SCALE
            highlighted -> CinemaTokens.BUTTON_FOCUS_SCALE
            else -> 1f
        },
        animationSpec = CinemaTokens.focusSpring,
        label = "heroButtonScale"
    )
    val focusAmount = animateFloatAsState(if (highlighted) 1f else 0f, tween(180), label = "heroButtonFill")
    // The white Play pill reads as primary even without focus, a step dimmer than when it has it.
    val contentColor by animateColorAsState(
        if (highlighted || solid) CinemaTokens.TextOnLight else CinemaTokens.TextPrimary,
        tween(180),
        label = "heroButtonContent"
    )
    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .glass(
                shape = shape,
                focusAmount = { if (solid) 0.82f + 0.18f * focusAmount.value else focusAmount.value }
            )
            .then(if (label != null) Modifier.height(34.dp).padding(start = 22.dp, end = 28.dp) else Modifier.size(34.dp)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(19.dp))
        if (label != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

/** Page dots drawn in one canvas; the active one widens without any layout work. */
@Composable
private fun PageDots(count: Int, active: Int, modifier: Modifier = Modifier) {
    val dots = count.coerceAtMost(12)
    val position = animateFloatAsState(active.toFloat(), tween(350), label = "heroDots")
    Canvas(modifier.size(width = (dots * 13 + 14).dp, height = 6.dp)) {
        val dot = 6.dp.toPx()
        val extra = 14.dp.toPx()
        val gap = 7.dp.toPx()
        var x = 0f
        for (i in 0 until dots) {
            val nearness = (1f - kotlin.math.abs(position.value - i)).coerceIn(0f, 1f)
            val width = dot + extra * nearness
            drawRoundRect(
                color = Color.White,
                alpha = lerp(0.35f, 1f, nearness),
                topLeft = Offset(x, 0f),
                size = Size(width, dot),
                cornerRadius = CornerRadius(dot / 2)
            )
            x += width + gap
        }
    }
}

/** The picture on screen, the one it is replacing, and the side it comes from (1 right, -1 left). */
@Immutable
private class HeroPictures(val current: ImageBitmap?, val previous: ImageBitmap?, val side: Int = 1)

/**
 * The hero picture. It fills the screen behind the rows, drifts up and dims as the rows come in.
 *
 * TV graphics chips have little to spare for full-screen layers, so the shading is painted into the
 * picture once, off the main thread. Changing titles slides an edge across the screen with one
 * picture on each side of it, so every pixel is still painted only once. At rest nothing
 * here asks for a new frame.
 */
@Composable
internal fun CinemaHeroBackdrop(
    activeItem: () -> MetaPreview?,
    nextItem: () -> MetaPreview?,
    scrollFraction: State<Float>,
    background: Color,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val requestSize = remember(context) {
        if (CinemaDevice.isLowEnd(context)) 960 to 540 else BACKDROP_REQUEST_WIDTH to BACKDROP_REQUEST_HEIGHT
    }
    var pictures by remember { mutableStateOf(HeroPictures(null, null)) }
    val slide = remember { Animatable(1f) }

    LaunchedEffect(background, isRtl) {
        val loader = SingletonImageLoader.get(context)
        val shading = HeroShading(requestSize.first, requestSize.second, background.toArgb(), isRtl)
        suspend fun load(url: String): ImageBitmap? {
            val request = ImageRequest.Builder(context)
                .data(url)
                .crossfade(false)
                .size(requestSize.first, requestSize.second)
                .transformations(shading)
                .build()
            return (loader.execute(request) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
        }

        var shownUrl: String? = null
        var expectedNext: String? = null
        snapshotFlow { activeItem()?.backdropUrl to nextItem()?.backdropUrl }
            .collectLatest { (current, next) ->
                if (current != shownUrl) {
                    val picture = current?.takeIf { it.isNotBlank() }?.let { load(it) }
                    val forward = shownUrl == null || current == expectedNext
                    shownUrl = current
                    slide.snapTo(if (pictures.current == null) 1f else 0f)
                    pictures = HeroPictures(picture, pictures.current, if (forward != isRtl) 1 else -1)
                }
                expectedNext = next
                if (slide.value < 1f) slide.animateTo(1f, CinemaTokens.settle(visibilityThreshold = 0.002f))
                pictures = HeroPictures(pictures.current, null)
                // Ready the next one once the change is over, so decoding does not compete with it.
                if (!next.isNullOrBlank() && next != current) {
                    delay(600)
                    load(next)
                }
            }
    }

    val liftPx = with(density) { 56.dp.toPx() }
    Canvas(modifier.fillMaxSize()) {
        val fraction = scrollFraction.value
        // Drawn a little taller than the screen so the upward drift never shows an edge.
        val scale = lerp(1f, 1f + 2f * liftPx / size.height.coerceAtLeast(1f), fraction)
        val target = IntSize((size.width * scale).roundToInt(), (size.height * scale).roundToInt())
        val offset = IntOffset(
            ((size.width - target.width) / 2f).roundToInt(),
            ((size.height - target.height) / 2f - liftPx * fraction).roundToInt()
        )
        val progress = slide.value.coerceIn(0f, 1f)
        val shown = pictures
        if (progress >= 1f) {
            shown.current?.let { drawImage(it, dstOffset = offset, dstSize = target) }
        } else {
            val drift = size.width * PICTURE_DRIFT * shown.side
            val edge = if (shown.side > 0) size.width * (1f - progress) else size.width * progress
            val incoming = IntOffset(offset.x + (drift * (1f - progress)).roundToInt(), offset.y)
            val outgoing = IntOffset(offset.x - (drift * progress).roundToInt(), offset.y)
            val (oldLeft, oldRight) = if (shown.side > 0) 0f to edge else edge to size.width
            val (newLeft, newRight) = if (shown.side > 0) edge to size.width else 0f to edge
            shown.previous?.let { clipRect(oldLeft, 0f, oldRight, size.height) { drawImage(it, dstOffset = outgoing, dstSize = target) } }
            shown.current?.let { clipRect(newLeft, 0f, newRight, size.height) { drawImage(it, dstOffset = incoming, dstSize = target) } }
        }
        val dim = (1f - CinemaTokens.HERO_DIM) * fraction
        if (dim > 0f) drawRect(background, alpha = dim)
    }
}

/** Crops the picture to the screen's shape and paints the shading the text and rows sit on. */
private class HeroShading(
    private val width: Int,
    private val height: Int,
    private val background: Int,
    private val isRtl: Boolean
) : Transformation() {
    override val cacheKey = "cinemaHero-$width-$height-$background-$isRtl"

    override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val scale = maxOf(width / input.width.toFloat(), height / input.height.toFloat())
        val left = (width - input.width * scale) / 2f
        canvas.drawColor(background)
        canvas.drawBitmap(input, null, RectF(left, 0f, left + input.width * scale, input.height * scale), paint)

        fun shade(alpha: Float) = (background and 0x00FFFFFF) or ((alpha * 255).roundToInt() shl 24)
        val w = width.toFloat()
        val h = height.toFloat()
        paint.shader = LinearGradient(
            if (isRtl) w else 0f, 0f, if (isRtl) 0f else w, 0f,
            intArrayOf(shade(0.82f), shade(0.46f), shade(0f)), floatArrayOf(0f, 0.36f, 0.68f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(shade(0f), shade(0.62f), shade(0.97f)), floatArrayOf(0.42f, 0.72f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        // Kept in graphics memory: no copy on the Java side and no upload on the first frame.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            output.copy(Bitmap.Config.HARDWARE, false)?.let { output.recycle(); return it }
        }
        return output
    }
}
