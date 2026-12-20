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

/**
 * Een eigen knoppenpaneel (kruis, A/B/X/Y, Start/Select, L/R) voor de onderste helft van de telefoon in knikstand.
 * De knopnummers zijn die van libretro: B=0 Y=1 Select=2 Start=3 Up=4 Down=5 Left=6 Right=7 A=8 X=9 L=10 R=11.
 */
class ControllerView(context: Context, private val onButton: (Int, Boolean) -> Unit) : View(context) {
    private val pressed = BooleanArray(16)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    // plekken van de knoppen; worden berekend zodra de grootte bekend is
    private var dx = 0f
    private var dy = 0f
    private var dr = 0f
    private var fx = 0f
    private var fy = 0f
    private var fd = 0f
    private var fr = 0f
    private val rStart = RectF()
    private val rSelect = RectF()
    private val rL = RectF()
    private val rR = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val s = minOf(w * 0.5f, h * 0.9f)
        dr = s * 0.46f
        dx = w * 0.25f
        dy = h * 0.55f
        fd = s * 0.27f
        fr = s * 0.2f
        fx = w * 0.75f
        fy = h * 0.55f
        val pillW = w * 0.15f
        val pillH = h * 0.09f
        val py = h * 0.88f
        rSelect.set(w * 0.5f - pillW - w * 0.015f, py - pillH / 2, w * 0.5f - w * 0.015f, py + pillH / 2)
        rStart.set(w * 0.5f + w * 0.015f, py - pillH / 2, w * 0.5f + w * 0.015f + pillW, py + pillH / 2)
        val shW = w * 0.3f
        val shH = h * 0.12f
        rL.set(w * 0.04f, h * 0.03f, w * 0.04f + shW, h * 0.03f + shH)
        rR.set(w * 0.96f - shW, h * 0.03f, w * 0.96f, h * 0.03f + shH)
    }

    private fun faceCenter(idx: Int): Pair<Float, Float> = when (idx) {
        8 -> (fx + fd) to fy            // A rechts
        0 -> fx to (fy + fd)            // B onder
        9 -> fx to (fy - fd)            // X boven
        else -> (fx - fd) to fy         // Y links
    }

    private fun hit(rect: RectF, x: Float, y: Float): Boolean {
        val pad = rect.height() * 0.35f
        return x >= rect.left - pad && x <= rect.right + pad && y >= rect.top - pad && y <= rect.bottom + pad
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val now = BooleanArray(16)
        if (e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL) {
            val skip = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1
            for (i in 0 until e.pointerCount) {
                if (i == skip) continue
                val x = e.getX(i)
                val y = e.getY(i)
                // kruis
                val vx = x - dx
                val vy = y - dy
                val dist = Math.hypot(vx.toDouble(), vy.toDouble()).toFloat()
                if (dist < dr * 1.35f && dist > dr * 0.18f) {
                    val nx = vx / dist
                    val ny = vy / dist
                    if (nx > 0.38f) now[7] = true
                    if (nx < -0.38f) now[6] = true
                    if (ny > 0.38f) now[5] = true
                    if (ny < -0.38f) now[4] = true
                }
                // A B X Y
                for (idx in intArrayOf(8, 0, 9, 1)) {
                    val (cx, cy) = faceCenter(idx)
                    if (Math.hypot((x - cx).toDouble(), (y - cy).toDouble()) < fr * 1.2) now[idx] = true
                }
                if (hit(rStart, x, y)) now[3] = true
                if (hit(rSelect, x, y)) now[2] = true
                if (hit(rL, x, y)) now[10] = true
                if (hit(rR, x, y)) now[11] = true
            }
        }
        for (i in now.indices) {
            if (now[i] != pressed[i]) {
                pressed[i] = now[i]
                onButton(i, now[i])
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

        // kruis: grote ronde basis met vier pijltjes
        fill.color = Color.argb(70, Color.red(C.CARD), Color.green(C.CARD), Color.blue(C.CARD))
        c.drawCircle(dx, dy, dr * 1.1f, fill)
        c.drawCircle(dx, dy, dr * 1.1f, line)
        val arm = dr * 0.55f
        val wide = dr * 0.34f
        fun arrow(idx: Int, ax: Float, ay: Float) {
            base(pressed[idx])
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
        arrow(4, dx, dy)
        arrow(5, dx, dy)
        arrow(6, dx, dy)
        arrow(7, dx, dy)

        // A B X Y
        text.textSize = fr * 0.95f
        for ((idx, label) in listOf(8 to "A", 0 to "B", 9 to "X", 1 to "Y")) {
            val (cx, cy) = faceCenter(idx)
            base(pressed[idx])
            c.drawCircle(cx, cy, fr, fill)
            c.drawCircle(cx, cy, fr, line)
            c.drawText(label, cx, cy + text.textSize * 0.35f, text)
        }

        // Start, Select, L, R
        text.textSize = rStart.height() * 0.42f
        for ((idx, r, label) in listOf(
            Triple(3, rStart, "START"), Triple(2, rSelect, "SELECT"), Triple(10, rL, "L"), Triple(11, rR, "R")
        )) {
            base(pressed[idx])
            val rad = r.height() / 2f
            c.drawRoundRect(r, rad, rad, fill)
            c.drawRoundRect(r, rad, rad, line)
            c.drawText(label, r.centerX(), r.centerY() + text.textSize * 0.35f, text)
        }
    }
}
