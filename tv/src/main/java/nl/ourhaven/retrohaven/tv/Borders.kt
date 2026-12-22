package nl.ourhaven.retrohaven.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import nl.ourhaven.retrohaven.dp
import kotlin.math.max

/**
 * De randen naast het spelbeeld. Ligt over de speler heen en tekent alleen buiten [game],
 * dus over de zwarte balken die de emulator zelf overlaat.
 */
class Borders(context: Context, private val style: Int) : View(context) {
    /** Waar het spelbeeld staat, in pixels. Leeg zolang we dat niet weten. */
    private val game = RectF()
    var color = Color.rgb(84, 91, 170)
        set(value) { field = value; invalidate() }
    var picture: Bitmap? = null
        set(value) { field = value; invalidate() }
    var cover: Bitmap? = null
        set(value) {
            // Heel klein maken en weer groot tekenen geeft vanzelf een wazig beeld.
            field = value?.let { Bitmap.createScaledBitmap(it, 18, 24, true) }
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()
    private val dst = RectF()

    fun place(rect: RectF) {
        if (game == rect) return
        game.set(rect)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (game.isEmpty) return
        canvas.save()
        canvas.clipOutRect(game)
        canvas.drawColor(Color.BLACK)
        when (style) {
            Settings.COLOR -> gradient(canvas)
            Settings.PICTURE -> picture?.let { sides(canvas, it) } ?: gradient(canvas)
            Settings.COVER -> cover?.let { whole(canvas, it) } ?: gradient(canvas)
            Settings.ARCADE -> cabinet(canvas)
        }
        canvas.restore()
        // Een dun randje om het spelbeeld.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = context.dp(2).toFloat()
        paint.color = if (style == Settings.COLOR) Color.argb(150, 255, 255, 255) else Color.argb(220, 10, 10, 16)
        canvas.drawRect(game, paint)
        paint.style = Paint.Style.FILL
    }

    private fun gradient(canvas: Canvas) {
        val dark = Color.rgb((Color.red(color) * 0.3f).toInt(), (Color.green(color) * 0.3f).toInt(), (Color.blue(color) * 0.3f).toInt())
        paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), color, dark, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
    }

    private fun shade(canvas: Canvas, alpha: Int) {
        paint.color = Color.argb(alpha, 0, 0, 0)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    /** Vult [dst] met het deel van [bmp] tussen [from] en [to] (0..1 van de breedte), zonder uitrekken. */
    private fun part(canvas: Canvas, bmp: Bitmap, from: Float, to: Float) {
        if (dst.width() < 1f || dst.height() < 1f) return
        val left = bmp.width * from
        val wide = bmp.width * (to - from)
        val scale = max(dst.width() / wide, dst.height() / bmp.height)
        val w = dst.width() / scale
        val h = dst.height() / scale
        val x = left + (wide - w) / 2
        val y = (bmp.height - h) / 2
        src.set(x.toInt().coerceAtLeast(0), y.toInt().coerceAtLeast(0), (x + w).toInt().coerceAtMost(bmp.width), (y + h).toInt().coerceAtMost(bmp.height))
        paint.color = Color.WHITE
        canvas.drawBitmap(bmp, src, dst, paint)
    }

    /** Links de rustige kant van de consoleplaat, rechts de kant met de console. */
    private fun sides(canvas: Canvas, bmp: Bitmap) {
        if (game.left > 1f) {
            dst.set(0f, 0f, game.left, height.toFloat())
            part(canvas, bmp, 0f, 0.3f)
            dst.set(game.right, 0f, width.toFloat(), height.toFloat())
            part(canvas, bmp, 0.5f, 1f)
        } else {
            whole(canvas, bmp)
            return
        }
        shade(canvas, 90)
    }

    private fun whole(canvas: Canvas, bmp: Bitmap) {
        dst.set(0f, 0f, width.toFloat(), height.toFloat())
        part(canvas, bmp, 0f, 1f)
        shade(canvas, 115)
    }

    /** Donkere speelhalkast met drie gekleurde banen aan elke kant. */
    private fun cabinet(canvas: Canvas) {
        canvas.drawColor(Color.rgb(24, 22, 34))
        val side = game.left
        if (side < context.dp(20)) return
        val h = height.toFloat()
        val colors = intArrayOf(Color.rgb(232, 60, 70), Color.rgb(250, 170, 40), Color.rgb(60, 190, 220))
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = side * 0.06f
        for ((i, c) in colors.withIndex()) {
            paint.color = c
            val x = side * (0.17f + i * 0.14f)
            val bend = side * 0.28f
            val line = Path().apply {
                moveTo(x, 0f); lineTo(x, h * 0.57f); lineTo(x + bend, h * 0.7f); lineTo(x + bend, h)
            }
            canvas.drawPath(line, paint)
            // Rechts gelijk aan links, net als in het voorbeeld.
            canvas.save()
            canvas.translate(game.right, 0f)
            canvas.drawPath(line, paint)
            canvas.restore()
        }
        paint.style = Paint.Style.FILL
    }
}
