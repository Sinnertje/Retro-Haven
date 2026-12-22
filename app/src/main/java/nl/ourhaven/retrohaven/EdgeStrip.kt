package nl.ourhaven.retrohaven

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * De strook bij de camera. Tekent de bovenste beeldlijn van elke zichtbare plaat op de plek waar die plaat
 * op dat moment staat, zodat de strook tijdens het vegen meeschuift.
 */
class EdgeStrip : Drawable() {
    /** Een plaat: zijn beeldlijn (of alleen een kleur) en de linkerkant op het scherm. */
    class Part(val line: Bitmap?, val color: Int, val left: Int, val width: Int)

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()
    private var parts = emptyList<Part>()

    private var flat = 0

    /** flatColor ligt over de platen heen; doorzichtig = niets, dekkend = effen (op Continue playing). */
    fun show(next: List<Part>, flatColor: Int) {
        parts = next
        flat = flatColor
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        for (part in parts) {
            target.set(part.left.toFloat(), bounds.top.toFloat(), (part.left + part.width).toFloat(), bounds.bottom.toFloat())
            paint.color = part.color
            if (part.line == null) canvas.drawRect(target, paint) else canvas.drawBitmap(part.line, null, target, paint)
        }
        paint.color = flat
        canvas.drawRect(bounds, paint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
