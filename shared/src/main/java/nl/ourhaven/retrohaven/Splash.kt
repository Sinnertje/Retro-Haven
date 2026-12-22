package nl.ourhaven.retrohaven

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import java.lang.ref.WeakReference

/**
 * Het startscherm met animatie, één keer per keer dat de app start. Telefoon en tv gebruiken hetzelfde.
 * Alles is uitgetekend op een vlak van 1449 x 2576 (de maat van het plaatje) en passend geschaald.
 */
object Splash {
    private var shown = false
    private var view = WeakReference<SplashView>(null)

    fun show(a: Activity) {
        if (shown) return
        shown = true
        val v = try { SplashView(a) } catch (e: Throwable) { return } // liever geen animatie dan geen app
        view = WeakReference(v)
        (a.window.decorView as ViewGroup).addView(
            v, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
    }

    /** Slaat de animatie over. Geeft true als die nog in beeld stond. */
    fun skip(): Boolean {
        val v = view.get() ?: return false
        if (v.parent == null) return false
        v.finish()
        return true
    }
}

@SuppressLint("ViewConstructor", "DiscouragedApi")
private class SplashView(c: Context) : View(c) {
    private fun bitmap(name: String): Bitmap =
        BitmapFactory.decodeResource(resources, resources.getIdentifier(name, "drawable", context.packageName),
            BitmapFactory.Options().apply { inScaled = false })!!

    private val main = bitmap("splash_main")
    private val title = bitmap("splash_title")
    private val name = bitmap("splash_name")
    private val stripes = bitmap("splash_stripes")
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(Color.WHITE, Color.argb(150, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.3f, 1f), Shader.TileMode.CLAMP)
    }
    private val rect = RectF()
    private var start = 0L
    private var done = false

    init { isClickable = true }

    /** Van 0 naar 1 tussen [a] en [b] seconden, met een zachte landing. */
    private fun ease(t: Float, a: Float, b: Float): Float {
        val x = 1f - ((t - a) / (b - a)).coerceIn(0f, 1f)
        return 1f - x * x * x
    }

    /** Zoals [ease], maar schiet even iets door (het "ploppen"). */
    private fun back(t: Float, a: Float, b: Float): Float {
        val x = ((t - a) / (b - a)).coerceIn(0f, 1f) - 1f
        return 1f + 2.7f * x * x * x + 1.7f * x * x
    }

    private fun alpha(v: Float) { paint.alpha = (v * 255).toInt().coerceIn(0, 255) }

    override fun onDraw(cv: Canvas) {
        if (start == 0L) start = SystemClock.uptimeMillis()
        val t = (SystemClock.uptimeMillis() - start) / 1000f
        cv.drawColor(BG)
        val s = minOf(width / W, height / H)
        val ox = (width - W * s) / 2f
        val oy = (height - H * s) / 2f
        cv.save()
        cv.translate(ox, oy)
        cv.scale(s, s)
        val left = -ox / s
        val right = W - left
        val bottom = H + oy / s

        // raster op de vloer, over de hele breedte
        paint.color = Color.rgb(45, 39, 70)
        paint.strokeWidth = 4f
        alpha(ease(t, 0.05f, 0.6f))
        for (y in floatArrayOf(2165f, 2205f, 2250f, 2300f, 2360f, 2425f, 2500f, 2585f, 2680f, 2790f)) {
            if (y < bottom) cv.drawLine(left, y, right, y, paint)
        }
        val reach = ((right - left) / 150f).toInt() + 2
        for (i in -reach..reach) {
            val bx = W / 2f + i * 150f
            // lijnen naar het verdwijnpunt, afgesneden aan de bovenkant van de vloer
            val top = (FLOOR - VANISH) / (H - VANISH)
            val down = (bottom - VANISH) / (H - VANISH)
            cv.drawLine(W / 2f + (bx - W / 2f) * top, FLOOR, W / 2f + (bx - W / 2f) * down, bottom, paint)
        }
        paint.color = BG
        cv.drawRect(430f, 2385f, 1020f, 2460f, paint)

        // strepen schieten vanuit het midden naar buiten
        paint.color = Color.BLACK
        if (t > 0.15f) {
            alpha(1f)
            val r = ease(t, 0.15f, 0.65f) * (right - left) / 2f
            rect.set(W / 2f - r, 1040f, W / 2f + r, 1295f)
            cv.drawBitmap(stripes, null, rect, paint)
        }

        // huis met controller
        cv.save()
        val pop = 0.6f + 0.4f * back(t, 0.3f, 0.85f)
        cv.scale(pop, pop, W / 2f, 1000f)
        alpha(ease(t, 0.3f, 0.55f))
        cv.drawBitmap(main, 0f, 460f, paint)
        cv.restore()

        alpha(ease(t, 0.75f, 1.15f))
        cv.drawBitmap(title, 250f, 1520f + (1f - ease(t, 0.75f, 1.2f)) * 130f, paint)
        alpha(ease(t, 1.15f, 1.55f))
        cv.drawBitmap(name, 400f, 2370f, paint)

        // glinsterende sterretjes
        for ((i, star) in STARS.withIndex()) {
            val p = 1f - kotlin.math.abs(t - (1.1f + i * 0.1f)) / 0.22f
            if (p <= 0f) continue
            glow.alpha = (p * 230).toInt()
            cv.save()
            cv.translate(star.first, star.second)
            for ((sx, sy) in SPARK) {
                cv.save()
                cv.scale(sx, sy)
                cv.drawCircle(0f, 0f, 1f, glow)
                cv.restore()
            }
            cv.restore()
        }
        cv.restore()

        if (!done) {
            if (t >= LENGTH) finish()
            postInvalidateOnAnimation()
        }
    }

    fun finish() {
        if (done) return
        done = true
        animate().alpha(0f).setDuration(250).withEndAction { (parent as? ViewGroup)?.removeView(this) }.start()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) finish()
        return true
    }

    companion object {
        const val W = 1449f
        const val H = 2576f
        const val FLOOR = 2140f
        const val VANISH = 1650f
        const val LENGTH = 2.1f
        val BG = Color.rgb(22, 19, 37)
        val STARS = listOf(362f to 637f, 472f to 560f, 885f to 512f, 1193f to 733f, 253f to 741f, 242f to 1450f, 1208f to 1448f)
        val SPARK = listOf(28f to 28f, 75f to 7f, 7f to 75f)
    }
}
