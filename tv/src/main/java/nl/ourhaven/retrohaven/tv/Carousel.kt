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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * De systemen als draaimolen van schuine banen. Links/rechts kiest, A opent.
 * De tekeningen zijn de "Outline System Artwork" van Art Book Next (zie Instellingen > Credits).
 */
class Carousel(
    context: Context,
    private val platforms: List<Platform>,
    start: Int,
    private val hint: String,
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
        // Alles is een deel van de schermhoogte, zodat het op elke tv hetzelfde is.
        val s = height.toFloat()
        val centre = width / 2f
        val middle = s * 0.417f

        // Zachte gloed in de kleur van het gekozen systeem.
        val chosen = bitmap(platforms[selected])
        val colour = chosen.getPixel(chosen.width / 2, chosen.height / 4)
        glow.shader = RadialGradient(
            centre, middle, s * 0.75f,
            Color.argb(90, Color.red(colour), Color.green(colour), Color.blue(colour)),
            Color.argb(0, Color.red(colour), Color.green(colour), Color.blue(colour)),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), s, glow)

        for (i in platforms.indices) {
            val away = i - position
            val far = abs(away)
            if (far > 5f) continue
            val h = s * step(HEIGHTS, far)
            val w = h * 454f / 1080f
            val x = centre + sign(away) * s * (min(far, 1f) * 0.306f + max(far - 1f, 0f) * 0.194f)
            if (x + w / 2 < 0 || x - w / 2 > width) continue
            val light = (255 * (1f - step(SHADE, far))).toInt()
            picture.colorFilter = if (light >= 255) null else LightingColorFilter(Color.rgb(light, light, light), 0)
            val bmp = bitmap(platforms[i])
            src.set(0, 0, bmp.width, bmp.height)
            dst.set(x - w / 2, middle - h / 2, x + w / 2, middle + h / 2)
            canvas.drawBitmap(bmp, src, dst, picture)
        }

        val p = platforms[selected]
        text.typeface = Typeface.DEFAULT_BOLD
        text.color = if (isFocused) Tv.TEXT else Tv.MUTED
        text.textSize = s * 0.056f
        canvas.drawText(p.name, centre, s * 0.868f, text)
        text.typeface = Typeface.DEFAULT
        text.color = Tv.ACCENT
        text.textSize = s * 0.031f
        canvas.drawText("${p.count} games", centre, s * 0.917f, text)
        text.color = Tv.MUTED
        text.textSize = s * 0.024f
        canvas.drawText(hint, centre, s * 0.972f, text)

        if (position != selected.toFloat()) {
            val diff = selected - position
            position = if (abs(diff) < 0.01f) selected.toFloat() else position + diff * 0.25f
            postInvalidateOnAnimation()
        }
    }

    /** Waarde voor een baan op afstand [far] van het midden, vloeiend tussen de stappen. */
    private fun step(values: FloatArray, far: Float): Float {
        val i = far.toInt()
        if (i >= values.size - 1) return values.last()
        return values[i] + (values[i + 1] - values[i]) * (far - i)
    }

    private companion object {
        val HEIGHTS = floatArrayOf(0.75f, 0.625f, 0.569f, 0.514f)
        val SHADE = floatArrayOf(0f, 0.35f, 0.5f, 0.65f)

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
