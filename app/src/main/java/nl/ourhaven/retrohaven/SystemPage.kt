package nl.ourhaven.retrohaven

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Rect
import android.graphics.Paint
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/**
 * Eén systeem als schermvullende plaat (thema "Console Pictures").
 * De platen staan op de eigen server, ze zitten niet in de app:
 * resources/system-art/phone/<systeem>.jpg (rechtop) en resources/system-art/<systeem>.jpg (breed scherm).
 * Ontbreekt een plaat, dan staan het logo en de naam in beeld.
 */
class SystemPage(context: Context) : FrameLayout(context) {
    private val icon = ImageView(context)
    private val name = TextView(context)
    private val picture = ImageView(context)
    private val count = TextView(context)
    private var platform: Platform? = null
    private var base = ""
    private var token: String? = null
    private var wanted = ""
    /** De achtergrondkleur van deze plaat. */
    var color = Color.BLACK
    /** Kleur van de bovenste en onderste rand van de plaat, voor de stroken bij de camera en de veegbalk. */
    var topColor = Color.BLACK
    var bottomColor = Color.BLACK
        private set
    var onColor: (() -> Unit)? = null
    private var art: Bitmap? = null
    private var slice: Bitmap? = null
    private var lower: Bitmap? = null

    /**
     * De bovenste beeldlijn van de plaat, precies zoals die op het scherm staat. Uitgerekt over de strook
     * bij de camera loopt de plaat daar naadloos door, ook als de kleur van links naar rechts verschilt.
     */
    fun topSlice(): Bitmap? = slice ?: edgeLine(false)?.also { slice = it }

    /** Hetzelfde voor de onderste beeldlijn, voor de overgang naar Continue playing. */
    fun bottomSlice(): Bitmap? = lower ?: edgeLine(true)?.also { lower = it }

    private fun edgeLine(bottom: Boolean): Bitmap? {
        val bmp = art ?: return null
        if (width == 0 || height == 0) return null
        if (picture.scaleType == ImageView.ScaleType.CENTER_CROP) {
            val scale = maxOf(width.toFloat() / bmp.width, height.toFloat() / bmp.height)
            val w = (width / scale).toInt().coerceIn(1, bmp.width)
            val x = (bmp.width - w) / 2
            val top = (bmp.height - height / scale) / 2f
            val y = (if (bottom) top + height / scale - 1 else top).toInt().coerceIn(0, bmp.height - 1)
            return Bitmap.createBitmap(bmp, x, y, w, 1)
        }
        // Past de plaat niet precies: de lijn net zo opbouwen als [dispatchDraw] het scherm vult.
        val (scale, left, top) = place(bmp)
        val y = (((if (bottom) height - 1f else 0f) - top) / scale).toInt().coerceIn(1, bmp.height - 2)
        val small = 0.25f
        val line = Bitmap.createBitmap((width * small).toInt().coerceAtLeast(1), 1, Bitmap.Config.ARGB_8888)
        val cv = Canvas(line)
        val l = left * small
        val r = (left + bmp.width * scale) * small
        fun part(x: Int, w: Int, a: Float, b: Float) {
            from.set(x, y, x + w, y + 1)
            to.set(a, 0f, b, 1f)
            cv.drawBitmap(bmp, from, to, edgePaint)
        }
        if (l > 0f) {
            part(1, 1, 0f, l + 1f)
            part(bmp.width - 2, 1, r - 1f, line.width.toFloat())
        }
        part(0, bmp.width, l, r)
        return line
    }

    /**
     * Schaal en linkerbovenhoek van de plaat als hij niet bijgesneden wordt. Op een breed staand scherm
     * (Fold) wordt hij vergroot: boven en onder in de plaat zit lege ruimte, die mag van het scherm vallen.
     * Het stuk met het apparaat en de tekst (ongeveer 15% tot 93% van de hoogte) komt tussen titel en teller.
     */
    private fun place(bmp: Bitmap): Triple<Float, Float, Float> {
        val zoomed = picture.scaleType == ImageView.ScaleType.MATRIX
        val scale: Float
        val top: Float
        if (zoomed) {
            val from = context.dp(64).toFloat()
            val until = height - context.dp(120).toFloat()
            scale = minOf((until - from) / (bmp.height * 0.78f), width / (bmp.width * 0.9f))
            top = (from + until) / 2f - bmp.height * scale * 0.54f
        } else {
            scale = minOf(width.toFloat() / bmp.width, height.toFloat() / bmp.height)
            top = (height - bmp.height * scale) / 2f
        }
        return Triple(scale, (width - bmp.width * scale) / 2f, top)
    }

    private fun applyMatrix() {
        val bmp = art ?: return
        if (picture.scaleType != ImageView.ScaleType.MATRIX || width == 0 || height == 0) return
        val (scale, left, top) = place(bmp)
        picture.imageMatrix = Matrix().apply { setScale(scale, scale); postTranslate(left, top) }
        slice = null
        lower = null
        invalidate()
    }

    /** Icoon en naam, alleen te zien zolang (of als) er geen plaat is. */
    private lateinit var fallback: LinearLayout
    private val edgePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val from = Rect()
    private val to = RectF()

    /**
     * Past de plaat niet precies (bijvoorbeeld uitgeklapt op een Fold), dan worden de buitenste beeldlijnen
     * doorgetrokken tot de schermrand, zodat het een vlak zonder naden blijft.
     */
    override fun dispatchDraw(canvas: Canvas) {
        val bmp = art
        if (bmp != null && picture.scaleType != ImageView.ScaleType.CENTER_CROP) {
            val (scale, left, top) = place(bmp)
            val right = left + bmp.width * scale
            val below = top + bmp.height * scale
            fun stretch(x: Int, y: Int, w: Int, h: Int, l: Float, t: Float, r: Float, b: Float) {
                from.set(x, y, x + w, y + h)
                to.set(l, t, r, b)
                canvas.drawBitmap(bmp, from, to, edgePaint)
            }
            if (left > 0.5f) {
                stretch(1, 0, 1, bmp.height, 0f, top, left + 1f, below)
                stretch(bmp.width - 2, 0, 1, bmp.height, right - 1f, top, width.toFloat(), below)
            }
            if (top > 0.5f || below < height - 0.5f) {
                stretch(0, 1, bmp.width, 1, left, 0f, right, top + 1f)
                stretch(0, bmp.height - 2, bmp.width, 1, left, below - 1f, right, height.toFloat())
            }
            // de vier hoeken: daar komen allebei de randen niet
            if (left > 0.5f) {
                if (top > 0.5f) {
                    stretch(1, 1, 1, 1, 0f, 0f, left + 1f, top + 1f)
                    stretch(bmp.width - 2, 1, 1, 1, right - 1f, 0f, width.toFloat(), top + 1f)
                }
                if (below < height - 0.5f) {
                    stretch(1, bmp.height - 2, 1, 1, 0f, below - 1f, left + 1f, height.toFloat())
                    stretch(bmp.width - 2, bmp.height - 2, 1, 1, right - 1f, below - 1f, width.toFloat(), height.toFloat())
                }
            }
        }
        super.dispatchDraw(canvas)
    }

    init {
        layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        fallback = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(context.dp(24), 0, context.dp(24), 0)
        }
        fallback.addView(icon, LinearLayout.LayoutParams(context.dp(120), context.dp(120)))
        name.heading(28f)
        name.setTextColor(Color.WHITE)
        name.gravity = Gravity.CENTER
        name.setPadding(0, context.dp(20), 0, 0)
        fallback.addView(name)
        addView(fallback, LayoutParams(-1, -1))
        addView(picture, LayoutParams(-1, -1))
        count.textSize = 13f
        count.typeface = Typeface.DEFAULT_BOLD
        count.setTextColor(Color.WHITE)
        count.gravity = Gravity.CENTER
        count.setShadowLayer(context.dp(3).toFloat(), 0f, 1f, Color.argb(160, 0, 0, 0))
        addView(count, LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = context.dp(70) })
    }

    val systemId: Int? get() = platform?.id

    fun bind(p: Platform, position: Int, total: Int, more: Boolean, base: String, token: String?) {
        platform = p
        this.base = base
        this.token = token
        paint(blend(accentFor(p.slug.ifBlank { p.name }), Color.BLACK, 0.6f))
        name.text = p.name
        Img.load(icon, if (p.slug.isNotBlank()) "$base/assets/platforms/${p.slug}.ico" else null, base, token)
        val hint = if (more) "\n\u25B2  Continue playing" else "\n\u25B2  Try a game"
        count.text = "${p.count} ${T.unit()}  \u2022  ${position + 1} / $total$hint"
        wanted = ""
        picture.setImageDrawable(null)
        art = null
        slice = null
        lower = null
        fallback.visibility = VISIBLE
        load()
    }

    private fun paint(c: Int) {
        color = c
        topColor = c
        bottomColor = c
        setBackgroundColor(c)
        onColor?.invoke()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        slice = null
        lower = null
        post {
            load()
            onColor?.invoke()
        }
    }

    /** Kiest de staande of de brede plaat, passend bij de vorm van het scherm. */
    private fun load() {
        val p = platform ?: return
        if (p.slug.isBlank() || width == 0 || height == 0) return
        val ratio = width.toFloat() / height
        val folder = if (ratio > 1.15f) "system-art" else "system-art/phone"
        // Alleen op een smal, hoog scherm mag er iets van de randen vallen; anders de hele plaat.
        // Een breder staand scherm (Fold) houdt boven en onder ruimte vrij, zodat de titel, het aantal
        // games en de tabbladen niet door de plaat heen staan.
        picture.scaleType = when {
            ratio < 0.56f -> ImageView.ScaleType.CENTER_CROP
            ratio <= 1.15f -> ImageView.ScaleType.MATRIX
            else -> ImageView.ScaleType.FIT_CENTER
        }
        applyMatrix()
        val url = "$base/assets/romm/resources/$folder/${p.slug}.jpg"
        if (url == wanted) return
        wanted = url
        art = null
        slice = null
        lower = null
        Img.bitmap(url, base, token, 1920) { bmp ->
            if (wanted != url || bmp == null) return@bitmap
            // De randen in dezelfde kleur als de plaat.
            paint(bmp.getPixel(2, bmp.height / 2))
            topColor = bmp.getPixel(2, 2)
            bottomColor = bmp.getPixel(2, bmp.height - 3)
            picture.setImageBitmap(bmp)
            fallback.visibility = GONE
            art = bmp
            applyMatrix()
            onColor?.invoke()
        }
    }
}
