package nl.ourhaven.retrohaven

import android.app.Activity
import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowInsetsControllerCompat

/** De kleuren en eigenschappen van het gekozen thema. Worden gevuld door Themes.load(). Standaard: Neon. */
object C {
    var BG = Color.BLACK
    var CARD = Color.parseColor("#15122A")
    var TEXT = Color.WHITE
    var MUTED = Color.parseColor("#A09DB8")
    var ORANGE = Color.parseColor("#F08A3C")      // de accentkleur
    var YELLOW = Color.parseColor("#F2B84B")      // sterretjes
    var ERROR = Color.parseColor("#FF8A80")
    var ACCENTS = intArrayOf(
        Color.parseColor("#E8554E"), Color.parseColor("#F08A3C"), Color.parseColor("#F2B84B"),
        Color.parseColor("#5FB3A3"), Color.parseColor("#3A8F9A")
    )
    var BAR = Color.parseColor("#0C0A18")
    var CHIP = Color.argb(45, 255, 255, 255)
    var OUTLINE = Color.argb(120, 255, 255, 255)
    var PLAY_BG = Color.WHITE
    var PLAY_TEXT = Color.BLACK
    var SCRIM = Color.argb(150, 0, 0, 0)
    var RADIUS = 1f
    var STROKE = 0
    var STROKE_COLOR = Color.TRANSPARENT
    var SCAN = false
    var PIXEL = false
    var GB = false
    var LIGHT = false
    var BODY: Typeface = Typeface.DEFAULT
}

private class Palette(
    val id: String, val name: String, val style: Int,
    val bg: Int, val card: Int, val text: Int, val muted: Int, val accent: Int, val star: Int, val error: Int,
    val accents: IntArray, val bar: Int, val chip: Int, val outline: Int, val playBg: Int, val playText: Int,
    val scrim: Int, val radius: Float, val stroke: Int, val strokeColor: Int,
    val scan: Boolean, val pixel: Boolean, val gb: Boolean, val light: Boolean, val mono: Boolean
)

object Themes {
    private val list = listOf(
        Palette(
            "neon", "Neon", R.style.Theme_RetroHaven,
            Color.BLACK, Color.parseColor("#15122A"), Color.WHITE, Color.parseColor("#A09DB8"),
            Color.parseColor("#F08A3C"), Color.parseColor("#F2B84B"), Color.parseColor("#FF8A80"),
            intArrayOf(Color.parseColor("#E8554E"), Color.parseColor("#F08A3C"), Color.parseColor("#F2B84B"),
                Color.parseColor("#5FB3A3"), Color.parseColor("#3A8F9A")),
            Color.parseColor("#0C0A18"), Color.argb(45, 255, 255, 255), Color.argb(120, 255, 255, 255),
            Color.WHITE, Color.BLACK, Color.argb(150, 0, 0, 0), 1f, 0, Color.TRANSPARENT,
            scan = false, pixel = false, gb = false, light = false, mono = false
        ),
        Palette(
            "arcade", "Retro Arcade", R.style.Theme_RetroHaven_Mono,
            Color.parseColor("#05030F"), Color.parseColor("#0E0A24"), Color.parseColor("#9CFFB0"), Color.parseColor("#4FB070"),
            Color.parseColor("#FFB000"), Color.parseColor("#FFB000"), Color.parseColor("#FF5C5C"),
            intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#FF2BD6"), Color.parseColor("#7CFF00"),
                Color.parseColor("#FFB000"), Color.parseColor("#9D4DFF")),
            Color.parseColor("#02010A"), Color.argb(40, 0, 255, 150), Color.argb(170, 31, 209, 139),
            Color.parseColor("#FFB000"), Color.parseColor("#05030F"), Color.argb(170, 0, 0, 0), 0.12f, 1,
            Color.argb(150, 31, 209, 139),
            scan = true, pixel = true, gb = false, light = false, mono = true
        ),
        Palette(
            "gameboy", "Game Boy", R.style.Theme_RetroHaven_Mono,
            Color.parseColor("#0F380F"), Color.parseColor("#306230"), Color.parseColor("#9BBC0F"), Color.parseColor("#73951A"),
            Color.parseColor("#9BBC0F"), Color.parseColor("#9BBC0F"), Color.parseColor("#D6F04A"),
            intArrayOf(Color.parseColor("#306230"), Color.parseColor("#3A7035"), Color.parseColor("#2B5A2B"),
                Color.parseColor("#40773A"), Color.parseColor("#356A32")),
            Color.parseColor("#0A2A0A"), Color.argb(60, 155, 188, 15), Color.parseColor("#8BAC0F"),
            Color.parseColor("#9BBC0F"), Color.parseColor("#0F380F"), Color.argb(170, 15, 56, 15), 0f, 2,
            Color.parseColor("#8BAC0F"),
            scan = false, pixel = true, gb = true, light = false, mono = true
        ),
        Palette(
            "grey", "Console Grey", R.style.Theme_RetroHaven_Light,
            Color.parseColor("#CFCFD6"), Color.parseColor("#ECECF2"), Color.parseColor("#1E1B2E"), Color.parseColor("#5B5870"),
            Color.parseColor("#5A4B9A"), Color.parseColor("#C0392B"), Color.parseColor("#B3261E"),
            intArrayOf(Color.parseColor("#7A6BC0"), Color.parseColor("#C0504D"), Color.parseColor("#4B8F6E"),
                Color.parseColor("#C98A2B"), Color.parseColor("#4E7FC0")),
            Color.parseColor("#B9B9C6"), Color.argb(30, 30, 27, 46), Color.argb(110, 30, 27, 46),
            Color.parseColor("#5A4B9A"), Color.WHITE, Color.argb(190, 255, 255, 255), 0.6f, 0, Color.TRANSPARENT,
            scan = false, pixel = false, gb = false, light = true, mono = false
        )
    )

    val names: List<String> get() = list.map { it.name }
    private fun prefs(c: Context) = c.getSharedPreferences("retro", Context.MODE_PRIVATE)
    private fun current(c: Context): Palette {
        val id = prefs(c).getString("theme", "neon")
        return list.firstOrNull { it.id == id } ?: list[0]
    }

    fun currentIndex(c: Context): Int = list.indexOf(current(c))
    fun currentName(c: Context): String = current(c).name
    fun set(c: Context, index: Int) {
        prefs(c).edit().putString("theme", list[index.coerceIn(0, list.size - 1)].id).apply()
    }

    /** Vult C met de kleuren van het gekozen thema. */
    fun load(c: Context) {
        val p = current(c)
        C.BG = p.bg; C.CARD = p.card; C.TEXT = p.text; C.MUTED = p.muted; C.ORANGE = p.accent
        C.YELLOW = p.star; C.ERROR = p.error; C.ACCENTS = p.accents; C.BAR = p.bar; C.CHIP = p.chip
        C.OUTLINE = p.outline; C.PLAY_BG = p.playBg; C.PLAY_TEXT = p.playText; C.SCRIM = p.scrim
        C.RADIUS = p.radius; C.STROKE = p.stroke; C.STROKE_COLOR = p.strokeColor
        C.SCAN = p.scan; C.PIXEL = p.pixel; C.GB = p.gb; C.LIGHT = p.light
        C.BODY = if (p.mono) Typeface.MONOSPACE else Typeface.DEFAULT
    }

    /** Aanroepen voor super.onCreate(): kiest de stijl van het thema en laadt de kleuren. */
    fun apply(a: Activity) {
        load(a)
        a.setTheme(current(a).style)
    }

    /** Aanroepen na super.onCreate(): kleuren van statusbalk en navigatiebalk. */
    fun bars(a: Activity, navColor: Int = C.BG) {
        a.window.setBackgroundDrawable(ColorDrawable(C.BG))
        a.window.statusBarColor = C.BG
        a.window.navigationBarColor = navColor
        val ctl = WindowInsetsControllerCompat(a.window, a.window.decorView)
        ctl.isAppearanceLightStatusBars = C.LIGHT
        ctl.isAppearanceLightNavigationBars = C.LIGHT
    }
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun blend(a: Int, b: Int, t: Float): Int {
    val r = (Color.red(a) * t + Color.red(b) * (1 - t)).toInt()
    val g = (Color.green(a) * t + Color.green(b) * (1 - t)).toInt()
    val bl = (Color.blue(a) * t + Color.blue(b) * (1 - t)).toInt()
    return Color.rgb(r, g, bl)
}

/** Vaste kleur per systeem, zodat een systeem altijd dezelfde kleur houdt. */
fun accentFor(slug: String): Int = C.ACCENTS[(slug.hashCode() and 0x7fffffff) % C.ACCENTS.size]

private fun strokePx(): Int = (C.STROKE * Resources.getSystem().displayMetrics.density).toInt()

fun roundBg(color: Int, radiusPx: Float): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusPx * C.RADIUS
        if (C.STROKE > 0) setStroke(strokePx(), C.STROKE_COLOR)
    }

/** Kleurverloop voor de tegels van systemen en collecties. */
fun tileBg(accent: Int, radiusPx: Float): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(blend(accent, C.CARD, 0.42f), C.CARD)).apply {
        cornerRadius = radiusPx * C.RADIUS
        if (C.STROKE > 0) setStroke(strokePx(), C.STROKE_COLOR)
    }

fun View.roundClip(radiusPx: Float) {
    val r = radiusPx * C.RADIUS
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, r)
        }
    }
    clipToOutline = true
}

/** Kop-tekst: pixel-lettertype in de retro-thema's, anders gewoon vet. sizeSp is de grootte in het normale thema. */
fun TextView.heading(sizeSp: Float) {
    if (C.PIXEL) {
        val face = ResourcesCompat.getFont(context, R.font.press_start_2p)
        if (face != null) typeface = face
        textSize = sizeSp * 0.58f
    } else {
        setTypeface(C.BODY, Typeface.BOLD)
        textSize = sizeSp
    }
}

/** Lijntjes over een plaatje, zoals een oude beeldbuis (alleen in Retro Arcade). */
private class ScanlineDrawable(private val step: Float, private val lineH: Float) : Drawable() {
    private val paint = Paint().apply { color = Color.argb(80, 0, 0, 0) }
    override fun draw(canvas: Canvas) {
        var y = bounds.top.toFloat()
        while (y < bounds.bottom) {
            canvas.drawRect(bounds.left.toFloat(), y, bounds.right.toFloat(), y + lineH, paint)
            y += step
        }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Past de retro-effecten van het thema toe op een hoes: lijntjes (Arcade) of groene tint (Game Boy). */
fun View.coverEffects() {
    foreground = if (C.SCAN) ScanlineDrawable(3f * resources.displayMetrics.density, 1f * resources.displayMetrics.density) else null
    if (this is ImageView) {
        if (C.GB) {
            val lr = 0.299f; val lg = 0.587f; val lb = 0.114f
            fun row(k: Float, off: Float) = floatArrayOf(k * lr, k * lg, k * lb, 0f, off)
            colorFilter = ColorMatrixColorFilter(
                ColorMatrix(floatArrayOf(*row(0.549f, 15f), *row(0.518f, 56f), *row(0f, 15f), 0f, 0f, 0f, 1f, 0f))
            )
        } else {
            clearColorFilter()
        }
    }
}
