package com.nuvio.tv.ui.theme

import android.app.ActivityManager
import android.content.Context
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** True when the Cinema home layout is selected; shared components switch their look on it. */
val LocalCinemaStyle = staticCompositionLocalOf { false }

/**
 * Sizes, colours and timings of the Cinema look. Every animation that uses these runs on
 * graphics-layer or draw properties only, so nothing is measured or laid out while it plays.
 */
object CinemaTokens {
    /** The page behind rows, Search, Library and Settings. */
    val Page = Color(0xFF2A2C2B)
    val Background = Color(0xFF060608)
    /** Settings and its rows. */
    val PanelBackground = Page
    val RowFill = Color(0xFF3F4140)
    val RowFocused = Color(0xFFE8EAE9)
    val Glyph = Color(0xFF4F5150)
    val TextPrimary = Color.White
    val TextSecondary = Color.White.copy(alpha = 0.60f)
    val TextOnLight = Color(0xFF111113)

    val SideMargin = 40.dp
    val CardGap = 20.dp
    val CardRadius = 12.dp
    val PillRadius = 26.dp
    val PanelRadius = 28.dp
    val CaptionHeight = 28.dp
    val ContinueWatchingWidth = 160.dp
    val ContinueWatchingHeight = 114.dp

    /** Buttons over artwork: dark glass that takes half the light. Rows inside panels use [GlassFill]. */
    val GlassControl = Color.Black.copy(alpha = 0.5f)
    val GlassFill = Color.White.copy(alpha = 0.12f)
    val GlassFillStrong = Color.White.copy(alpha = 0.28f)
    val OverVideoPanel = Color(0xD1101114)
    val GlassEdge = Color.White.copy(alpha = 0.15f)
    /** The Play pill while another button has focus. */
    val PlayResting = GlassControl
    val GlassFocused = Color(0xFFE6E6E6)
    /** Panel colour when there is no blurred picture behind it. */
    val GlassPanelFallback = Color(0xFF1A1A1E).copy(alpha = 0.94f)

    const val FOCUS_SCALE = 1.10f
    const val BUTTON_FOCUS_SCALE = 1.06f
    const val PRESSED_SCALE = 0.95f
    const val HERO_DIM = 0.35f

    val focusSpring = spring<Float>(dampingRatio = 0.8f, stiffness = 400f)

    /** A card rising under focus, and settling back as focus leaves it. */
    val cardLift: AnimationSpec<Float> = tween(140, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f))

    /**
     * The long, soft settle shared by everything that travels: rows, pages of the banner and a card
     * opening into its page. Most of the distance is covered in the first quarter second.
     */
    fun settle(visibilityThreshold: Float = Spring.DefaultDisplacementThreshold) = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 80f,
        visibilityThreshold = visibilityThreshold
    )

    /**
     * Rows and the page: away at once, then a long soft stop. Half the way is covered in the first
     * 100 ms. Bring-into-view starts the curve again on every frame from where it has got to, so
     * what plays out is its opening slope over and over, which is that same decay.
     */
    val rowScroll: AnimationSpec<Float> = tween(950, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))

    /** A row stays still while the focused card is on screen, and moves just enough when it is not. */
    fun rowScrollDistance(offset: Float, size: Float, containerSize: Float, margin: Float): Float = when {
        offset < margin -> offset - margin
        offset + size > containerSize - margin -> offset + size - (containerSize - margin)
        else -> 0f
    }

    fun <T> standard(durationMillis: Int, delayMillis: Int = 0): AnimationSpec<T> =
        tween(durationMillis, delayMillis, FastOutSlowInEasing)
}

/** Devices where continuous full-screen motion and blurred panels cost more than they are worth. */
object CinemaDevice {
    @Volatile private var lowEnd: Boolean? = null

    fun isLowEnd(context: Context): Boolean = lowEnd ?: run {
        val manager = context.applicationContext
            .getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
        // totalMem excludes memory reserved by the kernel, so a 2 GB device reports about 1.9 GB.
        val totalMb = info.totalMem / (1024 * 1024)
        (manager.isLowRamDevice || manager.memoryClass <= 128 || totalMb < 1800).also { lowEnd = it }
    }
}
