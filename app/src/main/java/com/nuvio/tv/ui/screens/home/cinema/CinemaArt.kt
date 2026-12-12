package com.nuvio.tv.ui.screens.home.cinema

import android.content.Context
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import com.nuvio.tv.core.image.CustomPosterFallbackInterceptor
import com.nuvio.tv.domain.model.MetaPreview
import kotlin.math.roundToInt

/**
 * Crops a picture to the card it is shown on and paints the shade its text sits on, once, off the
 * main thread. The card then costs one opaque textured draw, and a wide backdrop takes no more
 * memory than the part of it that is visible.
 */
internal class CardArt(
    private val width: Int,
    private val height: Int,
    /** Where the shade begins, as a fraction of the height; 1 paints none. */
    private val shadeFrom: Float,
    private val shadeTo: Float
) : Transformation() {
    override val cacheKey = "cardArt-$width-$height-$shadeFrom-$shadeTo"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val scale = maxOf(width / input.width.toFloat(), height / input.height.toFloat())
        val w = input.width * scale
        val h = input.height * scale
        val left = (width - w) / 2f
        // Faces sit in the upper part of most pictures, so a tall one loses more from the bottom.
        val top = (height - h) * 0.3f
        canvas.drawBitmap(input, null, RectF(left, top, left + w, top + h), paint)
        if (shadeFrom < 1f) {
            fun dark(alpha: Float) = (alpha * 255).roundToInt() shl 24
            paint.shader = LinearGradient(
                0f, height * shadeFrom, 0f, height.toFloat(),
                intArrayOf(0, dark(shadeTo * 0.72f), dark(shadeTo)),
                floatArrayOf(0f, 0.6f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, height * shadeFrom, width.toFloat(), height.toFloat(), paint)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            output.copy(Bitmap.Config.HARDWARE, false)?.let { output.recycle(); return it }
        }
        return output
    }
}

internal fun cardArtRequest(
    context: Context,
    url: String?,
    width: Int,
    height: Int,
    shadeFrom: Float = 1f,
    shadeTo: Float = 0.85f
): ImageRequest = ImageRequest.Builder(context)
    .data(url)
    .crossfade(false)
    .size(width, height)
    .transformations(CardArt(width, height, shadeFrom, shadeTo))
    .build()

/**
 * A poster as Home shows it, decoded at the size it has under focus so it stays sharp when it
 * grows. Rows and their prefetch both use this, so they share one memory cache entry.
 */
internal fun posterRequest(
    context: Context,
    item: MetaPreview,
    width: Int,
    height: Int,
    revision: Int = 0
): ImageRequest = ImageRequest.Builder(context)
    .data(item.poster)
    .crossfade(false)
    .memoryCacheKey("${item.poster}_${width}x${height}_v$revision")
    .size(width, height)
    .apply {
        val fallback = item.rawPosterUrl
        if (!fallback.isNullOrBlank() && fallback != item.poster) {
            memoryCacheKeyExtras(mapOf(CustomPosterFallbackInterceptor.FALLBACK_URL_KEY to fallback))
        }
    }
    .build()
