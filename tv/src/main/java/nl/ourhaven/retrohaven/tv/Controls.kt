package nl.ourhaven.retrohaven.tv

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.min

/**
 * Foto van de controller (8BitDo Ultimate 2) met bij elke knop wat hij doet in het spel.
 * De plek is die op je controller (nummers van de RetroPad, zie Pad); de tekst hoort bij het systeem.
 */
class Controls(c: Context) : View(c) {
    private var title = ""
    private var keys: Map<Int, String> = emptyMap()
    private var leftStick = ""
    private var rightStick = ""
    private var combo = ""
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val photo = BitmapFactory.decodeResource(resources, R.drawable.pad_ultimate)

    /** system is de naam die de speler zelf gebruikt (getCore(true)), slug die van RomM. */
    fun set(system: String, slug: String, comboName: String, moved: Map<Int, Int>) {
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
        // Plek op de controller naar wat die knop doet, ook als je knoppen hebt verplaatst.
        keys = moved.mapNotNull { (place, index) -> map[index]?.let { place to it } }.toMap()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.argb(242, 0, 0, 0))
        // Getekend op een vel van 640 x 360, daarna passend gemaakt.
        val s = min(width / 640f, height / 360f)
        canvas.translate((width - 640 * s) / 2, (height - 360 * s) / 2)
        canvas.scale(s, s)

        text(canvas, title, 320f, 26f, 19f, Tv.TEXT)
        canvas.drawBitmap(photo, null, RectF(170f, 62f, 470f, 272f), smooth)

        // Knoppen aan de zijkanten: punt op de foto (in pixels van de uitsnede) en de regel waar de tekst staat.
        side(canvas, 12, "L2", 157f, 11f, 76f, true)
        side(canvas, 10, "L1", 107f, 48f, 112f, true)
        side(canvas, 13, "R2", 717f, 11f, 76f, false)
        side(canvas, 11, "R1", 767f, 48f, 112f, false)

        // Select en Start staan erboven.
        top(canvas, 2, "\u2212", 323f, 96f, 236f)
        top(canvas, 3, "+", 551f, 96f, 404f)

        stick(canvas, 14, leftStick, "Left stick", 187f, 170f, 160f, true)
        line(canvas, 315f, 311f, 156f, 226f)
        label(canvas, "D-pad", "Move", 226f, true)
        stick(canvas, 15, rightStick, "Right stick", 560f, 311f, 256f, false)

        // De vier knoppen rechts, met de letters en kleuren van de controller.
        line(canvas, 690f, 171f, 482f, 152f)
        face(canvas, 9, "Y", Color.rgb(240, 205, 60), 152f)
        face(canvas, 1, "X", Color.rgb(70, 180, 240), 172f)
        face(canvas, 8, "B", Color.rgb(235, 80, 80), 192f)
        face(canvas, 0, "A", Color.rgb(90, 210, 110), 212f)

        text(canvas, "Menu: $combo", 320f, 318f, 13f, Tv.ACCENT)
        text(canvas, "Press any button to close", 320f, 342f, 12f, Tv.MUTED)
    }

    private fun text(canvas: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.CENTER) {
        paint.color = color
        paint.textSize = size
        paint.textAlign = align
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText(value, x, y, paint)
    }

    /** Lijn van een punt op de foto naar de tekst. */
    private fun line(canvas: Canvas, px: Float, py: Float, x: Float, y: Float) {
        val fx = 170f + px * 300f / 874f
        val fy = 62f + py * 210f / 612f
        paint.color = Color.argb(150, 255, 255, 255)
        paint.strokeWidth = 1f
        canvas.drawLine(fx, fy, x, y, paint)
        canvas.drawCircle(fx, fy, 2.5f, paint)
    }

    /** Naam van de knop (klein) met eronder wat hij doet. */
    private fun label(canvas: Canvas, button: String, action: String, y: Float, left: Boolean) {
        val x = if (left) 150f else 490f
        val align = if (left) Paint.Align.RIGHT else Paint.Align.LEFT
        text(canvas, button, x, y - 3f, 10f, Tv.MUTED, align)
        text(canvas, action, x, y + 11f, 13f, Tv.TEXT, align)
    }

    private fun side(canvas: Canvas, index: Int, button: String, px: Float, py: Float, y: Float, left: Boolean) {
        val action = keys[index] ?: return
        line(canvas, px, py, if (left) 156f else 484f, y)
        label(canvas, button, action, y, left)
    }

    private fun top(canvas: Canvas, index: Int, button: String, px: Float, py: Float, x: Float) {
        val action = keys[index] ?: return
        line(canvas, px, py, x, 58f)
        text(canvas, "$button  $action", x, 52f, 13f, Tv.TEXT)
    }

    private fun stick(canvas: Canvas, index: Int, move: String, button: String, px: Float, py: Float, y: Float, left: Boolean) {
        val press = keys[index]?.let { "press: $it" }
        val action = listOfNotNull(move.ifEmpty { null }, press).joinToString("  -  ")
        if (action.isEmpty()) return
        line(canvas, px, py, if (left) 156f else 484f, y)
        label(canvas, button, action, y, left)
    }

    private fun face(canvas: Canvas, index: Int, letter: String, color: Int, y: Float) {
        val action = keys[index]
        text(canvas, letter, 490f, y + 5f, 15f, color, Paint.Align.LEFT)
        text(canvas, action ?: "-", 508f, y + 5f, 13f, if (action == null) Tv.MUTED else Tv.TEXT, Paint.Align.LEFT)
    }
}
