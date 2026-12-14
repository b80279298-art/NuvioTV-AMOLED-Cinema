package com.nuvio.tv.ui.navigation

import android.graphics.RectF
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.ui.components.CinemaMenuAnchor
import com.nuvio.tv.ui.screens.detail.CinemaShelf
import com.nuvio.tv.ui.screens.detail.FrameRadius
import com.nuvio.tv.ui.screens.detail.FrameSide
import com.nuvio.tv.ui.screens.detail.FrameTop
import com.nuvio.tv.ui.theme.CinemaTokens

private const val SOURCE = "cinema.source"
private const val BOUNDS = "cinema.bounds"

internal data class CardPath(val source: String, val detail: String, val bounds: Rect) {
    fun connects(from: NavBackStackEntry, to: NavBackStackEntry) =
        (source == from.id && detail == to.id) || (detail == from.id && source == to.id)
}

internal class CardExpand {
    var path by mutableStateOf<CardPath?>(null)
}

/** Capture before focus moves. Each detail entry owns its return path, even through playback. */
@Composable
internal fun rememberCardExpand(navController: NavHostController, enabled: Boolean): CardExpand {
    val expand = remember(navController, enabled) { CardExpand() }
    DisposableEffect(expand) {
        var lastId: String? = null
        var previous: CardPath? = null
        val listener = NavController.OnDestinationChangedListener { controller, destination, args ->
            val entry = controller.currentBackStackEntry ?: return@OnDestinationChangedListener
            if (entry.id == lastId) return@OnDestinationChangedListener
            val from = lastId
            lastId = entry.id
            val pagedFrom = previous?.takeIf {
                CinemaShelf.paging && from == it.detail && controller.previousBackStackEntry?.id == it.source
            }
            val returning = previous?.takeIf { it.source == entry.id }
            previous = null
            expand.path = returning
            if (!enabled || destination.route != Screen.Detail.route) return@OnDestinationChangedListener
            val saved = entry.savedStateHandle
            val pushing = from != null && controller.previousBackStackEntry?.id == from
            if (pushing && !CinemaShelf.paging && args?.getString("playOnLoad") != "true" &&
                !ServerCatalog.isCollection(args?.getString("itemId"), args?.getString("itemType"))
            ) {
                CinemaMenuAnchor.current()?.takeIf { it.hasFocus }?.windowBounds()
                    ?.takeUnless { it.isEmpty }?.let { rect ->
                        saved[SOURCE] = from
                        saved[BOUNDS] = RectF(rect.left, rect.top, rect.right, rect.bottom)
                    }
            }
            // Paging replaces the detail entry while the same shelf remains underneath.
            if (pagedFrom != null) {
                saved[SOURCE] = pagedFrom.source
                val bounds = pagedFrom.bounds
                saved[BOUNDS] = RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)
            }
            val source = saved.get<String>(SOURCE) ?: return@OnDestinationChangedListener
            val rect = saved.get<RectF>(BOUNDS) ?: return@OnDestinationChangedListener
            previous = CardPath(source, entry.id, Rect(rect.left, rect.top, rect.right, rect.bottom))
            if (pushing && source == from) expand.path = previous
        }
        if (enabled) navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    return expand
}

internal val LocalNeighbourOffset = staticCompositionLocalOf<State<Float>?> { null }

internal val LocalCardFrame = staticCompositionLocalOf<androidx.compose.runtime.MutableState<State<Float>?>?> { null }

/** Crop the growing artwork to the interpolated card without stretching a portrait into landscape. */
private class CardCrop(val width: Float, val inset: Float, val topRadius: Float, val bottomRadius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val x = (size.width - width) / 2f
        val top = CornerRadius(topRadius)
        val bottom = CornerRadius(bottomRadius)
        return Outline.Rounded(RoundRect(x, inset, size.width - x, size.height, top, top, bottom, bottom))
    }
}

@Composable
internal fun AnimatedContentScope.CardTransition(path: CardPath?, content: @Composable () -> Unit) {
    // Keep the content at the same composition position when another route covers the title.
    val progress = transition.animateFloat(
        transitionSpec = { if (targetState == EnterExitState.Visible) CinemaTokens.cardOpen else CinemaTokens.cardClose },
        label = "titleCard"
    ) { if (path == null || it == EnterExitState.Visible) 1f else 0f }
    // The shelf fades independently of the longer spring settling the frame.
    val shade = transition.animateFloat(
        transitionSpec = { tween(150, easing = CinemaTokens.easeOut) },
        label = "titleBackdrop"
    ) { if (path == null || it == EnterExitState.Visible) 1f else 0f }
    val offset = transition.animateFloat(
        transitionSpec = {
            if (targetState == EnterExitState.Visible) tween(300, 600, CinemaTokens.easeOut)
            else tween(150, easing = CinemaTokens.easeOut)
        }, label = "neighbourOffset"
    ) { state ->
        when {
            path == null || state == EnterExitState.Visible -> 0f
            state == EnterExitState.PreEnter -> 40f
            else -> 100f
        }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val backdrop = if (path == null) Modifier else Modifier
        .onGloballyPositioned { origin = it.positionInWindow() }
        .drawBehind {
            drawRect(CinemaTokens.Page, alpha = shade.value)
        }
    val frame = remember { mutableStateOf<State<Float>?>(null) }
    val artwork = if (path == null) Modifier else Modifier.graphicsLayer {
        val t = progress.value.coerceIn(0f, 1f)
        if (t < 1f && size.width > 0f && size.height > 0f) {
            val card = path.bounds
            // Scale by height and crop around the artwork's centre. The outer strips
            // remain visible briefly as the neighbouring cards slide away.
            val rest = (1f - (frame.value?.value ?: 1f)).coerceIn(0f, 1f)
            val inset = FrameTop.toPx() * rest
            val span = size.width - 2f * FrameSide.toPx() * rest
            val width = lerp(card.width, span, t)
            val scale = maxOf(lerp(card.height / (size.height - inset).coerceAtLeast(1f), 1f, t), width / span.coerceAtLeast(1f))
            // Let the side previews emerge continuously at the end of the
            // expansion and tuck back in before returning to the poster.
            val reveal = ((t - 0.8f) * 5f).coerceIn(0f, 1f)
            val mask = 1f - reveal * reveal * (3f - 2f * reveal)
            scaleX = scale
            scaleY = scale
            translationX = (card.center.x - origin.x - size.width / 2) * (1f - t)
            translationY = (card.center.y - origin.y - size.height / 2) * (1f - t) + inset * (t - scale) / 2
            shape = CardCrop(
                lerp(size.width, width / scale, mask),
                inset * mask,
                lerp(CinemaTokens.CardRadius.toPx(), FrameRadius.toPx() * rest, t) * mask / scale,
                CinemaTokens.CardRadius.toPx() * (1f - t) / scale
            )
            clip = true
            val blend = (t / 0.36f).coerceIn(0f, 1f)
            alpha = blend * blend * (3f - 2f * blend)
        }
    }
    CompositionLocalProvider(LocalNeighbourOffset provides offset, LocalCardFrame provides frame) {
        Box(Modifier.fillMaxSize().then(backdrop)) {
            Box(Modifier.fillMaxSize().then(artwork)) { content() }
        }
    }
}
