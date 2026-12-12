package com.nuvio.tv.ui.components

import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.CinemaTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The Cinema focus look for [LightweightCard]: the card rises and throws a soft shadow.
 *
 * Everything is a graphics-layer property or a draw-phase read. A card that has never been focused
 * owns no layer and no animation objects.
 */
internal data class CinemaCardVisualElement(
    val bridge: LightweightCardFocusBridge,
    val shape: Shape,
    val focusedScale: Float
) : ModifierNodeElement<CinemaCardVisualNode>() {
    override fun create() = CinemaCardVisualNode(bridge, shape, focusedScale)
    override fun update(node: CinemaCardVisualNode) = node.update(bridge, shape, focusedScale)
    override fun InspectorInfo.inspectableProperties() {
        name = "cinemaCardVisual"
    }
}

internal class CinemaCardVisualNode(
    private var bridge: LightweightCardFocusBridge,
    private var shape: Shape,
    private var focusedScale: Float
) : Modifier.Node(), LayoutModifierNode, CardFocusVisual, CinemaMenuAnchor.Card {

    private class Motion {
        val lift = Animatable(0f)
        val press = Animatable(1f)
    }

    private var motion: Motion? = null
    private var focused = false
    private var zIndex = 0f
    private var liftJob: Job? = null
    private var pressJob: Job? = null

    override val shouldAutoInvalidate: Boolean = false

    fun update(bridge: LightweightCardFocusBridge, shape: Shape, focusedScale: Float) {
        val bridgeChanged = this.bridge !== bridge
        if (bridgeChanged) {
            if (this.bridge.visualNode === this) this.bridge.visualNode = null
            this.bridge = bridge
            bridge.visualNode = this
        }
        val visualChanged = this.shape != shape || this.focusedScale != focusedScale
        this.shape = shape
        this.focusedScale = focusedScale
        if (bridgeChanged && focused != bridge.focused) onFocusChanged(bridge.focused)
        if (visualChanged && motion != null) {
            invalidatePlacement()
        }
    }

    override fun onAttach() {
        bridge.visualNode = this
        if (bridge.focused) onFocusChanged(true)
    }

    override val hasFocus: Boolean get() = focused

    override fun windowBounds(): Rect? =
        if (isAttached) requireLayoutCoordinates().takeIf { it.isAttached }?.boundsInWindow() else null

    /** A quick squeeze that answers a long press, and lets go of a press the menu cut short. */
    override fun pulse() {
        val m = motion ?: return
        bridge.updatePressed(false)
        pressJob?.cancel()
        pressJob = coroutineScope.launch {
            m.press.animateTo(CinemaTokens.PRESSED_SCALE, tween(90))
            m.press.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 420f))
        }
    }

    override fun onDetach() {
        CinemaMenuAnchor.clear(this)
        if (bridge.visualNode === this) bridge.visualNode = null
        reset()
    }

    override fun onReset() = reset()

    private fun reset() {
        liftJob?.cancel(); pressJob?.cancel()
        liftJob = null; pressJob = null
        focused = false
        zIndex = 0f
        motion = null
        bridge.clearInteractionState()
    }

    override fun onFocusChanged(nowFocused: Boolean) {
        if (focused == nowFocused || !isAttached) return
        focused = nowFocused
        val m = motion ?: Motion().also { motion = it }
        zIndex = if (nowFocused) 1f else 0.5f
        if (nowFocused) CinemaMenuAnchor.set(this)
        invalidatePlacement()

        liftJob?.cancel()
        liftJob = coroutineScope.launch {
            m.lift.animateTo(if (nowFocused) 1f else 0f, CinemaTokens.cardLift)
            if (!nowFocused) {
                zIndex = 0f
                invalidatePlacement()
            }
        }
        if (!nowFocused) {
            pressJob?.cancel()
            pressJob = coroutineScope.launch { m.press.animateTo(1f, CinemaTokens.focusSpring) }
        }
    }

    override fun onPressChanged(nowPressed: Boolean) {
        if (!isAttached) return
        val m = motion ?: return
        pressJob?.cancel()
        pressJob = coroutineScope.launch {
            if (nowPressed) {
                m.press.animateTo(CinemaTokens.PRESSED_SCALE, tween(80))
            } else {
                m.press.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 500f))
            }
        }
    }

    private val layerBlock: GraphicsLayerScope.() -> Unit = {
        motion?.let { m ->
            val lift = m.lift.value
            val scale = (1f + (focusedScale - 1f) * lift) * m.press.value
            scaleX = scale
            scaleY = scale
            shadowElevation = 24.dp.toPx() * lift.coerceIn(0f, 1f)
            this.shape = this@CinemaCardVisualNode.shape
            clip = false
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            if (motion != null) {
                placeable.placeWithLayer(0, 0, zIndex = zIndex, layerBlock = layerBlock)
            } else {
                placeable.place(0, 0)
            }
        }
    }
}
