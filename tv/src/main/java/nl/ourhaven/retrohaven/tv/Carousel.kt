package nl.ourhaven.retrohaven.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import nl.ourhaven.retrohaven.Platform
import nl.ourhaven.retrohaven.Store
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max

/**
 * De systemen als schermvullende platen. Links/rechts bladert, A opent.
 * De plaat komt van de eigen server (RomM-map resources/system-art/<systeem>.jpg), ze zitten niet in de app.
 * Heeft een systeem geen plaat, dan komt er een lijntekening van Art Book Next (zie Instellingen > Credits).
 */
class Carousel(
    context: Context,
    private val platforms: List<Platform>,
    start: Int,
    private val hint: (Int) -> String,
    private val onSelect: (Int) -> Unit,
    private val onOpen: (Platform) -> Unit
) : View(context) {
    private var selected = start.coerceIn(0, platforms.size - 1)
    /** Waar we nu staan; schuift in stapjes naar [selected]. */
    private var position = selected.toFloat()
    /** Kleur per systeem, ook nog bekend als de plaat al uit het geheugen is. */
    private val colors = HashMap<String, Int>()

    /** Alleen de laatst gebruikte platen blijven in het geheugen. */
    private val pictures = object : java.util.LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 4
    }
    private val loading = HashSet<String>()
    private val drawings = HashMap<Int, Bitmap>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val src = Rect()
    private val dst = RectF()

    init {
        isFocusable = true
        isClickable = true
        setOnClickListener { onOpen(platforms[selected]) }
    }

    /** Geef het geheugen van de platen vrij, bijvoorbeeld zolang er een game draait. */
    fun release() {
        pictures.clear()
    }

    private fun want(p: Platform) {
        val slug = p.slug
        if (slug.isBlank() || slug in missing || pictures.containsKey(slug) || !loading.add(slug)) return
        val base = Store.base(context)
        val token = Store.token(context)
        io.execute {
            val bmp = try {
                val c = URL("$base/assets/romm/resources/system-art/$slug.jpg").openConnection() as HttpURLConnection
                c.connectTimeout = 10000
                c.readTimeout = 20000
                if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
                if (c.responseCode in 200..299) c.inputStream.use { BitmapFactory.decodeStream(it) } else null
            } catch (e: Exception) {
                null
            }
            main.post {
                loading.remove(slug)
                if (bmp != null) pictures[slug] = bmp else missing.add(slug)
                invalidate()
            }
        }
    }

    /** De achtergrondkleur van systeem [i]: de linkerrand van de plaat, net als op de telefoon. */
    fun color(i: Int): Int? {
        val p = platforms.getOrNull(i) ?: return null
        colors[p.slug]?.let { return it }
        pictures[p.slug]?.let { bmp -> return bmp.getPixel(2, bmp.height / 2).also { colors[p.slug] = it } }
        val art = drawing(p)
        return art.getPixel(art.width / 2, art.height / 4)
    }

    private fun drawing(p: Platform): Bitmap {
        val id = ART[p.slug] ?: R.drawable.art_default
        return drawings.getOrPut(id) {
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
        if (next >= 0 && next < platforms.size) {
            selected = next
            onSelect(next)
            invalidate()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        if (platforms.isEmpty()) return
        for (i in max(0, selected - 1)..minOf(platforms.size - 1, selected + 1)) want(platforms[i])
        for (i in platforms.indices) {
            val away = i - position
            if (abs(away) < 1f) page(canvas, i, away * width)
        }

        val s = height.toFloat()
        text.textAlign = Paint.Align.CENTER
        text.typeface = Typeface.DEFAULT
        text.color = Color.argb(220, 255, 255, 255)
        text.textSize = s * 0.026f
        canvas.drawText(hint(selected), width / 2f, s * 0.965f, text)

        if (position != selected.toFloat()) {
            val diff = selected - position
            position = if (abs(diff) < 0.005f) selected.toFloat() else position + diff * 0.25f
            postInvalidateOnAnimation()
        }
    }

    /** Eén systeem, [offset] pixels opzij geschoven. */
    private fun page(canvas: Canvas, i: Int, offset: Float) {
        val p = platforms[i]
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.save()
        canvas.translate(offset, 0f)
        canvas.clipRect(0f, 0f, w, h)
        val picture = pictures[p.slug]
        val textX: Float
        if (picture != null) {
            // Schermvullend; wat niet past valt links en rechts even veel weg.
            val scale = max(w / picture.width, h / picture.height)
            val pw = picture.width * scale
            val ph = picture.height * scale
            dst.set((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2)
            src.set(0, 0, picture.width, picture.height)
            canvas.drawBitmap(picture, src, dst, paint)
            textX = dst.left + pw * 0.13f
        } else {
            val art = drawing(p)
            val colour = art.getPixel(art.width / 2, art.height / 4)
            canvas.drawColor(colour)
            val aw = h * art.width / art.height
            src.set(0, 0, art.width, art.height)
            dst.set(w * 0.62f, 0f, w * 0.62f + aw, h)
            canvas.drawBitmap(art, src, dst, paint)
            textX = w * 0.1f
            text.textAlign = Paint.Align.LEFT
            text.typeface = Typeface.DEFAULT_BOLD
            text.color = Color.WHITE
            text.textSize = h * 0.075f
            // Lange namen over twee regels.
            var line = ""
            var y = h * 0.42f
            for (word in p.name.split(" ")) {
                val longer = if (line.isEmpty()) word else "$line $word"
                if (line.isNotEmpty() && text.measureText(longer) > w * 0.45f) {
                    canvas.drawText(line, textX, y, text)
                    y += h * 0.085f
                    line = word
                } else line = longer
            }
            canvas.drawText(line, textX, y, text)
        }
        text.textAlign = Paint.Align.LEFT
        text.typeface = Typeface.DEFAULT_BOLD
        text.color = Color.WHITE
        text.textSize = h * 0.033f
        canvas.drawText("${p.count} games  \u2022  ${i + 1} / ${platforms.size}", textX, h * 0.72f, text)
        canvas.restore()
    }

    private companion object {
        val io = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
        /** Systemen zonder plaat op de server; bij de volgende start wordt weer gekeken. */
        val missing = HashSet<String>()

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
