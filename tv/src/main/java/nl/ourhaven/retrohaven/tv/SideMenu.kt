package nl.ourhaven.retrohaven.tv

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import nl.ourhaven.retrohaven.Img
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.dp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Getekende icoontjes voor de menu's, op een vak van 32 bij 32. */
class MenuIcon(private val kind: String) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var color = Color.WHITE
        set(value) { field = value; invalidateSelf() }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val s = min(b.width(), b.height()) / 32f
        canvas.save()
        canvas.translate(b.exactCenterX(), b.exactCenterY())
        canvas.scale(s, s)
        paint.color = color
        paint.strokeWidth = 3f
        paint.style = Paint.Style.STROKE
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = canvas.drawLine(x1, y1, x2, y2, paint)
        fun box(l: Float, t: Float, r: Float, bottom: Float, round: Float = 0f) =
            canvas.drawRoundRect(RectF(l, t, r, bottom), round, round, paint)
        fun shape(vararg v: Float) {
            val path = Path().apply {
                moveTo(v[0], v[1])
                for (i in 2 until v.size step 2) lineTo(v[i], v[i + 1])
                close()
            }
            paint.style = Paint.Style.FILL
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE
        }
        when (kind) {
            "play" -> shape(-8f, -12f, 12f, 0f, -8f, 12f)
            "save" -> { box(-12f, -12f, 12f, 12f); box(-6f, -12f, 6f, -5f); box(-7f, 2f, 7f, 12f) }
            "load" -> { line(0f, -13f, 0f, 3f); shape(-8f, 0f, 8f, 0f, 0f, 9f); line(-12f, 13f, 12f, 13f) }
            "ff" -> { shape(-13f, -10f, 0f, 0f, -13f, 10f); shape(1f, -10f, 14f, 0f, 1f, 10f) }
            "restart" -> { canvas.drawArc(RectF(-11f, -11f, 11f, 11f), -40f, 310f, false, paint); shape(-2f, -17f, 9f, -11f, -2f, -5f) }
            "pad" -> { box(-15f, -9f, 15f, 9f, 9f); line(-10f, 0f, -3f, 0f); line(-6.5f, -3.5f, -6.5f, 3.5f); canvas.drawCircle(8f, 0f, 1.5f, paint) }
            "star", "nostar" -> {
                val path = Path()
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) 14f else 6f
                    val a = i * Math.PI / 5
                    val x = (r * sin(a)).toFloat()
                    val y = (-r * cos(a)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                if (kind == "star") paint.style = Paint.Style.FILL else paint.strokeWidth = 2f
                canvas.drawPath(path, paint)
            }
            "sharp" -> { box(-12f, -12f, 12f, 12f); shape(-12f, -12f, 0f, -12f, 0f, 0f, -12f, 0f); shape(0f, 0f, 12f, 0f, 12f, 12f, 0f, 12f) }
            "palette" -> {
                canvas.drawCircle(0f, 0f, 12f, paint)
                paint.style = Paint.Style.FILL
                canvas.drawCircle(-5f, -3f, 2.5f, paint); canvas.drawCircle(3f, -6f, 2.5f, paint); canvas.drawCircle(5f, 4f, 2.5f, paint)
            }
            "gear" -> {
                canvas.drawCircle(0f, 0f, 8f, paint)
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4
                    line((8 * cos(a)).toFloat(), (8 * sin(a)).toFloat(), (13 * cos(a)).toFloat(), (13 * sin(a)).toFloat())
                }
            }
            "screen" -> { box(-14f, -11f, 14f, 7f, 2f); line(-6f, 13f, 6f, 13f) }
            "quit" -> { line(-10f, -10f, 10f, 10f); line(-10f, 10f, 10f, -10f) }
            "moon" -> {
                val moon = Path().apply { addCircle(0f, 0f, 12f, Path.Direction.CW) }
                moon.op(Path().apply { addCircle(7f, -5f, 10f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
                paint.style = Paint.Style.FILL
                canvas.drawPath(moon, paint)
            }
            "grid" -> { box(-12f, -12f, -2f, -2f); box(2f, -12f, 12f, -2f); box(-12f, 2f, -2f, 12f); box(2f, 2f, 12f, 12f) }
            "info" -> { canvas.drawCircle(0f, 0f, 12f, paint); line(0f, -1f, 0f, 7f); line(0f, -7f, 0f, -4f) }
            "trash" -> { line(-11f, -8f, 11f, -8f); line(-4f, -12f, 4f, -12f); box(-8f, -8f, 8f, 12f, 2f) }
            "check" -> { line(-10f, 1f, -3f, 8f); line(-3f, 8f, 11f, -7f) }
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Een regel in een menu: icoon, naam en rechts de huidige keuze. Gekozen wordt hij wit. */
class MenuRow(c: Context, icon: String?, text: String, action: () -> Unit) : LinearLayout(c) {
    private val image = ImageView(c)
    private var drawing = MenuIcon(icon ?: "")
    private val title = c.label(text, 14f, Tv.TEXT, true)
    private val side = c.label("", 12f, Tv.STAR)

    var value: String
        get() = side.text.toString()
        set(v) { side.text = v }

    var icon: String = icon ?: ""
        set(v) {
            field = v
            drawing = MenuIcon(v)
            image.setImageDrawable(drawing)
            paint(isFocused)
        }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = c.dp(40)
        setPadding(c.dp(12), c.dp(4), c.dp(12), c.dp(4))
        if (icon != null) {
            image.setImageDrawable(drawing)
            addView(image, LayoutParams(c.dp(22), c.dp(22)).apply { marginEnd = c.dp(12) })
        }
        title.maxLines = 2
        title.ellipsize = TextUtils.TruncateAt.END
        addView(title, LayoutParams(0, -2, 1f))
        side.maxLines = 1
        addView(side, LayoutParams(-2, -2).apply { marginStart = c.dp(8) })
        isFocusable = true
        isClickable = true
        setOnClickListener { action() }
        setOnFocusChangeListener { _, has -> paint(has) }
        layoutParams = LayoutParams(-1, -2).apply { topMargin = c.dp(2) }
        paint(false)
    }

    /** Een plaatje in plaats van het icoon, bijvoorbeeld van een save state. */
    fun picture(url: String) {
        image.layoutParams = LayoutParams(context.dp(80), context.dp(48)).apply { marginEnd = context.dp(12) }
        image.scaleType = ImageView.ScaleType.CENTER_CROP
        Img.load(image, url, Store.base(context), Store.token(context))
    }

    private fun paint(on: Boolean) {
        background = if (on) context.box(Color.WHITE, 10) else null
        setPadding(context.dp(12), context.dp(4), context.dp(12), context.dp(4))
        title.setTextColor(if (on) Color.BLACK else Tv.TEXT)
        side.setTextColor(if (on) Color.BLACK else Tv.STAR)
        drawing.color = if (on) Color.BLACK else Tv.TEXT
    }
}

/** Het donkere paneel van alle menu's. */
fun Context.menuPanel(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = box(Color.argb(242, 20, 19, 30), 16)
    setPadding(dp(10), dp(14), dp(10), dp(10))
}

fun LinearLayout.menuTitle(text: String, sub: String = "") {
    addView(context.label(text, 20f, Tv.TEXT, true).margins(l = 12, b = if (sub.isEmpty()) 8 else 2))
    if (sub.isNotEmpty()) {
        val s = context.label(sub, 12f, Tv.MUTED).margins(l = 12, b = 8, r = 12) as TextView
        s.maxLines = 1
        s.ellipsize = TextUtils.TruncateAt.END
        addView(s)
    }
}

fun LinearLayout.menuLine() {
    addView(View(context).apply { setBackgroundColor(Color.argb(60, 255, 255, 255)) },
        LinearLayout.LayoutParams(-1, context.dp(1)).apply { setMargins(context.dp(12), context.dp(3), context.dp(12), context.dp(2)) })
}

/** Een menu dat rechts in beeld schuift, in plaats van een los venster in het midden. */
class SideMenu(a: Activity, title: String, sub: String = "") {
    private val dialog = Dialog(a)
    private val panel = a.menuPanel()
    private val rows = ArrayList<MenuRow>()
    private val c: Context = a
    var onClose: (() -> Unit)? = null

    init {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        panel.menuTitle(title, sub)
    }

    fun row(icon: String?, text: String, value: String = "", action: (MenuRow) -> Unit): MenuRow {
        lateinit var row: MenuRow
        row = MenuRow(c, icon, text) { action(row) }
        row.value = value
        panel.addView(row)
        rows.add(row)
        return row
    }

    /** Gewone uitleg, niet te kiezen. */
    fun info(text: String) {
        panel.addView(c.label(text, 12f, Tv.MUTED).margins(l = 12, r = 12, b = 8, w = -1))
    }

    fun line() = panel.menuLine()

    fun dismiss() = dialog.dismiss()

    fun show(focus: Int = 0) {
        val scroll = ScrollView(c).apply {
            isFocusable = false
            isFillViewport = true
            addView(panel)
        }
        val holder = android.widget.FrameLayout(c).apply {
            setPadding(c.dp(8), c.dp(8), c.dp(8), c.dp(8))
            addView(scroll, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        dialog.setContentView(holder)
        dialog.setOnDismissListener { onClose?.invoke() }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            decorView.setPadding(0, 0, 0, 0)
            setGravity(Gravity.END)
            setDimAmount(0.5f)
        }
        dialog.show()
        dialog.window?.setLayout(c.dp(330), ViewGroup.LayoutParams.MATCH_PARENT)
        rows.getOrNull(focus.coerceAtLeast(0))?.requestFocus()
    }
}
