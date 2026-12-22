package nl.ourhaven.retrohaven

import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import android.view.WindowManager
import android.view.Window
import android.app.Activity
import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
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
    var ON_CARD = Color.WHITE                       // tekst op kaarten en tegels
    var ON_CARD_MUTED = Color.parseColor("#A09DB8")
    var FANTASY = false
    var FRAME = false                               // gouden lijst om hoesjes en tegels
    var PICTURES = false                            // systemen als schermvullende platen
}

private class Palette(
    val id: String, val name: String, val style: Int,
    val bg: Int, val card: Int, val text: Int, val muted: Int, val accent: Int, val star: Int, val error: Int,
    val accents: IntArray, val bar: Int, val chip: Int, val outline: Int, val playBg: Int, val playText: Int,
    val scrim: Int, val radius: Float, val stroke: Int, val strokeColor: Int,
    val scan: Boolean, val pixel: Boolean, val gb: Boolean, val light: Boolean, val mono: Boolean,
    val onCard: Int = text, val onCardMuted: Int = muted, val fantasy: Boolean = false, val serif: Boolean = false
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
        ),
        Palette(
            "fantasy", "Fantasy Adventure", R.style.Theme_RetroHaven_Serif,
            Color.parseColor("#0A1A12"), Color.parseColor("#E6D5A8"), Color.parseColor("#F1E6C8"), Color.parseColor("#A9B79A"),
            Color.parseColor("#D4A84B"), Color.parseColor("#E5484D"), Color.parseColor("#FF8A70"),
            intArrayOf(Color.parseColor("#4F8A4B"), Color.parseColor("#C98A3B"), Color.parseColor("#3D7FA0"),
                Color.parseColor("#8A7A6A"), Color.parseColor("#B5493A")),
            Color.parseColor("#07120C"), Color.argb(45, 230, 213, 168), Color.argb(170, 212, 168, 75),
            Color.parseColor("#D4A84B"), Color.parseColor("#1B1206"), Color.argb(175, 5, 15, 10), 0.5f, 2,
            Color.argb(230, 201, 154, 60),
            scan = false, pixel = false, gb = false, light = false, mono = false,
            onCard = Color.parseColor("#3B2A14"), onCardMuted = Color.parseColor("#6B5632"), fantasy = true, serif = true
        ),
        Palette(
            "pictures", "Console Pictures", R.style.Theme_RetroHaven,
            Color.parseColor("#101014"), Color.parseColor("#1D1D24"), Color.WHITE, Color.parseColor("#A6A6B2"),
            Color.parseColor("#FFFFFF"), Color.parseColor("#F2B84B"), Color.parseColor("#FF8A80"),
            intArrayOf(Color.parseColor("#C6403F"), Color.parseColor("#1F6FC0"), Color.parseColor("#D97B2B"),
                Color.parseColor("#2F9A6A"), Color.parseColor("#5A5FB8")),
            Color.parseColor("#08080B"), Color.argb(45, 255, 255, 255), Color.argb(120, 255, 255, 255),
            Color.WHITE, Color.BLACK, Color.argb(150, 0, 0, 0), 1f, 0, Color.TRANSPARENT,
            scan = false, pixel = false, gb = false, light = false, mono = false
        )
    )

    /** Material You: kleuren uit het behang (Android 12 en nieuwer). */
    private fun dynamic(c: Context): Palette {
        fun col(id: Int) = c.getColor(id)
        return Palette(
            "you", "Material You", R.style.Theme_RetroHaven,
            col(android.R.color.system_neutral1_900), col(android.R.color.system_neutral2_800),
            col(android.R.color.system_neutral1_50), col(android.R.color.system_neutral2_300),
            col(android.R.color.system_accent1_200), col(android.R.color.system_accent3_200), Color.parseColor("#F2B8B5"),
            intArrayOf(
                col(android.R.color.system_accent1_300), col(android.R.color.system_accent2_300),
                col(android.R.color.system_accent3_300), col(android.R.color.system_accent1_500),
                col(android.R.color.system_accent3_500)
            ),
            col(android.R.color.system_neutral1_800), Color.argb(45, 255, 255, 255), Color.argb(120, 255, 255, 255),
            col(android.R.color.system_accent1_100), col(android.R.color.system_accent1_900),
            Color.argb(150, 0, 0, 0), 1.2f, 0, Color.TRANSPARENT,
            scan = false, pixel = false, gb = false, light = false, mono = false
        )
    }

    private fun all(c: Context): List<Palette> = if (Build.VERSION.SDK_INT >= 31) list + dynamic(c) else list

    fun names(c: Context): List<String> = all(c).map { it.name }
    private fun prefs(c: Context) = c.getSharedPreferences("retro", Context.MODE_PRIVATE)
    private fun current(c: Context): Palette {
        val id = prefs(c).getString("theme", "pictures")
        val l = all(c)
        return l.firstOrNull { it.id == id } ?: l[0]
    }

    fun currentIndex(c: Context): Int {
        val id = current(c).id
        return all(c).indexOfFirst { it.id == id }.coerceAtLeast(0)
    }
    fun currentName(c: Context): String = current(c).name
    fun set(c: Context, index: Int) {
        val l = all(c)
        prefs(c).edit().putString("theme", l[index.coerceIn(0, l.size - 1)].id).apply()
    }

    /** Vult C met de kleuren van het gekozen thema. */
    fun load(c: Context) {
        Img.placeholder = { ShimmerDrawable() }
        val p = current(c)
        C.BG = p.bg; C.CARD = p.card; C.TEXT = p.text; C.MUTED = p.muted; C.ORANGE = p.accent
        C.YELLOW = p.star; C.ERROR = p.error; C.ACCENTS = p.accents; C.BAR = p.bar; C.CHIP = p.chip
        C.OUTLINE = p.outline; C.PLAY_BG = p.playBg; C.PLAY_TEXT = p.playText; C.SCRIM = p.scrim
        C.RADIUS = p.radius; C.STROKE = p.stroke; C.STROKE_COLOR = p.strokeColor
        C.SCAN = p.scan; C.PIXEL = p.pixel; C.GB = p.gb; C.LIGHT = p.light
        C.BODY = if (p.mono) Typeface.MONOSPACE else if (p.serif) Typeface.SERIF else Typeface.DEFAULT
        C.ON_CARD = p.onCard; C.ON_CARD_MUTED = p.onCardMuted; C.FANTASY = p.fantasy; C.FRAME = p.fantasy
        C.PICTURES = p.id == "pictures"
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
        hideStatus(a.window)
        // Het beeld mag tot in de cameraopening doorlopen; de inhoud zelf blijft eronder.
        if (Build.VERSION.SDK_INT >= 28) {
            a.window.attributes = a.window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        a.findViewById<View>(android.R.id.content)?.let { content ->
            ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
                val c = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
                v.setPadding(c.left, c.top, c.right, 0)
                insets
            }
        }
    }

    /** Verbergt de statusbalk en de veegbalk onderin; met een veeg vanaf de rand komen ze even terug. */
    fun hideStatus(window: Window) {
        val ctl = WindowInsetsControllerCompat(window, window.decorView)
        ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctl.hide(WindowInsetsCompat.Type.systemBars())
    }
}


fun blend(a: Int, b: Int, t: Float): Int {
    val r = (Color.red(a) * t + Color.red(b) * (1 - t)).toInt()
    val g = (Color.green(a) * t + Color.green(b) * (1 - t)).toInt()
    val bl = (Color.blue(a) * t + Color.blue(b) * (1 - t)).toInt()
    return Color.rgb(r, g, bl)
}

/**
 * Kleurt de strook naast de camera. Die hoort bij het venster zelf en niet bij de inhoud,
 * dus alleen de inhoud kleuren is niet genoeg.
 */
fun Activity.paintEdge(color: Int) {
    window.setBackgroundDrawable(ColorDrawable(color))
    window.statusBarColor = color
    findViewById<View>(android.R.id.content)?.setBackgroundColor(color)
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
    GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(blend(accent, C.CARD, if (C.FANTASY) 0.30f else 0.42f), C.CARD)).apply {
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
    if (C.FANTASY) {
        val face = ResourcesCompat.getFont(context, R.font.cinzel_decorative)
        typeface = face ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
        textSize = sizeSp * 0.92f
    } else if (C.PIXEL) {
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
fun View.coverEffects(frame: Boolean = true) {
    val d = resources.displayMetrics.density
    foreground = when {
        C.FRAME && frame -> GoldFrame(d, 12f, false)
        C.SCAN -> ScanlineDrawable(3f * d, 1f * d)
        else -> null
    }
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

/** Gouden lijst (met kleine ruitjes in de hoeken voor grote tegels) voor het thema Fantasy Adventure. */
private class GoldFrame(private val d: Float, private val radiusDp: Float, private val ornaments: Boolean) : Drawable() {
    private val gold = Color.parseColor("#D4A84B")
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = gold
        strokeWidth = 2.5f * d
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = gold
    }

    override fun draw(canvas: Canvas) {
        val inset = 1.5f * d
        val r = RectF(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
        val rad = radiusDp * d * C.RADIUS
        canvas.drawRoundRect(r, rad, rad, stroke)
        if (ornaments) {
            val off = 11f * d
            val s = 4.5f * d
            val xs = floatArrayOf(r.left + off, r.right - off)
            val ys = floatArrayOf(r.top + off, r.bottom - off)
            for (x in xs) for (y in ys) {
                val path = Path()
                path.moveTo(x, y - s); path.lineTo(x + s, y); path.lineTo(x, y + s); path.lineTo(x - s, y); path.close()
                canvas.drawPath(path, fill)
            }
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Randje met hoekversieringen voor tegels van systemen en collecties (alleen in Fantasy Adventure). */
fun View.tileEffects() {
    foreground = if (C.FRAME) GoldFrame(resources.displayMetrics.density, 18f, true) else null
}

/** Teksten die per thema anders klinken. */
object T {
    private val f get() = C.FANTASY
    fun play() = if (f) "⚔️  Begin Quest" else "▶  Play"
    fun load() = if (f) "📜  Resume Journey" else "💾  Load state"
    fun tabSystems() = if (f) "Realms" else "Systems"
    fun tabFavorites() = if (f) "Quest log" else "Favorites"
    fun tabCollections() = if (f) "Tomes" else "Collections"
    fun tabSearch() = if (f) "Seek" else "Search"
    fun favorites() = if (f) "Quest log" else "Favorites"
    fun collections() = if (f) "Tomes" else "Collections"
    fun search() = if (f) "Seek" else "Search"
    fun unit() = if (f) "quests" else "games"
    fun continueLabel() = if (f) "Continue your quest" else "Continue playing"
    fun dice() = if (f) "🧰" else "🎲"
    fun surpriseTitle() = if (f) "🧰  Treasure chest" else "🎲  Surprise me"
    fun surpriseText(name: String) = if (f) "You found: $name" else name
    fun another() = if (f) "Open another" else "Another"
    fun starOn() = if (f) "♥" else "★"
    fun starOff() = if (f) "♡" else "☆"
    fun noFavorites() =
        if (f) "♡  Your quest log is empty. Tap the heart on a game." else "☆  No favorites yet. Tap the star on a game."
    fun loading() = if (f) "Entering the adventure..." else "Loading game..."
}

/** Grijs blokje met een zacht glanzend streepje, tot een hoesje of plaatje is binnengekomen. */
class ShimmerDrawable : Drawable(), LoadingDrawable {
    private val base = Paint().apply { color = blend(C.TEXT, C.CARD, 0.09f) }
    private val hi = Paint()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        if (w <= 0f) return
        canvas.drawRect(b, base)
        val t = (SystemClock.uptimeMillis() % 1400L) / 1400f
        val x = b.left + (t * 2f - 0.5f) * w
        val clear = Color.argb(0, 255, 255, 255)
        val peak = Color.argb(if (C.LIGHT) 90 else 40, 255, 255, 255)
        hi.shader = LinearGradient(x, 0f, x + w * 0.6f, 0f, intArrayOf(clear, peak, clear), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(b, hi)
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/** Heel fijn stippenpatroon over een tegel. */
class DotsDrawable(private val d: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (C.LIGHT) Color.argb(22, 0, 0, 0) else Color.argb(24, 255, 255, 255)
    }

    override fun draw(canvas: Canvas) {
        val step = 12f * d
        var row = 0
        var y = bounds.top + 9f * d
        while (y < bounds.bottom - 8f * d) {
            var x = bounds.left + 9f * d + (if (row % 2 == 0) 0f else step / 2f)
            while (x < bounds.right - 8f * d) {
                canvas.drawCircle(x, y, 1.1f * d, paint)
                x += step
            }
            y += step
            row++
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Het ding krimpt een beetje als je erop drukt en veert terug. */
@android.annotation.SuppressLint("ClickableViewAccessibility")
fun View.pressScale(amount: Float = 0.95f) {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(amount).scaleY(amount).setDuration(90).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
        }
        false
    }
}
