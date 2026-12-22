package nl.ourhaven.retrohaven

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Kort filmpje van de game, zonder geluid. Eerst staat er een screenshot; na een tel start het filmpje.
 * Er staat altijd maar een filmpje in de tijdelijke opslag.
 */
class Preview(c: Context, private val url: String, private val base: String, private val token: String, still: String?) :
    FrameLayout(c), TextureView.SurfaceTextureListener {
    private val texture = TextureView(c)
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var file: File? = null
    private var wanted = false
    private var loading = false
    private val begin = Runnable { load() }

    init {
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(android.graphics.Color.parseColor("#15122A"))
            cornerRadius = c.dp(10).toFloat()
        }
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true
        val image = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        addView(image, LayoutParams(-1, -1))
        if (still != null) Img.load(image, still, base, token)
        texture.surfaceTextureListener = this
        texture.alpha = 0f
        addView(texture, LayoutParams(-1, -1))
    }

    fun start() {
        wanted = true
        main.removeCallbacks(begin)
        main.postDelayed(begin, 1000)
    }

    fun stop() {
        wanted = false
        main.removeCallbacks(begin)
        player?.release()
        player = null
        texture.alpha = 0f
    }

    /** Helemaal klaar: ook de ophaaldraad mag stoppen. */
    fun release() {
        stop()
        io.shutdown()
    }

    private fun load() {
        if (file != null) { play(); return }
        if (loading) return
        loading = true
        val dir = context.cacheDir
        io.execute {
            val got = try {
                val target = File(dir, "preview.mp4")
                val con = URL(url).openConnection() as HttpURLConnection
                con.connectTimeout = 15000
                con.readTimeout = 30000
                if (url.startsWith(base)) con.setRequestProperty("Authorization", "Bearer $token")
                if (con.responseCode in 200..299) {
                    con.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
                    target
                } else null
            } catch (e: Exception) {
                null
            }
            main.post {
                loading = false
                file = got
                play()
            }
        }
    }

    private fun play() {
        val source = file ?: return
        val target = surface ?: return
        if (!wanted || player != null) return
        val next = MediaPlayer()
        player = next
        try {
            next.setDataSource(source.absolutePath)
            next.setSurface(target)
            next.setVolume(0f, 0f)
            next.isLooping = true
            next.setOnVideoSizeChangedListener { _, w, h -> fit(w, h) }
            next.setOnPreparedListener {
                it.start()
                texture.animate().alpha(1f).setDuration(300).start()
            }
            next.setOnErrorListener { _, _, _ -> texture.visibility = View.INVISIBLE; true }
            next.prepareAsync()
        } catch (e: Exception) {
            stop()
        }
    }

    /** Vult het vak zonder het beeld uit te rekken. */
    private fun fit(w: Int, h: Int) {
        if (w <= 0 || h <= 0 || width <= 0 || height <= 0) return
        val scale = maxOf(width.toFloat() / w, height.toFloat() / h)
        val m = Matrix()
        m.setScale(w * scale / width, h * scale / height, width / 2f, height / 2f)
        texture.setTransform(m)
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        surface = Surface(st)
        play()
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        player?.release()
        player = null
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
}
