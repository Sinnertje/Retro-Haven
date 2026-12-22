package nl.ourhaven.retrohaven.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import nl.ourhaven.retrohaven.Api
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Img
import nl.ourhaven.retrohaven.Store
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Zoekt een keer per game de eerste screenshot op. */
object Shots {
    private val known = ConcurrentHashMap<Int, String>()
    private val io = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    fun get(c: Context, id: Int, done: (String?) -> Unit) {
        known[id]?.let { done(it.ifEmpty { null }); return }
        val base = Store.base(c)
        val token = Store.token(c) ?: return done(null)
        io.execute {
            val url = try {
                Api.gameInfo(base, token, id).screenshots.firstOrNull() ?: ""
            } catch (e: Exception) {
                null
            }
            if (url != null) known[id] = url
            main.post { done(url?.ifEmpty { null }) }
        }
    }
}

/**
 * Achtergrond in de sfeer van de gekozen game. Zonder sharp wordt het plaatje wazig en donker,
 * met sharp blijft het scherp en is alleen de linkerkant donker (gamepagina).
 */
class Backdrop(c: Context, private val sharp: Boolean = false) : FrameLayout(c) {
    private val image = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val main = Handler(Looper.getMainLooper())
    private var current = -1
    private var pending: Runnable? = null
    private val shade = View(c)
    private var tinted = false

    init {
        setBackgroundColor(Tv.BG)
        addView(image, LayoutParams(-1, -1))
        val rgb = Tv.BG and 0x00FFFFFF
        shade.background = if (sharp) GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(rgb or (0xF5 shl 24), rgb or (0xD8 shl 24), rgb or (0x80 shl 24))
        ) else GradientDrawable().apply { setColor(rgb or (0xC4 shl 24)) }
        addView(shade, LayoutParams(-1, -1))
    }

    fun picture(on: Boolean) {
        image.visibility = if (on && !tinted) View.VISIBLE else View.INVISIBLE
    }

    /** Een effen kleur in plaats van het plaatje, naar onderen iets donkerder. */
    fun tint(color: Int) {
        tinted = true
        fun dim(f: Float) = Color.rgb((Color.red(color) * f).toInt(), (Color.green(color) * f).toInt(), (Color.blue(color) * f).toInt())
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(dim(0.85f), dim(0.5f)))
        image.visibility = View.INVISIBLE
        shade.visibility = View.GONE
    }

    fun show(g: Game) {
        if (g.id == current) return
        current = g.id
        pending?.let { main.removeCallbacks(it) }
        // Even wachten: bij snel doorbladeren niet voor elke hoes iets ophalen.
        val next = Runnable {
            Shots.get(context, g.id) { shot ->
                val token = Store.token(context)
                Img.bitmap(shot ?: g.coverUrl, Store.base(context), token) { bmp ->
                    if (bmp == null || current != g.id) return@bitmap
                    val w = 96
                    val soft = !sharp || shot == null
                    image.setImageBitmap(if (soft) Bitmap.createScaledBitmap(bmp, w, (w * bmp.height / bmp.width).coerceAtLeast(1), true) else bmp)
                    image.alpha = 0f
                    image.animate().alpha(1f).setDuration(350).start()
                }
            }
        }
        pending = next
        main.postDelayed(next, 300)
    }
}
