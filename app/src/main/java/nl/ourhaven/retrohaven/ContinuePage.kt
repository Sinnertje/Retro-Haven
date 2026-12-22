package nl.ourhaven.retrohaven

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Shader
import android.graphics.RectF
import android.graphics.PorterDuffXfermode
import android.graphics.PorterDuff
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.Canvas
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView

/** Houdt een hoes in vaste verhouding, zo groot als in het vak past. */
private class CoverBox(c: Context) : FrameLayout(c) {
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        setMeasuredDimension(w, h)
        val child = getChildAt(0) ?: return
        val cw = minOf(w, (h * 0.74f).toInt())
        child.measure(
            MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((cw / 0.74f).toInt(), MeasureSpec.EXACTLY)
        )
    }
}

/**
 * Het tweede scherm van Console Pictures: Continue playing.
 * Stijl 0 is een grote game met de andere eronder, stijl 1 een draaimolen met hoezen.
 */
@SuppressLint("ViewConstructor")
class ContinuePage(
    c: Context,
    private val base: String,
    private val token: String,
    private val sub: (Game) -> String,
    private val open: (Game, View) -> Unit,
    private val play: (Game) -> Unit,
    private val menu: (Game) -> Unit,
    private val pickTab: (Int) -> Unit
) : LinearLayout(c) {
    private var signature = ""

    /** De onderrand van de systeemplaat; die loopt bovenaan deze pagina zacht over in de effen kleur. */
    var edge: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            invalidate()
        }

    /** Hoe sterk de overgang is: alleen tijdens het vegen, op de pagina zelf is alles effen. */
    var edgeStrength = 0
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val edgePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fadePaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val edgeArea = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val line = edge ?: return
        if (edgeStrength <= 0) return
        edgePaint.alpha = edgeStrength
        val fade = context.dp(160).toFloat()
        edgeArea.set(0f, 0f, width.toFloat(), fade)
        fadePaint.shader = fadePaint.shader ?: LinearGradient(0f, 0f, 0f, fade, Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        val layer = canvas.saveLayer(edgeArea, null)
        canvas.drawBitmap(line, null, edgeArea, edgePaint)
        canvas.drawRect(edgeArea, fadePaint)
        canvas.restoreToCount(layer)
    }

    init {
        setWillNotDraw(false)
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(0, c.dp(16), 0, c.dp(72))
    }

    fun show(style: Int, tab: Int, items: List<Game>, hint: String, heading: String) {
        val next = "$style|$tab|$hint|$heading|" + items.joinToString(",") { "${it.id}:${sub(it)}" }
        if (next == signature) return
        signature = next
        removeAllViews()
        addView(text(heading, 19f, true), LayoutParams(-2, -2))
        if (style == 1) addView(tabs(tab), LayoutParams(-2, -2).apply { topMargin = context.dp(12) })
        if (items.isEmpty()) {
            val empty = text(hint, 14f, false)
            empty.maxLines = 3
            empty.gravity = Gravity.CENTER
            empty.setPadding(context.dp(32), 0, context.dp(32), 0)
            addView(empty, LayoutParams(-1, 0, 1f))
            return
        }
        if (style == 0) single(items) else carousel(items)
    }

    private fun text(value: String, size: Float, bold: Boolean) = TextView(context).apply {
        this.text = value
        textSize = size
        setTextColor(Color.WHITE)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun cover(g: Game, large: Boolean = true) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        roundClip(context.dp(16).toFloat())
        // Grote hoezen halen de grote versie van RomM; ontbreekt die, dan de kleine.
        val small = g.coverUrl
        val big = small?.replace("/cover/small.", "/cover/big.")
        if (large && big != small) {
            setImageDrawable(Img.placeholder?.invoke())
            Img.bitmap(big, base, token) { bmp -> if (bmp != null) setImageBitmap(bmp) else Img.load(this, small, base, token) }
        } else Img.load(this, small, base, token)
        setOnClickListener { open(g, this) }
        setOnLongClickListener { menu(g); true }
    }

    private fun playButton(action: () -> Unit) = text("\u25B6  Play", 19f, true).apply {
        setTextColor(Color.BLACK)
        background = roundBg(Color.WHITE, context.dp(28).toFloat())
        setOnClickListener { action() }
    }

    private fun tabs(current: Int): View {
        val row = LinearLayout(context).apply { setPadding(context.dp(12), 0, context.dp(4), 0) }
        for ((i, name) in listOf("Continue", "New", "Most played", "For you").withIndex()) {
            val chip = text(name, 13f, false)
            if (i == current) chip.setTextColor(Color.BLACK)
            chip.background = roundBg(if (i == current) Color.WHITE else Color.argb(60, 0, 0, 0), context.dp(16).toFloat())
            chip.setPadding(context.dp(14), context.dp(7), context.dp(14), context.dp(7))
            chip.setOnClickListener { pickTab(i) }
            row.addView(chip, LayoutParams(-2, -2).apply { marginEnd = context.dp(8) })
        }
        return HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    /** Stijl A: de laatste game groot, de andere klein eronder. */
    private fun single(items: List<Game>) {
        val g = items.first()
        val box = CoverBox(context)
        box.addView(cover(g), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        addView(box, LayoutParams(-1, 0, 1f).apply { topMargin = context.dp(14) })
        addView(text(g.name, 24f, true).apply { setPadding(context.dp(16), 0, context.dp(16), 0) }, LayoutParams(-1, -2).apply { topMargin = context.dp(12) })
        addView(text(sub(g), 13f, false), LayoutParams(-1, -2))
        addView(playButton { play(g) }, LayoutParams(context.dp(220), context.dp(52)).apply { topMargin = context.dp(12) })
        val rest = items.drop(1).take(10)
        if (rest.isEmpty()) return
        val row = LinearLayout(context).apply { setPadding(context.dp(16), 0, context.dp(6), 0) }
        for (other in rest) row.addView(cover(other, false), LayoutParams(context.dp(92), context.dp(124)).apply { marginEnd = context.dp(10) })
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }, LayoutParams(-1, -2).apply { topMargin = context.dp(18) })
    }

    /** Stijl C: grote hoezen om zijwaarts doorheen te vegen; titel en Play horen bij de middelste. */
    private fun carousel(items: List<Game>) {
        val screen = resources.displayMetrics.widthPixels
        val width = (screen * 0.6f).toInt()
        val title = text("", 24f, true).apply { setPadding(context.dp(16), 0, context.dp(16), 0) }
        val info = text("", 13f, false)
        val dots = text("", 12f, false)
        var index = 0
        fun choose(i: Int) {
            index = i.coerceIn(0, items.lastIndex)
            title.text = items[index].name
            info.text = sub(items[index])
            val count = minOf(items.size, 8)
            dots.text = (0 until count).joinToString("  ") { if (it == minOf(index, count - 1)) "\u25CF" else "\u25CB" }
        }
        val list = RecyclerView(context)
        val manager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
        fun scale() {
            val mid = list.width / 2f
            if (mid == 0f) return
            var best = -1
            var bestDistance = Float.MAX_VALUE
            for (i in 0 until list.childCount) {
                val v = list.getChildAt(i)
                val distance = Math.abs((v.left + v.right) / 2f - mid)
                val t = (distance / mid).coerceIn(0f, 1f)
                v.scaleX = 1f - 0.2f * t
                v.scaleY = 1f - 0.2f * t
                v.alpha = 1f - 0.4f * t
                if (distance < bestDistance) {
                    bestDistance = distance
                    best = list.getChildAdapterPosition(v)
                }
            }
            if (best >= 0 && best != index) choose(best)
        }
        list.layoutManager = manager
        list.clipToPadding = false
        list.overScrollMode = View.OVER_SCROLL_NEVER
        list.setPadding((screen - width) / 2, 0, (screen - width) / 2, 0)
        list.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = items.size
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val box = CoverBox(context)
                box.layoutParams = RecyclerView.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT)
                return object : RecyclerView.ViewHolder(box) {}
            }
            override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
                val box = h.itemView as CoverBox
                box.removeAllViews()
                box.addView(cover(items[pos]), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            }
        }
        LinearSnapHelper().attachToRecyclerView(list)
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) = scale()
        })
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> list.post { scale() } }
        choose(0)
        addView(list, LayoutParams(-1, 0, 1f).apply { topMargin = context.dp(14) })
        addView(title, LayoutParams(-1, -2).apply { topMargin = context.dp(12) })
        addView(info, LayoutParams(-1, -2))
        addView(playButton { play(items[index]) }, LayoutParams(context.dp(220), context.dp(52)).apply { topMargin = context.dp(14) })
        addView(dots, LayoutParams(-1, -2).apply { topMargin = context.dp(14) })
    }
}
