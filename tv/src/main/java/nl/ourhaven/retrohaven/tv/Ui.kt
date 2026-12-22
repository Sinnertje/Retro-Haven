package nl.ourhaven.retrohaven.tv

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Img
import nl.ourhaven.retrohaven.Local
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.dp

/** Dezelfde kleuren als het Neon-thema van de telefoon-app. */
object Tv {
    val BG = Color.BLACK
    val PANEL = Color.parseColor("#0C0A18")
    val CARD = Color.parseColor("#15122A")
    val BUTTON = Color.argb(45, 255, 255, 255)
    val ACCENT = Color.parseColor("#F08A3C")
    val STAR = Color.parseColor("#F2B84B")
    val TEXT = Color.WHITE
    val MUTED = Color.parseColor("#A09DB8")
    /** Vaste kleur per systeem, dezelfde als op de telefoon. */
    private val ACCENTS = intArrayOf(
        Color.parseColor("#E8554E"), Color.parseColor("#F08A3C"), Color.parseColor("#F2B84B"),
        Color.parseColor("#5FB3A3"), Color.parseColor("#3A8F9A")
    )

    fun accentFor(slug: String): Int = ACCENTS[(slug.hashCode() and 0x7fffffff) % ACCENTS.size]
}

/** Fijn stippenpatroon over een systeemtegel. */
class Dots(private val d: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(24, 255, 255, 255) }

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

fun Context.box(color: Int, radius: Int = 8) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

/** Maakt een view kiesbaar met controller of afstandsbediening: witte rand en iets groter. */
fun View.tvFocus(zoom: Float = 1.06f, radius: Int = 8) {
    isFocusable = true
    isClickable = true
    val ring = GradientDrawable().apply {
        setStroke(context.dp(3), Color.WHITE)
        cornerRadius = context.dp(radius).toFloat()
    }
    foreground = StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_focused), ring) }
    setOnFocusChangeListener { v, has ->
        v.animate().scaleX(if (has) zoom else 1f).scaleY(if (has) zoom else 1f).setDuration(100).start()
    }
}

fun Context.label(text: String, size: Float, color: Int = Tv.TEXT, bold: Boolean = false) = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(color)
    if (bold) typeface = Typeface.DEFAULT_BOLD
}

fun Context.button(text: String, primary: Boolean = false, action: () -> Unit) = TextView(this).apply {
    this.text = text
    textSize = 15f
    typeface = Typeface.DEFAULT_BOLD
    gravity = Gravity.CENTER
    setTextColor(if (primary) Color.BLACK else Tv.TEXT)
    background = box(if (primary) Color.WHITE else Tv.BUTTON)
    setPadding(dp(18), dp(9), dp(18), dp(9))
    tvFocus()
    setOnClickListener { action() }
}

/** Ruimte tussen knoppen en tegels. */
fun View.margins(l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0, w: Int = ViewGroup.LayoutParams.WRAP_CONTENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT) = apply {
    layoutParams = LinearLayout.LayoutParams(w, h).apply { setMargins(context.dp(l), context.dp(t), context.dp(r), context.dp(b)) }
}

fun Context.openGame(g: Game) {
    startActivity(
        Intent(this, DetailActivity::class.java)
            .putExtra("romId", g.id).putExtra("name", g.name)
            .putExtra("cover", g.coverUrl).putExtra("pid", g.platformId)
    )
}

/** De Y-knop zet een game aan of uit de favorieten. */
fun View.favoriteOnY(game: () -> Game?, after: () -> Unit = {}) {
    setOnKeyListener { _, code, e ->
        val g = game()
        if (code != KeyEvent.KEYCODE_BUTTON_Y || g == null) return@setOnKeyListener false
        if (e.action == KeyEvent.ACTION_UP) {
            val on = Local.toggleFavorite(context, g)
            Toast.makeText(context, if (on) "Added to favorites" else "Removed from favorites", Toast.LENGTH_SHORT).show()
            after()
        }
        true
    }
}

/** Een hoesje met de naam eronder. */
class Tile(c: Context, width: Int, height: Int, names: Boolean = true) : LinearLayout(c) {
    private val image = ImageView(c)
    private val title = c.label("", 12f, Tv.MUTED)
    private val console = c.label("", 10f, Tv.ACCENT)

    init {
        orientation = VERTICAL
        val frame = FrameLayout(c).apply {
            background = c.box(Tv.CARD)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, c.dp(8).toFloat())
                }
            }
            clipToOutline = true
        }
        image.scaleType = ImageView.ScaleType.CENTER_CROP
        frame.addView(image, FrameLayout.LayoutParams(-1, -1))
        addView(frame, LayoutParams(width, height))
        title.maxLines = 1
        title.setPadding(c.dp(5), 0, c.dp(5), c.dp(3))
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        addView(title, LayoutParams(width, -2).apply { topMargin = c.dp(4) })
        if (!names) title.visibility = View.GONE
        console.maxLines = 1
        console.ellipsize = android.text.TextUtils.TruncateAt.END
        console.setPadding(c.dp(5), 0, c.dp(5), c.dp(3))
        console.visibility = View.GONE
        addView(console, LayoutParams(width, -2))
        tvFocus(1.08f)
    }

    var game: Game? = null
        private set

    /** system is de naam van de console; leeg verbergt de regel. */
    fun bind(g: Game, system: String = "") {
        game = g
        title.text = g.name
        console.text = system
        console.visibility = if (system.isEmpty()) View.GONE else View.VISIBLE
        Img.load(image, g.coverUrl, Store.base(context), Store.token(context))
    }
}
