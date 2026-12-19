package nl.ourhaven.retrohaven

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Zelfgetekende icoontjes voor de onderbalk, zodat ze allemaal even groot en scherp zijn (geen emoji). */
class NavIcon(context: Context, private val kind: Int) : View(context) {
    var tint: Int = C.MUTED
        set(v) {
            field = v
            invalidate()
        }

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height).toFloat()
        if (s <= 0f) return
        val ox = (width - s) / 2f
        val oy = (height - s) / 2f
        canvas.save()
        canvas.translate(ox, oy)
        val u = s / 24f
        stroke.color = tint
        stroke.strokeWidth = 1.9f * u
        fill.color = tint
        when (kind) {
            0 -> gamepad(canvas, u)
            1 -> star(canvas, u)
            2 -> books(canvas, u)
            else -> magnifier(canvas, u)
        }
        canvas.restore()
    }

    private fun gamepad(c: Canvas, u: Float) {
        val body = RectF(2.5f * u, 6.5f * u, 21.5f * u, 18f * u)
        c.drawRoundRect(body, 6f * u, 6f * u, stroke)
        // kruisje links
        c.drawLine(5.2f * u, 12.2f * u, 8.8f * u, 12.2f * u, stroke)
        c.drawLine(7f * u, 10.4f * u, 7f * u, 14f * u, stroke)
        // twee knoppen rechts
        c.drawCircle(15.5f * u, 13.6f * u, 1.25f * u, fill)
        c.drawCircle(18.2f * u, 11f * u, 1.25f * u, fill)
    }

    private fun star(c: Canvas, u: Float) {
        val path = Path()
        val cx = 12f * u
        val cy = 12.8f * u
        val outer = 10f * u
        val inner = 4.3f * u
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) outer else inner
            val a = Math.toRadians((-90 + i * 36).toDouble())
            val x = cx + (r * Math.cos(a)).toFloat()
            val y = cy + (r * Math.sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        c.drawPath(path, stroke)
    }

    private fun books(c: Canvas, u: Float) {
        // drie boeken naast elkaar, het derde staat schuin
        c.drawRoundRect(RectF(3.5f * u, 4f * u, 8.5f * u, 20f * u), 1.2f * u, 1.2f * u, stroke)
        c.drawRoundRect(RectF(10f * u, 4f * u, 15f * u, 20f * u), 1.2f * u, 1.2f * u, stroke)
        c.save()
        c.rotate(-16f, 19.5f * u, 20f * u)
        c.drawRoundRect(RectF(16.5f * u, 5f * u, 21.5f * u, 20f * u), 1.2f * u, 1.2f * u, stroke)
        c.restore()
        c.drawLine(3.5f * u, 8.5f * u, 8.5f * u, 8.5f * u, stroke)
        c.drawLine(10f * u, 8.5f * u, 15f * u, 8.5f * u, stroke)
    }

    private fun magnifier(c: Canvas, u: Float) {
        c.drawCircle(10.5f * u, 10.5f * u, 6.6f * u, stroke)
        c.drawLine(15.4f * u, 15.4f * u, 21f * u, 21f * u, stroke)
    }

}
