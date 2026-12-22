package nl.ourhaven.retrohaven.tv

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.min

/**
 * Tekening van een controller met bij elke knop wat hij doet in het spel.
 * De plek is die op je controller (nummers van de RetroPad, zie Pad); de tekst hoort bij het systeem.
 */
class Controls(c: Context) : View(c) {
    private var title = ""
    private var keys: Map<Int, String> = emptyMap()
    private var leftStick = ""
    private var rightStick = ""
    private var combo = ""
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** system is de naam die de speler zelf gebruikt (getCore(true)), slug die van RomM. */
    fun set(system: String, slug: String, comboName: String) {
        combo = comboName
        leftStick = "Move"
        rightStick = ""
        val start = 3 to "Start"
        val select = 2 to "Select"
        val genesis = mapOf(1 to "A", 0 to "B", 8 to "C", 10 to "X", 9 to "Y", 11 to "Z", 2 to "Mode", start)
        val (name, map) = when {
            slug.contains("neogeo") || slug.contains("neo-geo") ->
                "Neo Geo" to mapOf(0 to "A", 8 to "B", 1 to "C", 9 to "D", 2 to "Coin", start)
            system == "nes" -> "NES" to mapOf(0 to "B", 8 to "A", select, start)
            system == "snes" -> "Super Nintendo" to mapOf(0 to "B", 8 to "A", 1 to "Y", 9 to "X", 10 to "L", 11 to "R", select, start)
            system == "gb" -> "Game Boy" to mapOf(0 to "B", 8 to "A", select, start)
            system == "gba" -> "Game Boy Advance" to mapOf(0 to "B", 8 to "A", 10 to "L", 11 to "R", select, start)
            system == "segaMD" -> "Mega Drive / Genesis" to genesis
            system == "segaCD" -> "Sega CD" to genesis
            system == "sega32x" -> "Sega 32X" to genesis
            system == "segaMS" -> "Master System" to mapOf(0 to "1", 8 to "2", 3 to "Pause")
            system == "segaGG" -> "Game Gear" to mapOf(0 to "1", 8 to "2", start)
            system == "psx" -> {
                rightStick = "Stick"
                leftStick = "Stick"
                "PlayStation" to mapOf(
                    0 to "✕", 8 to "○", 1 to "□", 9 to "△", 10 to "L1", 11 to "R1", 12 to "L2", 13 to "R2",
                    14 to "L3", 15 to "R3", select, start
                )
            }
            system == "n64" -> {
                leftStick = "Stick"
                rightStick = "C"
                "Nintendo 64" to mapOf(0 to "A", 1 to "B", 10 to "L", 11 to "R", 12 to "Z", start)
            }
            system == "pce" -> "PC Engine" to mapOf(8 to "I", 0 to "II", select, 3 to "Run")
            system == "atari2600" -> "Atari 2600" to mapOf(0 to "Fire", 2 to "Select", 3 to "Reset")
            system == "arcade" || system == "mame" -> "Arcade (buttons differ per game)" to
                mapOf(0 to "1", 8 to "2", 1 to "3", 9 to "4", 10 to "5", 11 to "6", 2 to "Coin", start)
            else -> "Standard" to mapOf(0 to "B", 8 to "A", 1 to "Y", 9 to "X", 10 to "L", 11 to "R", 12 to "L2", 13 to "R2", select, start)
        }
        title = "Controls  -  $name"
        keys = map
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.argb(235, 0, 0, 0))
        // Getekend op een vel van 640 x 360, daarna passend gemaakt.
        val s = min(width / 640f, height / 360f)
        canvas.translate((width - 640 * s) / 2, (height - 360 * s) / 2)
        canvas.scale(s, s)

        text(canvas, title, 320f, 30f, 20f, Tv.TEXT)
        box(canvas, 140f, 92f, 500f, 300f, 70f, Tv.CARD)

        shoulder(canvas, 12, 170f, 46f)
        shoulder(canvas, 10, 170f, 72f)
        shoulder(canvas, 13, 390f, 46f)
        shoulder(canvas, 11, 390f, 72f)

        // Kruis
        box(canvas, 201f, 124f, 229f, 208f, 6f, Tv.BUTTON)
        box(canvas, 173f, 152f, 257f, 180f, 6f, Tv.BUTTON)
        text(canvas, "Move", 215f, 226f, 12f, Tv.MUTED)

        face(canvas, 9, 425f, 122f)
        face(canvas, 1, 385f, 162f)
        face(canvas, 8, 465f, 162f)
        face(canvas, 0, 425f, 202f)

        small(canvas, 2, 292f, 150f)
        small(canvas, 3, 348f, 150f)

        stick(canvas, 14, leftStick, 268f, 248f)
        stick(canvas, 15, rightStick, 372f, 248f)

        text(canvas, "Menu: $combo", 320f, 324f, 13f, Tv.ACCENT)
        text(canvas, "Press any button to close", 320f, 346f, 12f, Tv.MUTED)
    }

    private fun box(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float, color: Int) {
        paint.color = color
        canvas.drawRoundRect(RectF(l, t, r, b), radius, radius, paint)
    }

    private fun text(canvas: Canvas, value: String, x: Float, y: Float, size: Float, color: Int) {
        paint.color = color
        paint.textSize = size
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText(value, x, y, paint)
    }

    private fun shoulder(canvas: Canvas, index: Int, x: Float, y: Float) {
        val label = keys[index]
        box(canvas, x, y, x + 80f, y + 22f, 8f, if (label == null) Tv.PANEL else Tv.BUTTON)
        text(canvas, label ?: "-", x + 40f, y + 16f, 13f, if (label == null) Tv.MUTED else Tv.TEXT)
    }

    private fun face(canvas: Canvas, index: Int, x: Float, y: Float) {
        val label = keys[index]
        paint.color = if (label == null) Tv.PANEL else Color.WHITE
        canvas.drawCircle(x, y, 21f, paint)
        if (label != null) {
            val size = if (label.length > 2) 13f else 20f
            text(canvas, label, x, y + size * 0.36f, size, Color.BLACK)
        }
    }

    private fun small(canvas: Canvas, index: Int, x: Float, y: Float) {
        box(canvas, x - 18f, y - 8f, x + 18f, y + 8f, 8f, Tv.BUTTON)
        text(canvas, keys[index] ?: "-", x, y + 25f, 12f, if (keys[index] == null) Tv.MUTED else Tv.TEXT)
    }

    private fun stick(canvas: Canvas, index: Int, move: String, x: Float, y: Float) {
        paint.color = Tv.BUTTON
        canvas.drawCircle(x, y, 27f, paint)
        text(canvas, move.ifEmpty { "-" }, x, y + 5f, 13f, if (move.isEmpty()) Tv.MUTED else Tv.TEXT)
        val press = keys[index]
        if (press != null) text(canvas, "press: $press", x, y + 42f, 11f, Tv.MUTED)
    }
}
