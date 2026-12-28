package io.github.sceneview.node

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import io.github.sceneview.math.Size
import kotlin.math.ceil

// Resolution is independent of world size. Reserve four extra pixels above and below the
// font metrics and enough room for rounded corners at both ends.
internal const val LABEL_EM = 64f

/** Measured once per string and face. Keep the ink overhang of an italic or fallback glyph. */
internal fun measureLabel(text: String, typeface: Typeface): TextLabel {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = LABEL_EM
        this.typeface = typeface
    }
    val ink = Rect()
    paint.getTextBounds(text, 0, text.length, ink)
    val left = minOf(0, ink.left)
    val right = maxOf(paint.measureText(text), ink.right.toFloat())
    val top = minOf(paint.ascent(), ink.top.toFloat())
    val bottom = maxOf(paint.descent(), ink.bottom.toFloat())
    return TextLabel(right - left + 40f, bottom - top + 8f, 20f - left, 4f - top)
}

internal class TextLabel(
    private val width: Float,
    private val height: Float,
    private val x: Float,
    private val baseline: Float,
) {
    // Nearby readings on a ruler can reuse the same texture. Undo the rounding (and the
    // resolution cap for very long lines) on the quad, so letters keep their proportions.
    val bitmapWidth = ceil(width / 64f).toInt().coerceIn(1, 64) * 64
    val bitmapHeight = ceil(height).toInt().coerceIn(1, 256)

    fun size(height: Float, maxWidth: Float?): Size {
        require(height.isFinite() && height > 0f) { "height must be finite and positive" }
        require(maxWidth == null || maxWidth.isFinite() && maxWidth > 0f) {
            "maxWidth must be finite and positive"
        }
        val aspect = width / this.height
        val h = if (maxWidth == null) height else minOf(height, maxWidth / aspect)
        return Size(h * aspect, h)
    }

    fun draw(text: String, typeface: Typeface, fontSize: Float, color: Int, background: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(bitmapWidth / width, bitmapHeight / height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = background
        val radius = height * 0.2f
        canvas.drawRoundRect(0f, 0f, width, height, radius, radius, paint)
        paint.color = color
        paint.textSize = fontSize
        paint.typeface = typeface
        canvas.drawText(text, x, baseline, paint)
        return bitmap
    }
}
