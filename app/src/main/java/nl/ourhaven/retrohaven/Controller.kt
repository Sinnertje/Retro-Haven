package nl.ourhaven.retrohaven

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * Eigen controller die per systeem een andere knopindeling tekent (zie [Pads]).
 * Geeft de knoppen door als libretro-nummers: bij gewone knoppen is de waarde 0 of 1,
 * bij een stickrichting (16 t/m 23) loopt de waarde van 0 tot 32767.
 * Een aanraking buiten alle knoppen wordt niet opgevangen, zodat het spel eronder (bijvoorbeeld het touchscreen van de DS) bereikbaar blijft.
 */
class ControllerView(context: Context, private val onInput: (Int, Int) -> Unit) : View(context) {
    private class Item(val el: El, var cx: Float = 0f, var cy: Float = 0f, var r: Float = 0f, var w: Float = 0f, var h: Float = 0f) {
        var knobX = 0f
        var knobY = 0f
        var ptr = -1
        val rect = RectF()
    }

    private var spec: PadSpec = Pads.spec("snes")!!
    private var mirror = false
    private val items = ArrayList<Item>()
    private val cur = IntArray(32)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    fun setSpec(s: PadSpec?, mirrored: Boolean) {
        spec = s ?: Pads.spec("snes")!!
        mirror = mirrored
        releaseAll()
        place()
        invalidate()
    }

    private fun releaseAll() {
        for (i in cur.indices) if (cur[i] != 0) {
            cur[i] = 0
            onInput(i, 0)
        }
        for (it in items) {
            it.ptr = -1
            it.knobX = 0f
            it.knobY = 0f
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        place()
    }

    private fun place() {
        val w = width.toFloat()
        val h = height.toFloat()
        items.clear()
        if (w <= 0f || h <= 0f) return
        val land = w > h
        val u = (if (land) minOf(h * 0.30f, w * 0.16f) else minOf(w * 0.5f, h * 0.9f)) * spec.scale
        val m = if (land) w * 0.02f else w * 0.04f
        val topY = if (land) h * 0.05f else h * 0.03f
        for (el in spec.els) {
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
            val it = Item(el, cx + el.dx * u, cy + el.dy * u)
            when (el) {
                is DpadEl -> it.r = el.r * u
                is StickEl -> it.r = el.r * u
                is BtnEl -> it.r = el.r * u
                is PillEl -> {
                    it.w = pw
                    it.h = ph
                    it.rect.set(it.cx - pw / 2, it.cy - ph / 2, it.cx + pw / 2, it.cy + ph / 2)
                }
            }
            items.add(it)
        }
    }

    private fun hitItem(it: Item, x: Float, y: Float): Boolean = when (it.el) {
        is DpadEl -> {
            val d = hypot(x - it.cx, y - it.cy)
            d < it.r * 1.35f
        }
        is StickEl -> hypot(x - it.cx, y - it.cy) < it.r * 1.4f
        is BtnEl -> hypot(x - it.cx, y - it.cy) < it.r * 1.25f
        is PillEl -> {
            val pad = it.h * 0.35f
            x >= it.rect.left - pad && x <= it.rect.right + pad && y >= it.rect.top - pad && y <= it.rect.bottom + pad
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val act = e.actionMasked
        if (act == MotionEvent.ACTION_DOWN) {
            if (items.none { hitItem(it, e.x, e.y) }) return false
        }
        val up = act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN) {
            val i = e.actionIndex
            for (it in items) {
                if (it.el is StickEl && it.ptr == -1 && hitItem(it, e.getX(i), e.getY(i))) it.ptr = e.getPointerId(i)
            }
        }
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
                val el = it.el as? StickEl ?: continue
                if (it.ptr == -1) { it.knobX = 0f; it.knobY = 0f; continue }
                val pi = e.findPointerIndex(it.ptr)
                if (pi < 0 || pi == skip) { it.knobX = 0f; it.knobY = 0f; continue }
                var vx = (e.getX(pi) - it.cx) / it.r
                var vy = (e.getY(pi) - it.cy) / it.r
                val len = hypot(vx, vy)
                if (len > 1f) { vx /= len; vy /= len }
                it.knobX = vx
                it.knobY = vy
                if (len > 0.12f) {
                    if (vx > 0) now[el.axis] = (vx * 32767).toInt() else now[el.axis + 1] = (-vx * 32767).toInt()
                    if (vy > 0) now[el.axis + 2] = (vy * 32767).toInt() else now[el.axis + 3] = (-vy * 32767).toInt()
                }
            }
            // knoppen: elke vinger die niet op een stick zit
            val stickIds = items.filter { it.el is StickEl && it.ptr != -1 }.map { it.ptr }.toSet()
            for (i in 0 until e.pointerCount) {
                if (i == skip || stickIds.contains(e.getPointerId(i))) continue
                val x = e.getX(i)
                val y = e.getY(i)
                for (it in items) {
                    when (val el = it.el) {
                        is DpadEl -> {
                            val vx = x - it.cx
                            val vy = y - it.cy
                            val dist = hypot(vx, vy)
                            if (dist < it.r * 1.35f && dist > it.r * 0.18f) {
                                val nx = vx / dist
                                val ny = vy / dist
                                if (nx > 0.38f) now[7] = 1
                                if (nx < -0.38f) now[6] = 1
                                if (ny > 0.38f) now[5] = 1
                                if (ny < -0.38f) now[4] = 1
                            }
                        }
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
                if (i in 16..23 && cur[i] != 0 && now[i] != 0 && kotlin.math.abs(now[i] - cur[i]) < 600) continue
                cur[i] = now[i]
                onInput(i, now[i])
            }
        }
        invalidate()
        return true
    }

    private fun base(isOn: Boolean) {
        fill.color = if (isOn) Color.argb(235, Color.red(C.ORANGE), Color.green(C.ORANGE), Color.blue(C.ORANGE))
        else Color.argb(150, Color.red(C.CARD), Color.green(C.CARD), Color.blue(C.CARD))
    }

    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        line.strokeWidth = 1.5f * d
        line.color = C.OUTLINE
        text.color = if (C.LIGHT) C.ON_CARD else C.TEXT
        for (it in items) {
            when (val el = it.el) {
                is DpadEl -> drawDpad(c, it)
                is StickEl -> {
                    fill.color = Color.argb(70, Color.red(C.CARD), Color.green(C.CARD), Color.blue(C.CARD))
                    c.drawCircle(it.cx, it.cy, it.r, fill)
                    c.drawCircle(it.cx, it.cy, it.r, line)
                    base(it.ptr != -1)
                    val kx = it.cx + it.knobX * it.r * 0.6f
                    val ky = it.cy + it.knobY * it.r * 0.6f
                    c.drawCircle(kx, ky, it.r * 0.42f, fill)
                    c.drawCircle(kx, ky, it.r * 0.42f, line)
                }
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
        }
    }

    private fun drawDpad(c: Canvas, it: Item) {
        val dx = it.cx
        val dy = it.cy
        val dr = it.r
        fill.color = Color.argb(70, Color.red(C.CARD), Color.green(C.CARD), Color.blue(C.CARD))
        c.drawCircle(dx, dy, dr * 1.1f, fill)
        c.drawCircle(dx, dy, dr * 1.1f, line)
        val arm = dr * 0.55f
        val wide = dr * 0.34f
        for (idx in 4..7) {
            base(cur[idx] != 0)
            val p = Path()
            when (idx) {
                4 -> { p.moveTo(dx, dy - dr * 0.95f); p.lineTo(dx - wide, dy - arm * 0.3f); p.lineTo(dx + wide, dy - arm * 0.3f) }
                5 -> { p.moveTo(dx, dy + dr * 0.95f); p.lineTo(dx - wide, dy + arm * 0.3f); p.lineTo(dx + wide, dy + arm * 0.3f) }
                6 -> { p.moveTo(dx - dr * 0.95f, dy); p.lineTo(dx - arm * 0.3f, dy - wide); p.lineTo(dx - arm * 0.3f, dy + wide) }
                else -> { p.moveTo(dx + dr * 0.95f, dy); p.lineTo(dx + arm * 0.3f, dy - wide); p.lineTo(dx + arm * 0.3f, dy + wide) }
            }
            p.close()
            c.drawPath(p, fill)
        }
    }
}
