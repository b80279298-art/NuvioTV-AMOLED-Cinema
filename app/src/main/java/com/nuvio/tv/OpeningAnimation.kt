package com.nuvio.tv

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout

/**
 * The opening animation: the logo tile the system splash leaves on screen, a light that sweeps
 * over it, then the tile grows and fades to show the home screen that has been loading behind it.
 *
 * It sits above the app as a plain view with one bitmap, so it costs nothing to set up, never holds
 * loading back, and is gone from the window once it has played. Any key skips it.
 */
internal class OpeningAnimation private constructor(private val activity: Activity) {
    private val tile = TileView(activity)
    private val cover = FrameLayout(activity).apply {
        setBackgroundColor(Color.BLACK)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val side = (TILE_DP * resources.displayMetrics.density).toInt()
        addView(tile, FrameLayout.LayoutParams(side, side, android.view.Gravity.CENTER))
    }
    private var sweep: ValueAnimator? = null
    private var swept = false
    private var ready = false
    private var leaving = false
    private var skipKey = 0

    private fun start() {
        activity.addContentView(
            cover,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        sweep = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = SWEEP_DELAY_MS
            duration = SWEEP_MS
            interpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
            addUpdateListener { tile.light = it.animatedValue as Float }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    swept = true
                    leaveWhenReady()
                }
            })
            start()
        }
        // Loading that takes unusually long is shown as it is, not hidden behind the logo.
        cover.postDelayed({ leave() }, LONGEST_MS)
    }

    /** The first screen is up; the logo can go as soon as the light has passed. */
    fun onContentReady() {
        ready = true
        leaveWhenReady()
    }

    /** True when the key was spent on skipping the animation. */
    fun consumeKey(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP) {
            return (skipKey == event.keyCode).also { if (it) skipKey = 0 }
        }
        if (skipKey == event.keyCode) return true
        if (leaving || event.action != KeyEvent.ACTION_DOWN) return false
        skipKey = event.keyCode
        leave()
        return true
    }

    private fun leaveWhenReady() {
        if (swept && ready) leave()
    }

    private fun leave() {
        if (leaving) return
        leaving = true
        sweep?.cancel()
        tile.animate().scaleX(1.14f).scaleY(1.14f).alpha(0f)
            .setDuration(LEAVE_MS).setInterpolator(PathInterpolator(0.4f, 0f, 0.9f, 0.6f)).start()
        cover.animate().alpha(0f).setDuration(LEAVE_MS)
            .withEndAction { (cover.parent as? ViewGroup)?.removeView(cover) }
            .start()
    }

    private class TileView(context: Context) : View(context) {
        private val logo = BitmapFactory.decodeResource(
            resources, R.drawable.cinema_logo_large, BitmapFactory.Options().apply { inScaled = false }
        )
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bounds = RectF()
        private val matrix = Matrix()
        private var shader: LinearGradient? = null

        var light = 0f
            set(value) {
                field = value
                invalidate()
            }

        override fun hasOverlappingRendering() = false

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            bounds.set(0f, 0f, w.toFloat(), h.toFloat())
            val band = w * 0.55f
            shader = LinearGradient(
                0f, 0f, band, band * 0.27f,
                intArrayOf(Color.TRANSPARENT, 0x70FFFFFF, Color.TRANSPARENT), null, Shader.TileMode.CLAMP
            ).also { lightPaint.shader = it }
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawBitmap(logo, null, bounds, paint)
            val shader = shader ?: return
            if (light <= 0f || light >= 1f) return
            matrix.setTranslate(-width * 0.8f + light * width * 2f, 0f)
            shader.setLocalMatrix(matrix)
            val corner = width * TILE_CORNER
            canvas.drawRoundRect(bounds, corner, corner, lightPaint)
        }
    }

    companion object {
        private const val TILE_DP = 150
        private const val TILE_CORNER = 0.235f
        private const val SWEEP_DELAY_MS = 120L
        private const val SWEEP_MS = 720L
        private const val LEAVE_MS = 300L
        private const val LONGEST_MS = 3_000L

        /** Once per process, so coming back to the app never replays it. */
        private var played = false

        fun playOnce(activity: Activity): OpeningAnimation? {
            if (played) return null
            played = true
            if (!ValueAnimator.areAnimatorsEnabled()) return null
            return OpeningAnimation(activity).also { it.start() }
        }
    }
}
