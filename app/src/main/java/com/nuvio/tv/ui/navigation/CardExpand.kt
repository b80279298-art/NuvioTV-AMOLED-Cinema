package com.nuvio.tv.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.util.lerp
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import com.nuvio.tv.ui.components.CinemaMenuAnchor
import com.nuvio.tv.ui.theme.CinemaTokens
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Opening a title grows its card until it fills the screen, and the details page appears on it.
 *
 * Only one rounded rectangle is drawn over the page, so the growth stays even while the details
 * page is being put together underneath.
 */
internal class CardExpand {
    var card by mutableStateOf<Rect?>(null)
    val growth = Animatable(0f)
    val cover = Animatable(0f)

    /** Where the card sits on the screen; the details page shrinks back toward it. */
    var origin = TransformOrigin.Center
}

@Composable
internal fun rememberCardExpand(navController: NavHostController, enabled: Boolean): CardExpand {
    val expand = remember { CardExpand() }
    val scope = rememberCoroutineScope()
    DisposableEffect(navController, enabled) {
        var lastEntryId: String? = null
        var job: Job? = null
        val listener = NavController.OnDestinationChangedListener { controller, destination, _ ->
            val opened = lastEntryId != null && controller.previousBackStackEntry?.id == lastEntryId
            lastEntryId = controller.currentBackStackEntry?.id
            if (!enabled || !opened || destination.route != Screen.Detail.route) return@OnDestinationChangedListener
            val bounds = CinemaMenuAnchor.current()?.takeIf { it.hasFocus }?.windowBounds()
                ?: return@OnDestinationChangedListener
            job?.cancel()
            job = scope.launch {
                expand.growth.snapTo(0f)
                expand.cover.snapTo(1f)
                expand.card = bounds
                // The last few pixels of a spring take long to settle; the page need not wait for them.
                expand.growth.animateTo(1f, CinemaTokens.settle(visibilityThreshold = 0.02f))
                expand.cover.animateTo(0f, tween(220))
                expand.card = null
            }
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose {
            navController.removeOnDestinationChangedListener(listener)
            job?.cancel()
            expand.card = null
        }
    }
    return expand
}

@Composable
internal fun Modifier.cardExpand(expand: CardExpand): Modifier {
    val color = NuvioTheme.colors.Background
    return drawWithContent {
        drawContent()
        val card = expand.card ?: return@drawWithContent
        val growth = expand.growth.value.coerceIn(0f, 1f)
        expand.origin = TransformOrigin(card.center.x / size.width, card.center.y / size.height)
        drawRoundRect(
            color = color,
            topLeft = Offset(lerp(card.left, 0f, growth), lerp(card.top, 0f, growth)),
            size = Size(lerp(card.width, size.width, growth), lerp(card.height, size.height, growth)),
            cornerRadius = CornerRadius(CinemaTokens.CardRadius.toPx() * (1f - growth * growth)),
            // Takes the card's place quickly, so the poster does not vanish in a single frame.
            alpha = expand.cover.value * (growth * 8f).coerceAtMost(1f)
        )
    }
}
