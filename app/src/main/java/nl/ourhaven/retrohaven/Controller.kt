package nl.ourhaven.retrohaven

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Eigen controller die per systeem een andere knopindeling tekent (zie [Pads]).
 * Geeft de knoppen door als libretro-nummers: bij gewone knoppen is de waarde 0 of 1,
 * bij een stickrichting (16 t/m 23) loopt de waarde van 0 tot 32767.
 * Een aanraking buiten alle knoppen wordt niet opgevangen, zodat het spel eronder (bijvoorbeeld het touchscreen van de DS) bereikbaar blijft.
 *
 * Bewegen kan met het kruis (move 0), een duimstick (move 1), een zwevende duimstick (move 2) of een arcadestick (move 3); de stick drukt dan de richtingen van het kruis in.
 * In de bewerkstand kun je elk onderdeel slepen, groter of kleiner maken en verbergen.
 */
class ControllerView(context: Context, private val onInput: (Int, Int) -> Unit) : View(context) {
    private class Item(val el: El, val key: String) {
        var cx = 0f
        var cy = 0f
        var r = 0f
        var w = 0f
        var h = 0f
        var knobX = 0f
        var knobY = 0f
        var fx = 0f
        var fy = 0f
        /** Plek bij het begin van het slepen. */
        var sx = 0f
        var sy = 0f
        var ptr = -1
        var hidden = false
        var spring: android.animation.ValueAnimator? = null
        val rect = RectF()
    }

    private var spec: PadSpec = Pads.spec("snes")!!
    private var mirror = false
    private var move = 0
    /** Uiterlijk van het vaste kruis: 0 klassiek kruis, 1 losse knoppen, 2 ronde schijf, 3 ring met pijlen. */
    var dpadStyle = 2
        set(value) {
            field = value
            invalidate()
        }
    private val items = ArrayList<Item>()
    private val cur = IntArray(32)
    // eigen indeling: sleutel -> [x (0..1 of -1), y (0..1 of -1), grootte, verborgen (0/1)]
    private val layout = HashMap<String, FloatArray>()

    var editing = false
        private set
    private var selectedKey: String? = null
    private var dragging = false
    private var dragX = 0f
    private var dragY = 0f

    /** Bewerkstand: de actieknoppen (△○×□, A/B, ...) samen als één blok behandelen. */
    var grouped = true
        set(value) {
            field = value
            invalidate()
            onSelected?.invoke()
        }

    private fun selectedItem(): Item? = items.firstOrNull { it.key == selectedKey }

    /** Wat er nu samen geselecteerd is: een heel blok actieknoppen, of alleen het aangetikte onderdeel. */
    private fun selection(): List<Item> {
        val sel = selectedItem() ?: return emptyList()
        return if (grouped && sel.el is BtnEl) items.filter { it.el is BtnEl } else listOf(sel)
    }

    /** Hoe ver een blok verschoven moet worden om in beeld te blijven: van..tot is wat het inneemt. */
    private fun inside(from: Float, to: Float, size: Float): Float = when {
        from < 0f -> -from
        to > size -> size - to
        else -> 0f
    }

    /** Wordt aangeroepen als in de bewerkstand iets veranderd is (dan moet de indeling bewaard worden). */
    var onEdited: (() -> Unit)? = null
    /** Wordt aangeroepen als een ander onderdeel geselecteerd is. */
    var onSelected: (() -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    // ---------- instellen ----------

    fun configure(s: PadSpec?, mirrored: Boolean, moveMode: Int, layoutJson: String?) {
        spec = s ?: Pads.spec("snes")!!
        mirror = mirrored
        move = if (moveMode == 2 && !spec.floating) 1 else moveMode
        parseLayout(layoutJson)
        releaseAll()
        place()
        invalidate()
    }

    private fun parseLayout(json: String?) {
        layout.clear()
        if (json.isNullOrBlank()) return
        try {
            val o = JSONObject(json)
            for (k in o.keys()) {
                val a = o.getJSONArray(k)
                layout[k] = floatArrayOf(a.optDouble(0, -1.0).toFloat(), a.optDouble(1, -1.0).toFloat(), a.optDouble(2, 1.0).toFloat(), a.optDouble(3, 0.0).toFloat())
            }
        } catch (e: Exception) {
            layout.clear()
        }
    }

    fun layoutJson(): String {
        val o = JSONObject()
        for ((k, v) in layout) o.put(k, JSONArray().put(v[0].toDouble()).put(v[1].toDouble()).put(v[2].toDouble()).put(v[3].toDouble()))
        return o.toString()
    }

    fun hasLayout(): Boolean = layout.isNotEmpty()

    private fun releaseAll() {
        for (i in cur.indices) if (cur[i] != 0) {
            cur[i] = 0
            onInput(i, 0)
        }
        for (it in items) {
            it.spring?.cancel()
            it.ptr = -1
            it.knobX = 0f
            it.knobY = 0f
        }
    }

    // ---------- bewerkstand ----------

    fun setEditing(on: Boolean) {
        editing = on
        dragging = false
        selectedKey = null
        releaseAll()
        invalidate()
        onSelected?.invoke()
    }

    fun hasSelection(): Boolean = selectedKey != null

    fun selectedHidden(): Boolean = selectedKey?.let { layout[it]?.get(3) == 1f } ?: false

    fun selectedLabel(): String {
        val sel = selectedItem() ?: return ""
        if (selection().size > 1) return "Action buttons"
        return when (val el = sel.el) {
            is DpadEl -> "Move"
            is StickEl -> if (el.axis == 16) "Left stick" else "Right stick"
            is BtnEl -> el.label
            is PillEl -> el.label
        }
    }

    private fun entry(key: String): FloatArray = layout.getOrPut(key) { floatArrayOf(-1f, -1f, 1f, 0f) }

    /** Maakt het geselecteerde onderdeel groter of kleiner. */
    fun editSize(delta: Float) {
        val k = selectedKey ?: return
        val block = selection()
        if (block.size > 1) {
            // Het hele blok: knoppen en onderlinge afstand groeien even hard, zodat ze niet over elkaar vallen.
            val f = if (delta > 0) 1.1f else 1f / 1.1f
            if (block.any { (layout[it.key]?.get(2) ?: 1f) * f !in 0.5f..2.2f }) return
            val mx = (block.minOf { it.cx - it.r } + block.maxOf { it.cx + it.r }) / 2f
            val my = (block.minOf { it.cy - it.r } + block.maxOf { it.cy + it.r }) / 2f
            val xs = block.map { mx + (it.cx - mx) * f }
            val ys = block.map { my + (it.cy - my) * f }
            val dx = inside(block.indices.minOf { xs[it] - block[it].r * f }, block.indices.maxOf { xs[it] + block[it].r * f }, width.toFloat())
            val dy = inside(block.indices.minOf { ys[it] - block[it].r * f }, block.indices.maxOf { ys[it] + block[it].r * f }, height.toFloat())
            block.forEachIndexed { i, item ->
                val a = entry(item.key)
                a[0] = (xs[i] + dx) / width
                a[1] = (ys[i] + dy) / height
                a[2] *= f
            }
        } else {
            val a = entry(k)
            a[2] = (Math.round((a[2] + delta) * 100f) / 100f).coerceIn(0.5f, 2.2f)
        }
        place()
        invalidate()
        onEdited?.invoke()
    }

    /** Alles tegelijk groter of kleiner. */
    fun editAll(delta: Float) {
        val a = entry("_all")
        a[2] = (Math.round((a[2] + delta) * 100f) / 100f).coerceIn(0.6f, 1.8f)
        place()
        invalidate()
        onEdited?.invoke()
    }

    fun editToggleHidden() {
        if (selectedKey == null) return
        val hide = if (selectedHidden()) 0f else 1f
        for (item in selection()) entry(item.key)[3] = hide
        place()
        invalidate()
        onSelected?.invoke()
        onEdited?.invoke()
    }

    fun resetLayout() {
        layout.clear()
        selectedKey = null
        place()
        invalidate()
        onSelected?.invoke()
        onEdited?.invoke()
    }

    // ---------- plaatsen ----------

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        place()
    }

    private fun place() {
        val w = width.toFloat()
        val h = height.toFloat()
        items.clear()
        if (w <= 0f || h <= 0f) return
        val land = w > h
        val all = layout["_all"]?.get(2) ?: 1f
        val u = (if (land) minOf(h * 0.30f, w * 0.16f) else minOf(w * 0.5f, h * 0.9f)) * spec.scale
        val m = if (land) w * 0.02f else w * 0.04f
        // Staat de controller bovenaan het scherm, dan komen de schouderknoppen onder onze menuknop.
        val menuRoom = if (top < 50 * resources.displayMetrics.density) 50 * resources.displayMetrics.density else 0f
        val topY = (if (land) h * 0.05f else h * 0.03f) + menuRoom
        // Eerst alles op de standaardplek en -maat, dan passend maken, dan pas de eigen aanpassingen.
        class Spot(val el: El, val a: Anchor, var cx: Float, var cy: Float, var r: Float, var w: Float, var h: Float) {
            val halfW get() = if (el is PillEl) w / 2 else r
            val halfH get() = if (el is PillEl) h / 2 else r
        }
        val spots = spec.els.map { el ->
            val a = if (!mirror) el.anchor else when (el.anchor) {
                Anchor.L -> Anchor.R
                Anchor.R -> Anchor.L
                Anchor.TL -> Anchor.TR
                Anchor.TR -> Anchor.TL
                Anchor.SEL -> Anchor.STA
                Anchor.STA -> Anchor.SEL
            }
            val pw = if (el is PillEl) el.w * u else 0f
            val ph = if (el is PillEl) el.h * u else 0f
            var cx = 0f
            var cy = 0f
            when (a) {
                Anchor.L -> { cx = if (land) w * 0.14f else w * 0.25f; cy = if (land) h * 0.62f else h * 0.55f }
                Anchor.R -> { cx = if (land) w * 0.86f else w * 0.75f; cy = if (land) h * 0.62f else h * 0.55f }
                Anchor.TL -> { cx = m + pw / 2; cy = topY + ph / 2 }
                Anchor.TR -> { cx = w - m - pw / 2; cy = topY + ph / 2 }
                Anchor.SEL -> { cx = if (land) w * 0.14f else w * 0.40f; cy = if (land) h * 0.92f else h * 0.90f }
                Anchor.STA -> { cx = if (land) w * 0.86f else w * 0.60f; cy = if (land) h * 0.92f else h * 0.90f }
            }
            val r = u * when (el) {
                is DpadEl -> el.r
                is StickEl -> el.r
                is BtnEl -> el.r
                is PillEl -> 0f
            }
            Spot(el, a, cx + el.dx * u, cy + el.dy * u, r, pw, ph)
        }
        fitSides(spots.filter { it.a == Anchor.L }, spots.filter { it.a == Anchor.R }, w, h,
            { listOf(it.cx - it.halfW, it.cy - it.halfH, it.cx + it.halfW, it.cy + it.halfH) },
            { spot, k, ox, oy, dx, dy ->
                spot.cx = ox + (spot.cx - ox) * k + dx
                spot.cy = oy + (spot.cy - oy) * k + dy
                spot.r *= k
            })
        // Select en Start mogen elkaar niet raken.
        val sel = spots.firstOrNull { it.a == Anchor.SEL }
        val sta = spots.firstOrNull { it.a == Anchor.STA }
        if (sel != null && sta != null) {
            val short = (sel.w + sta.w) / 2 + m / 2 - (sta.cx - sel.cx)
            if (short > 0f && sta.cx > sel.cx) { sel.cx -= short / 2; sta.cx += short / 2 }
        }
        for (spot in spots) {
            val el = spot.el
            val key = el.key()
            val lay = layout[key]
            val sc = (lay?.get(2) ?: 1f) * all
            var cx = spot.cx
            var cy = spot.cy
            if (lay != null && lay[0] >= 0f && lay[1] >= 0f) {
                cx = lay[0] * w
                cy = lay[1] * h
            }
            val item = Item(el, key)
            item.cx = cx
            item.cy = cy
            item.hidden = lay?.get(3) == 1f
            if (el is PillEl) {
                item.w = spot.w * sc
                item.h = spot.h * sc
                item.rect.set(cx - item.w / 2, cy - item.h / 2, cx + item.w / 2, cy + item.h / 2)
            } else {
                item.r = spot.r * sc
            }
            item.fx = cx
            item.fy = cy
            items.add(item)
        }
    }

    /**
     * Zorgt dat de linkergroep (kruis/stick) en de rechtergroep (knoppen) binnen beeld vallen en
     * elkaar niet raken. Is er te weinig breedte of hoogte, dan worden beide groepen even veel kleiner.
     */
    private fun <T> fitSides(
        left: List<T>, right: List<T>, w: Float, h: Float,
        bounds: (T) -> List<Float>,
        change: (T, Float, Float, Float, Float, Float) -> Unit
    ): Float {
        fun box(g: List<T>): FloatArray? {
            if (g.isEmpty()) return null
            val b = g.map(bounds)
            return floatArrayOf(b.minOf { it[0] }, b.minOf { it[1] }, b.maxOf { it[2] }, b.maxOf { it[3] })
        }
        val edge = w * 0.02f
        val gap = w * 0.02f
        val lb = box(left)
        val rb = box(right)
        val lw = lb?.let { it[2] - it[0] } ?: 0f
        val rw = rb?.let { it[2] - it[0] } ?: 0f
        val tall = maxOf(lb?.let { it[3] - it[1] } ?: 0f, rb?.let { it[3] - it[1] } ?: 0f)
        var k = 1f
        if (lw + rw > 0f) k = minOf(k, (w - 2 * edge - gap) / (lw + rw))
        if (tall > 0f) k = minOf(k, h * 0.80f / tall)

        // Elke groep krimpt om zijn eigen midden en schuift daarna binnen beeld.
        fun apply(g: List<T>, b: FloatArray?, isLeft: Boolean) {
            if (b == null) return
            val ox = (b[0] + b[2]) / 2
            val oy = (b[1] + b[3]) / 2
            val halfW = (b[2] - b[0]) / 2 * k
            val halfH = (b[3] - b[1]) / 2 * k
            var nx = ox.coerceIn(edge + halfW, maxOf(edge + halfW, w - edge - halfW))
            val ny = oy.coerceIn(edge + halfH, maxOf(edge + halfH, h - edge - halfH))
            val other = if (isLeft) rw * k else lw * k
            if (other > 0f) {
                nx = if (isLeft) minOf(nx, maxOf(edge + halfW, w - edge - other - gap - halfW))
                else maxOf(nx, minOf(w - edge - halfW, edge + other + gap + halfW))
            }
            for (t in g) change(t, k, ox, oy, nx - ox, ny - oy)
        }
        apply(left, lb, true)
        apply(right, rb, false)
        return k
    }

    // ---------- aanraken ----------

    /** Onderdelen die de vinger vasthouden die erop begon: de sticks en het kruis. */
    private fun isStickLike(it: Item): Boolean = it.el is StickEl || it.el is DpadEl

    private fun hitItem(it: Item, x: Float, y: Float): Boolean = when (it.el) {
        is DpadEl -> hypot(x - it.cx, y - it.cy) < it.r * 1.35f
        is StickEl -> hypot(x - it.cx, y - it.cy) < it.r * 1.4f
        is BtnEl -> hypot(x - it.cx, y - it.cy) < it.r * 1.25f
        is PillEl -> {
            val pad = it.h * 0.35f
            x >= it.rect.left - pad && x <= it.rect.right + pad && y >= it.rect.top - pad && y <= it.rect.bottom + pad
        }
    }

    /** Het gebied waar een zwevende stick begint: de kant van het kruis, onder de schouderknoppen. */
    private fun inFloatZone(x: Float, y: Float): Boolean {
        if (move != 2 || editing) return false
        val d = items.firstOrNull { it.el is DpadEl } ?: return false
        if (d.hidden) return false
        val land = width > height
        val zoneW = if (land) width * 0.36f else width * 0.5f
        val onSide = if (d.cx < width / 2f) x < zoneW else x > width - zoneW
        return onSide && y > height * 0.2f
    }

    private fun otherHit(x: Float, y: Float): Boolean =
        items.any { !it.hidden && (it.el is BtnEl || it.el is PillEl) && hitItem(it, x, y) }

    private fun canCapture(it: Item, x: Float, y: Float): Boolean {
        if (it.hidden || it.ptr != -1) return false
        return when (it.el) {
            is StickEl -> hitItem(it, x, y)
            is DpadEl -> when (move) {
                2 -> inFloatZone(x, y) && !otherHit(x, y)
                else -> hitItem(it, x, y)
            }
            else -> false
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (editing) return editTouch(e)
        val act = e.actionMasked
        if (act == MotionEvent.ACTION_DOWN) {
            val any = items.any { !it.hidden && (hitItem(it, e.x, e.y) && !(it.el is DpadEl && move == 2)) } || inFloatZone(e.x, e.y)
            if (!any) return false
        }
        val up = act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN) {
            val i = e.actionIndex
            val x = e.getX(i)
            val y = e.getY(i)
            for (it in items) {
                if (canCapture(it, x, y)) {
                    it.ptr = e.getPointerId(i)
                    if (it.el is DpadEl && move == 2) {
                        it.fx = x.coerceIn(it.r, width - it.r)
                        it.fy = y.coerceIn(it.r, height - it.r)
                    } else {
                        it.fx = it.cx
                        it.fy = it.cy
                    }
                    break
                }
            }
        }
        // Welke sticks zijn nu vastgehouden, zodat we weten welke zojuist zijn losgelaten.
        val held = items.filter { isStickLike(it) && it.ptr != -1 }
        if (up) {
            for (it in items) it.ptr = -1
        } else if (act == MotionEvent.ACTION_POINTER_UP) {
            val id = e.getPointerId(e.actionIndex)
            for (it in items) if (it.ptr == id) it.ptr = -1
        }
        val skip = if (act == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1
        val now = IntArray(32)
        if (!up) {
            // sticks: de vinger die erop begon blijft de stick besturen
            for (it in items) {
                if (!isStickLike(it)) continue
                val pi = if (it.ptr == -1) -1 else e.findPointerIndex(it.ptr)
                if (pi < 0 || pi == skip) { it.ptr = if (pi < 0) -1 else it.ptr; continue }
                it.spring?.cancel()
                var vx = (e.getX(pi) - it.fx) / it.r
                var vy = (e.getY(pi) - it.fy) / it.r
                var len = hypot(vx, vy)
                // Zwevende stick: schuift de duim buiten de cirkel, dan schuift de cirkel mee. Zo werkt omkeren meteen.
                if (it.el is DpadEl && move == 2 && len > 1f) {
                    it.fx = e.getX(pi) - vx / len * it.r
                    it.fy = e.getY(pi) - vy / len * it.r
                }
                if (len > 1f) { vx /= len; vy /= len }
                it.knobX = vx
                it.knobY = vy
                val el = it.el
                if (el is StickEl) {
                    if (len > 0.12f) {
                        if (vx > 0) now[el.axis] = (vx * 32767).toInt() else now[el.axis + 1] = (-vx * 32767).toInt()
                        if (vy > 0) now[el.axis + 2] = (vy * 32767).toInt() else now[el.axis + 3] = (-vy * 32767).toInt()
                    }
                } else if (len > (if (move == 0) 0.18f else 0.3f)) {
                    // duimstick in plaats van kruis: drukt de richtingen van het kruis in (ook schuin).
                    // Schuin alleen tussen ongeveer 30 en 60 graden, zodat een iets scheve duim recht blijft.
                    val nx = vx / len
                    val ny = vy / len
                    if (nx > 0.5f) now[7] = 1
                    if (nx < -0.5f) now[6] = 1
                    if (ny > 0.5f) now[5] = 1
                    if (ny < -0.5f) now[4] = 1
                }
            }
            // knoppen: elke vinger die niet op een stick zit
            val stickIds = items.filter { isStickLike(it) && it.ptr != -1 }.map { it.ptr }.toSet()
            for (i in 0 until e.pointerCount) {
                if (i == skip || stickIds.contains(e.getPointerId(i))) continue
                val x = e.getX(i)
                val y = e.getY(i)
                for (it in items) {
                    if (it.hidden) continue
                    when (val el = it.el) {
                        is DpadEl -> {}
                        is BtnEl -> if (hitItem(it, x, y)) now[el.idx] = if (el.idx >= 16) 32767 else 1
                        is PillEl -> if (hitItem(it, x, y)) now[el.idx] = 1
                        is StickEl -> {}
                    }
                }
            }
        }
        for (i in now.indices) {
            if (now[i] != cur[i]) {
                // bij sticks alleen doorgeven als het echt verschilt, dat voorkomt een stortvloed aan berichten
                if (i in 16..23 && cur[i] != 0 && now[i] != 0 && abs(now[i] - cur[i]) < 600) continue
                cur[i] = now[i]
                onInput(i, now[i])
            }
        }
        for (s in held) if (s.ptr == -1) springBack(s)
        invalidate()
        return true
    }

    /** Een losgelaten stick veert terug: hij schiet even door het midden en komt dan tot rust. Alleen beeld, de invoer is al gestopt. */
    private fun springBack(it: Item) {
        it.spring?.cancel()
        val x = it.knobX
        val y = it.knobY
        if (x == 0f && y == 0f) return
        it.spring = android.animation.ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 220
            interpolator = android.view.animation.OvershootInterpolator(2.5f)
            addUpdateListener { a ->
                val v = a.animatedValue as Float
                it.knobX = x * v
                it.knobY = y * v
                invalidate()
            }
            start()
        }
    }

    private fun hitEdit(it: Item, x: Float, y: Float): Boolean = when (it.el) {
        is PillEl -> {
            val pad = it.h * 0.3f
            x >= it.rect.left - pad && x <= it.rect.right + pad && y >= it.rect.top - pad && y <= it.rect.bottom + pad
        }
        else -> hypot(x - it.cx, y - it.cy) < it.r * 1.25f
    }

    private fun editTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val t = items.lastOrNull { hitEdit(it, e.x, e.y) }
                val before = selectedKey
                selectedKey = t?.key
                dragging = t != null
                if (t != null) {
                    dragX = e.x
                    dragY = e.y
                    for (item in items) {
                        item.sx = item.cx
                        item.sy = item.cy
                    }
                }
                invalidate()
                if (before != selectedKey) onSelected?.invoke()
            }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                val block = selection()
                if (block.isEmpty()) return true
                var dx = e.x - dragX
                var dy = e.y - dragY
                if (block.size > 1) {
                    // Het blok blijft als geheel binnen beeld, zodat de knoppen niet op elkaar geschoven worden.
                    dx += inside(block.minOf { it.sx - it.r } + dx, block.maxOf { it.sx + it.r } + dx, width.toFloat())
                    dy += inside(block.minOf { it.sy - it.r } + dy, block.maxOf { it.sy + it.r } + dy, height.toFloat())
                }
                for (t in block) {
                    t.cx = (t.sx + dx).coerceIn(0f, width.toFloat())
                    t.cy = (t.sy + dy).coerceIn(0f, height.toFloat())
                    t.fx = t.cx
                    t.fy = t.cy
                    if (t.el is PillEl) t.rect.set(t.cx - t.w / 2, t.cy - t.h / 2, t.cx + t.w / 2, t.cy + t.h / 2)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                val moved = selection().filter { abs(it.cx - it.sx) > 1f || abs(it.cy - it.sy) > 1f }
                if (moved.isNotEmpty()) {
                    for (t in selection()) {
                        val a = entry(t.key)
                        a[0] = t.cx / width
                        a[1] = t.cy / height
                    }
                    onEdited?.invoke()
                }
            }
        }
        return true
    }

    // ---------- tekenen ----------

    private fun base(isOn: Boolean) {
        fill.color = if (isOn) Color.argb(235, Color.red(C.ORANGE), Color.green(C.ORANGE), Color.blue(C.ORANGE))
        else Color.argb(150, Color.red(C.CARD), Color.green(C.CARD), Color.blue(C.CARD))
    }

    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        line.strokeWidth = 1.5f * d
        line.color = C.OUTLINE
        dash.strokeWidth = 1.5f * d
        dash.pathEffect = DashPathEffect(floatArrayOf(8f * d, 6f * d), 0f)
        text.color = if (C.LIGHT) C.ON_CARD else C.TEXT
        val marked = if (editing) selection().map { it.key }.toSet() else emptySet<String>()
        for (it in items) {
            if (it.hidden && !editing) continue
            val faded = it.hidden
            if (faded) c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), 70)
            when (val el = it.el) {
                is DpadEl -> when (move) { 0 -> drawDpad(c, it); 3 -> drawArcadeStick(c, it); else -> drawStick(c, it, true) }
                is StickEl -> drawStick(c, it, false)
                is BtnEl -> {
                    base(cur[el.idx] != 0)
                    c.drawCircle(it.cx, it.cy, it.r, fill)
                    c.drawCircle(it.cx, it.cy, it.r, line)
                    text.textSize = if (el.label.length > 2) it.r * 0.62f else it.r * 0.95f
                    c.drawText(el.label, it.cx, it.cy + text.textSize * 0.35f, text)
                }
                is PillEl -> {
                    base(cur[el.idx] != 0)
                    val rad = it.h / 2f
                    c.drawRoundRect(it.rect, rad, rad, fill)
                    c.drawRoundRect(it.rect, rad, rad, line)
                    text.textSize = it.h * 0.42f
                    c.drawText(el.label, it.cx, it.cy + text.textSize * 0.35f, text)
                }
            }
            if (faded) c.restore()
            if (editing) {
                dash.color = if (it.key in marked) Color.WHITE else Color.argb(150, 255, 255, 255)
                dash.strokeWidth = (if (it.key in marked) 3f else 1.5f) * d
                if (it.el is PillEl) {
                    val g = 4f * d
                    c.drawRoundRect(it.rect.left - g, it.rect.top - g, it.rect.right + g, it.rect.bottom + g, it.h / 2 + g, it.h / 2 + g, dash)
                } else {
                    c.drawCircle(it.cx, it.cy, it.r * 1.18f, dash)
                }
            }
        }
    }

    /** Ronde stick met een knop. Een stick die als kruis dient (digital = true) tekent de zwevende versie onder je duim. */
    private fun drawStick(c: Canvas, it: Item, digital: Boolean) {
        val floating = digital && move == 2 && !editing
        val active = it.ptr != -1
        val bx = if (floating && active) it.fx else it.cx
        val by = if (floating && active) it.fy else it.cy
        val hint = floating && !active
        fill.color = Color.argb(if (hint) 35 else 70, Color.red(C.CARD), Color.green(C.CARD), Color.blue(C.CARD))
        c.drawCircle(bx, by, it.r, fill)
        val old = line.alpha
        if (hint) line.alpha = 70
        c.drawCircle(bx, by, it.r, line)
        line.alpha = old
        if (hint) return
        base(active)
        val kx = bx + it.knobX * it.r * 0.6f
        val ky = by + it.knobY * it.r * 0.6f
        c.drawCircle(kx, ky, it.r * 0.42f, fill)
        c.drawCircle(kx, ky, it.r * 0.42f, line)
    }

    /** Arcadestick: zwarte voet, stalen pen en een rode bol die met je duim meebeweegt. */
    private fun drawArcadeStick(c: Canvas, it: Item) {
        val d = resources.displayMetrics.density
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.argb(225, 18, 18, 22)
        c.drawCircle(it.cx, it.cy, it.r, p)
        c.drawCircle(it.cx, it.cy, it.r, line)
        p.color = Color.argb(255, 40, 40, 46)
        c.drawCircle(it.cx, it.cy, it.r * 0.34f, p)
        val bx = it.cx + it.knobX * it.r * 0.5f
        val by = it.cy + it.knobY * it.r * 0.5f
        p.color = Color.argb(255, 170, 172, 180)
        p.strokeWidth = maxOf(it.r * 0.16f, 3f * d)
        p.strokeCap = Paint.Cap.ROUND
        c.drawLine(it.cx, it.cy, bx, by, p)
        val ball = it.r * 0.5f
        p.color = Color.rgb(140, 12, 20)
        c.drawCircle(bx, by, ball, p)
        p.color = if (it.ptr != -1) Color.rgb(255, 66, 66) else Color.rgb(222, 28, 40)
        c.drawCircle(bx - ball * 0.06f, by - ball * 0.08f, ball * 0.88f, p)
        p.color = Color.argb(170, 255, 255, 255)
        c.drawCircle(bx - ball * 0.34f, by - ball * 0.38f, ball * 0.18f, p)
    }

    /** Vast kruis in de gekozen stijl. Getekend in een vlak van 100 x 100 met het midden op 50,50. */
    private fun drawDpad(c: Canvas, it: Item) {
        val s = it.r * 2.3f / 100f
        val oldWidth = line.strokeWidth
        line.strokeWidth = oldWidth / s
        c.save()
        c.translate(it.cx - 50f * s, it.cy - 50f * s)
        c.scale(s, s)
        // boven, rechts, onder, links: telkens een kwartslag gedraaid
        val dirs = intArrayOf(4, 7, 5, 6)
        fun each(draw: (Boolean) -> Unit) {
            for (i in 0..3) {
                c.save()
                c.rotate(i * 90f, 50f, 50f)
                draw(cur[dirs[i]] != 0)
                c.restore()
            }
        }
        fun solid(path: Path, on: Boolean) {
            base(on)
            c.drawPath(path, fill)
            c.drawPath(path, line)
        }
        fun arrow(top: Float, half: Float, height: Float) {
            fill.color = Color.argb(215, Color.red(text.color), Color.green(text.color), Color.blue(text.color))
            c.drawPath(Path().apply { moveTo(50f, top); lineTo(50f + half, top + height); lineTo(50f - half, top + height); close() }, fill)
        }
        fun disc(radius: Float, alpha: Int) {
            fill.color = Color.argb(alpha, Color.red(C.CARD), Color.green(C.CARD), Color.blue(C.CARD))
            c.drawCircle(50f, 50f, radius, fill)
            c.drawCircle(50f, 50f, radius, line)
        }
        when (dpadStyle) {
            0 -> {
                solid(crossPath(), false)
                each { on ->
                    if (on) {
                        base(true)
                        c.drawRoundRect(37f, 5f, 63f, 36f, 3f, 3f, fill)
                    }
                    arrow(11f, 7f, 10f)
                }
                disc(8f, 220)
            }
            1 -> each { on ->
                solid(Path().apply {
                    moveTo(34f, 6f); quadTo(34f, 2f, 38f, 2f); lineTo(62f, 2f); quadTo(66f, 2f, 66f, 6f)
                    lineTo(66f, 28f); lineTo(50f, 44f); lineTo(34f, 28f); close()
                }, on)
                arrow(9f, 7f, 10f)
            }
            3 -> {
                disc(47f, 150)
                val ring = RectF(3f, 3f, 97f, 97f)
                each { on ->
                    if (on) {
                        base(true)
                        c.drawArc(ring, 236f, 68f, true, fill)
                    }
                    arrow(9f, 10f, 13f)
                }
                disc(20f, 230)
            }
            else -> {
                disc(47f, 90)
                c.save()
                c.scale(0.8f, 0.8f, 50f, 50f)
                solid(crossPath(), false)
                c.restore()
                each { on ->
                    if (on) {
                        base(true)
                        c.drawRoundRect(40f, 14f, 60f, 39f, 3f, 3f, fill)
                    }
                    arrow(17f, 7f, 10f)
                }
                disc(10f, 230)
            }
        }
        c.restore()
        line.strokeWidth = oldWidth
    }

    /** De plusvorm van een kruis, in het vlak van 100 x 100. */
    private fun crossPath() = Path().apply {
        moveTo(36f, 8f); quadTo(36f, 4f, 40f, 4f); lineTo(60f, 4f); quadTo(64f, 4f, 64f, 8f)
        lineTo(64f, 36f); lineTo(92f, 36f); quadTo(96f, 36f, 96f, 40f); lineTo(96f, 60f); quadTo(96f, 64f, 92f, 64f)
        lineTo(64f, 64f); lineTo(64f, 92f); quadTo(64f, 96f, 60f, 96f); lineTo(40f, 96f); quadTo(36f, 96f, 36f, 92f)
        lineTo(36f, 64f); lineTo(8f, 64f); quadTo(4f, 64f, 4f, 60f); lineTo(4f, 40f); quadTo(4f, 36f, 8f, 36f)
        lineTo(36f, 36f); close()
    }
}
