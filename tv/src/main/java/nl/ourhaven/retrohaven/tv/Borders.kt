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

    /** Het echte plaatje van een handheld, zodra het geladen is. */
    var art: Handheld.Art? = null
        set(value) { field = value; invalidate() }
    private var pressed: Set<Int> = emptySet()

    /** Laat de knoppen op het plaatje meebewegen. Tekent alleen als er aan het plaatje iets verandert. */
    fun press(now: Set<Int>) {
        val sprites = art?.shown
        val changed = sprites != null && sprites.any { it.down(pressed) != it.down(now) }
        pressed = now
        if (changed) invalidate()
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()
    private val dst = RectF()

    fun place(rect: RectF) {
        if (game == rect) return
        game.set(rect)
        invalidate()
    }

    private fun photo(canvas: Canvas, art: Handheld.Art) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.color = Color.WHITE
        dst.set(0f, 0f, w, h)
        canvas.drawBitmap(art.background, null, dst, paint)
        for (s in art.shown) {
            if (s.down(pressed)) continue
            val bmp = art.sprites[s.file] ?: continue
            dst.set((s.x - s.hw) * w, (s.y - s.hh) * h, (s.x + s.hw) * w, (s.y + s.hh) * h)
            canvas.drawBitmap(bmp, null, dst, paint)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (game.isEmpty) return
        art?.let { photo(canvas, it); return }
        canvas.save()
        canvas.clipOutRect(game)
        canvas.drawColor(Color.BLACK)
        when (style) {
            Settings.COLOR -> gradient(canvas)
            Settings.PICTURE -> picture?.let { sides(canvas, it) } ?: gradient(canvas)
            Settings.COVER -> cover?.let { whole(canvas, it) } ?: gradient(canvas)
            Settings.ARCADE -> cabinet(canvas)
            // Zolang het plaatje er niet is (of niet op de server staat): een eigen getekende handheld.
            Settings.HANDHELD_GB, Settings.HANDHELD_GBC -> handheld(canvas, Color.rgb(188, 186, 178), Color.rgb(140, 138, 132), Color.rgb(48, 46, 52), Color.rgb(150, 44, 86))
            // Consolerand die nog niet geladen is: gewoon het kleurverloop.
            in Settings.FIRST_FRAME until Settings.SCREENS.size -> gradient(canvas)
            Settings.HANDHELD_GBA -> handheld(canvas, Color.rgb(86, 74, 160), Color.rgb(58, 48, 116), Color.rgb(214, 212, 222), Color.rgb(214, 212, 222))
            else -> handheld(canvas, Color.rgb(34, 34, 40), Color.rgb(72, 72, 84), Color.rgb(92, 92, 104), Color.rgb(92, 92, 104))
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

    /** Een eigen getekende handheld om het beeld: kruis links, twee knoppen rechts. */
    private fun handheld(canvas: Canvas, body: Int, edge: Int, cross: Int, buttons: Int) {
        val w = width.toFloat()
        val h = height.toFloat()
        val unit = h / 720f
        canvas.drawColor(Color.rgb(10, 10, 14))
        val shell = RectF(8 * unit, 8 * unit, w - 8 * unit, h - 8 * unit)
        paint.color = body
        canvas.drawRoundRect(shell, 60 * unit, 60 * unit, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 6 * unit
        paint.color = edge
        canvas.drawRoundRect(shell, 60 * unit, 60 * unit, paint)
        paint.style = Paint.Style.FILL
        // Donkere rand om het scherm.
        paint.color = Color.rgb(26, 26, 34)
        val glass = RectF(game.left - 24 * unit, game.top - 28 * unit, game.right + 24 * unit, game.bottom + 28 * unit)
        canvas.drawRoundRect(glass, 22 * unit, 22 * unit, paint)

        val side = glass.left
        if (side < w * 0.05f) return
        val left = 8 * unit + (side - 8 * unit) / 2
        val right = w - left
        val arm = minOf(58 * unit, (side - 24 * unit) / 3)
        val mid = h * 0.46f
        paint.color = cross
        canvas.drawRoundRect(left - arm * 1.4f, mid - arm / 2, left + arm * 1.4f, mid + arm / 2, arm * 0.16f, arm * 0.16f, paint)
        canvas.drawRoundRect(left - arm / 2, mid - arm * 1.4f, left + arm / 2, mid + arm * 1.4f, arm * 0.16f, arm * 0.16f, paint)
        val r = minOf(36 * unit, (side - 24 * unit) / 5)
        paint.color = buttons
        canvas.drawCircle(right - r * 1.15f, mid + r, r, paint)
        canvas.drawCircle(right + r * 1.15f, mid - r, r, paint)
        paint.color = edge
        paint.strokeWidth = 7 * unit
        for (i in 0 until 5) {
            val x = right - r * 1.4f + i * r * 0.6f
            canvas.drawLine(x, h * 0.84f, x + r * 0.8f, h * 0.75f, paint)
        }
        paint.color = Color.rgb(230, 60, 60)
        canvas.drawCircle(left, h * 0.12f, 7 * unit, paint)
    }

    /** Donkere speelhalkast met drie gekleurde banen aan elke kant. */
    private fun cabinet(canvas: Canvas) {
        canvas.drawColor(Color.rgb(24, 22, 34))
        val side = game.left
        if (side < context.dp(6)) return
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
