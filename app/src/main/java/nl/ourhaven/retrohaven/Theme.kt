package nl.ourhaven.retrohaven

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewOutlineProvider

/** Kleuren van de app: zwart (AMOLED) met de kleuren van het logo. */
object C {
    val BG = Color.BLACK
    val CARD = Color.parseColor("#15122A")
    val TEXT = Color.WHITE
    val MUTED = Color.parseColor("#A09DB8")
    val ORANGE = Color.parseColor("#F08A3C")
    val YELLOW = Color.parseColor("#F2B84B")
    val ERROR = Color.parseColor("#FF8A80")
    val ACCENTS = intArrayOf(
        Color.parseColor("#E8554E"), // rood
        Color.parseColor("#F08A3C"), // oranje
        Color.parseColor("#F2B84B"), // geel
        Color.parseColor("#5FB3A3"), // groen-blauw
        Color.parseColor("#3A8F9A")  // blauw-groen
    )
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

fun roundBg(color: Int, radiusPx: Float): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusPx
    }

fun View.roundClip(radiusPx: Float) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
        }
    }
    clipToOutline = true
}
