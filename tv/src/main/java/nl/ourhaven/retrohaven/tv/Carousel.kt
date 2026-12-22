package nl.ourhaven.retrohaven.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.KeyEvent
import android.view.View
import nl.ourhaven.retrohaven.Platform
import nl.ourhaven.retrohaven.dp
import kotlin.math.abs
import kotlin.math.min

/**
 * De systemen als draaimolen van schuine banen. Links/rechts kiest, A opent.
 * De tekeningen zijn de "Outline System Artwork" van Art Book Next (zie Instellingen > Credits).
 */
class Carousel(
    context: Context,
    private val platforms: List<Platform>,
    start: Int,
    private val onSelect: (Int) -> Unit,
    private val onOpen: (Platform) -> Unit
) : View(context) {
    private var selected = start.coerceIn(0, platforms.size - 1)
    /** Waar de molen nu staat; schuift in stapjes naar [selected]. */
    private var position = selected.toFloat()

    private val art = HashMap<Int, Bitmap>()
    private val picture = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val src = Rect()
    private val dst = RectF()

    init {
        isFocusable = true
        isClickable = true
        setOnClickListener { onOpen(platforms[selected]) }
    }

    private fun bitmap(p: Platform): Bitmap {
        val id = ART[p.slug] ?: R.drawable.art_default
        return art.getOrPut(id) {
            BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val step = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
            else -> return super.onKeyDown(keyCode, event)
        }
        val next = selected + step
        // Bij het eerste systeem gaat links door naar het menu.
        if (next < 0) return super.onKeyDown(keyCode, event)
        if (next < platforms.size) {
            selected = next
            onSelect(next)
            invalidate()
        }
        return true
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (platforms.isEmpty()) return
        val d = resources.displayMetrics.density
        val centre = width / 2f
        val panels = 260 * d

        // Zachte gloed in de kleur van het gekozen systeem.
        val chosen = bitmap(platforms[selected])
        val colour = chosen.getPixel(chosen.width / 2, chosen.height / 4)
        val radius = 220 * d
        glow.shader = RadialGradient(
            centre, panels / 2, radius,
            Color.argb(110, Color.red(colour), Color.green(colour), Color.blue(colour)),
            Color.argb(0, Color.red(colour), Color.green(colour), Color.blue(colour)),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glow)

        for (i in platforms.indices) {
            val away = i - position
            val far = abs(away)
            if (far > 7f) continue
            val h = panels - min(far, 4f) * 24 * d
            val w = h * 454f / 1080f
            // Iets extra ruimte rond de gekozen baan.
            val x = centre + away * 76 * d + away.coerceIn(-1f, 1f) * 12 * d
            if (x + w / 2 < 0 || x - w / 2 > width) continue
            val bmp = bitmap(platforms[i])
            val light = (255 * (1f - min(far, 3f) * if (far < 1f) 0.4f else 0.2f)).toInt().coerceIn(90, 255)
            picture.colorFilter = if (light >= 255) null else LightingColorFilter(Color.rgb(light, light, light), 0)
            src.set(0, 0, bmp.width, bmp.height)
            dst.set(x - w / 2, (panels - h) / 2, x + w / 2, (panels + h) / 2)
            canvas.drawBitmap(bmp, src, dst, picture)
        }

        val p = platforms[selected]
        text.typeface = Typeface.DEFAULT_BOLD
        text.color = if (isFocused) Tv.TEXT else Tv.MUTED
        text.textSize = 22 * d
        canvas.drawText(p.name, centre, panels + 34 * d, text)
        text.typeface = Typeface.DEFAULT
        text.color = Tv.ACCENT
        text.textSize = 15 * d
        canvas.drawText("${p.count} games", centre, panels + 58 * d, text)

        if (position != selected.toFloat()) {
            val diff = selected - position
            position = if (abs(diff) < 0.01f) selected.toFloat() else position + diff * 0.25f
            postInvalidateOnAnimation()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.dp(328))
    }

    private companion object {
        /** RomM-naam van een systeem naar de tekening. */
        val ART = mapOf(
        "3do" to R.drawable.art_3do,
        "amiga" to R.drawable.art_amiga,
        "amiga-cd32" to R.drawable.art_amiga,
        "arcade" to R.drawable.art_arcade,
        "atari2600" to R.drawable.art_atari2600,
        "atari5200" to R.drawable.art_atari5200,
        "atari7800" to R.drawable.art_atari7800,
        "atarijaguar" to R.drawable.art_atarijaguar,
        "atarilynx" to R.drawable.art_atarilynx,
        "c64" to R.drawable.art_c64,
        "colecovision" to R.drawable.art_colecovision,
        "dc" to R.drawable.art_dreamcast,
        "dreamcast" to R.drawable.art_dreamcast,
        "gamegear" to R.drawable.art_gamegear,
        "gb" to R.drawable.art_gb,
        "gba" to R.drawable.art_gba,
        "gbc" to R.drawable.art_gbc,
        "genesis" to R.drawable.art_genesis,
        "genesis-slash-megadrive" to R.drawable.art_megadrive,
        "jaguar" to R.drawable.art_atarijaguar,
        "lynx" to R.drawable.art_atarilynx,
        "mastersystem" to R.drawable.art_mastersystem,
        "megadrive" to R.drawable.art_megadrive,
        "n64" to R.drawable.art_n64,
        "nds" to R.drawable.art_nds,
        "neo-geo-pocket" to R.drawable.art_ngp,
        "neo-geo-pocket-color" to R.drawable.art_ngpc,
        "neogeo" to R.drawable.art_neogeo,
        "neogeoaes" to R.drawable.art_neogeo,
        "neogeomvs" to R.drawable.art_neogeo,
        "nes" to R.drawable.art_nes,
        "ngp" to R.drawable.art_ngp,
        "ngpc" to R.drawable.art_ngpc,
        "pcengine" to R.drawable.art_pcengine,
        "psp" to R.drawable.art_psp,
        "psx" to R.drawable.art_psx,
        "saturn" to R.drawable.art_saturn,
        "sega32" to R.drawable.art_sega32x,
        "sega32x" to R.drawable.art_sega32x,
        "segacd" to R.drawable.art_segacd,
        "sg-1000" to R.drawable.art_sg1000,
        "sg1000" to R.drawable.art_sg1000,
        "sms" to R.drawable.art_mastersystem,
        "snes" to R.drawable.art_snes,
        "tg16" to R.drawable.art_pcengine,
        "turbografx-16--1" to R.drawable.art_pcengine,
        "wonderswan" to R.drawable.art_wonderswan,
        "wonderswan-color" to R.drawable.art_wonderswancolor,
        "wonderswancolor" to R.drawable.art_wonderswancolor
        )
    }
}
