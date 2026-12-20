package nl.ourhaven.retrohaven

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs

/** Lezer voor de pdf-handleiding van een game: scrollen, met twee vingers inzoomen, dubbel tikken om te zoomen. */
class ManualActivity : AppCompatActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val render = Executors.newSingleThreadExecutor()
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var file: File? = null
    private var sizes = IntArray(0)          // breedte, hoogte per pagina (2 getallen per pagina)
    private lateinit var rv: RecyclerView
    private lateinit var adapter: PageAdapter
    private lateinit var zoom: ZoomLayout
    private lateinit var pageLabel: TextView
    private lateinit var spinner: ProgressBar
    private var closed = false

    private val cache = object : LruCache<Int, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 5).toInt()) {
        override fun sizeOf(key: Int, value: Bitmap) = value.byteCount / 1024
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        Themes.bars(this)
        val romId = intent.getIntExtra("romId", -1)
        val url = intent.getStringExtra("url") ?: ""
        val name = intent.getStringExtra("name") ?: "Manual"

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(C.BG)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        fun barBtn(t: String, action: () -> Unit) = TextView(this).apply {
            text = t
            textSize = 18f
            setTextColor(C.TEXT)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { action() }
        }
        bar.addView(barBtn("←") { finish() })
        bar.addView(TextView(this).apply {
            text = "$name · Manual"
            textSize = 15f
            setTypeface(C.BODY, Typeface.BOLD)
            setTextColor(C.TEXT)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        bar.addView(barBtn("↗") {
            val f = file
            if (f != null) Manual.showExternal(this, f) else Toast.makeText(this, "Still loading", Toast.LENGTH_SHORT).show()
        })

        rv = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@ManualActivity)
            setBackgroundColor(Color.rgb(40, 40, 46))
            overScrollMode = View.OVER_SCROLL_NEVER
            setItemViewCacheSize(2)
        }
        adapter = PageAdapter()
        rv.adapter = adapter
        zoom = ZoomLayout(this)
        zoom.addView(rv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        pageLabel = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = roundBg(Color.argb(170, 0, 0, 0), dp(12).toFloat())
            visibility = View.GONE
        }
        spinner = ProgressBar(this).apply { isIndeterminate = true }
        val body = FrameLayout(this)
        body.addView(zoom, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        body.addView(pageLabel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(12), dp(14)) })
        body.addView(spinner, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.BG)
        }
        root.addView(bar)
        root.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(r: RecyclerView, dx: Int, dy: Int) {
                val lm = r.layoutManager as LinearLayoutManager
                val p = lm.findFirstVisibleItemPosition()
                if (p >= 0 && sizes.isNotEmpty()) pageLabel.text = "${p + 1} / ${sizes.size / 2}"
            }
        })

        val token = Store.token(this)
        val base = Store.base(this)
        if (romId < 0 || url.isBlank()) {
            Toast.makeText(this, "No manual found", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        Manual.get(this, romId, url, base, token) { f, err ->
            if (closed) return@get
            if (f == null) {
                spinner.visibility = View.GONE
                Toast.makeText(this, "Couldn't get the manual: $err", Toast.LENGTH_LONG).show()
                finish()
                return@get
            }
            file = f
            render.execute { openPdf(f) }
        }
    }

    private fun openPdf(f: File) {
        try {
            val d = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
            val r = PdfRenderer(d)
            val n = r.pageCount
            val s = IntArray(n * 2)
            for (i in 0 until n) {
                val p = r.openPage(i)
                s[i * 2] = p.width
                s[i * 2 + 1] = p.height
                p.close()
            }
            main.post {
                if (closed) {
                    try { r.close(); d.close() } catch (e: Exception) { }
                    return@post
                }
                pfd = d
                renderer = r
                sizes = s
                spinner.visibility = View.GONE
                pageLabel.text = "1 / $n"
                pageLabel.visibility = View.VISIBLE
                adapter.notifyDataSetChanged()
            }
        } catch (e: Exception) {
            main.post {
                if (closed) return@post
                spinner.visibility = View.GONE
                Toast.makeText(this, "This PDF can't be opened: ${e.message}", Toast.LENGTH_LONG).show()
                file?.let { Manual.showExternal(this, it) }
            }
        }
    }

    private fun pageWidthPx(): Int = resources.displayMetrics.widthPixels

    private inner class PageAdapter : RecyclerView.Adapter<PageHolder>() {
        override fun getItemCount() = sizes.size / 2

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val iv = ImageView(parent.context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setBackgroundColor(Color.WHITE)
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(400))
            }
            return PageHolder(iv)
        }

        override fun onBindViewHolder(h: PageHolder, position: Int) {
            val w = sizes[position * 2].coerceAtLeast(1)
            val ph = sizes[position * 2 + 1].coerceAtLeast(1)
            val vw = pageWidthPx()
            val vh = (vw.toLong() * ph / w).toInt()
            val lp = h.iv.layoutParams as RecyclerView.LayoutParams
            lp.height = vh
            lp.bottomMargin = dp(6)
            h.iv.layoutParams = lp
            h.pos = position
            val cached = cache.get(position)
            if (cached != null) {
                h.iv.setImageBitmap(cached)
                return
            }
            h.iv.setImageBitmap(null)
            val bw = (vw * 2).coerceAtMost(1700)
            val bh = (bw.toLong() * ph / w).toInt()
            render.execute {
                if (closed) return@execute
                val r = renderer ?: return@execute
                try {
                    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    val page = r.openPage(position)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    cache.put(position, bmp)
                    main.post { if (!closed && h.pos == position) h.iv.setImageBitmap(bmp) }
                } catch (e: Exception) {
                    // pagina niet te tekenen: blijft wit
                }
            }
        }
    }

    private class PageHolder(val iv: ImageView) : RecyclerView.ViewHolder(iv) {
        var pos = -1
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        cache.evictAll()
        zoom.reset()
        adapter.notifyDataSetChanged()
    }

    override fun onDestroy() {
        closed = true
        main.removeCallbacksAndMessages(null)
        val r = renderer
        val d = pfd
        renderer = null
        pfd = null
        // sluiten op de teken-draad, zodat er geen pagina meer bezig is
        render.execute {
            try { r?.close() } catch (e: Exception) { }
            try { d?.close() } catch (e: Exception) { }
        }
        render.shutdown()
        super.onDestroy()
    }
}

/** Laat de inhoud met twee vingers in- en uitzoomen, schuift zijwaarts als je ingezoomd bent, en dubbel tikken zoomt. */
class ZoomLayout(context: android.content.Context) : FrameLayout(context) {
    private var scale = 1f
    private var tx = 0f
    private var ty = 0f
    private var panning = false
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoomTo(scale * d.scaleFactor, d.focusX, d.focusY)
            return true
        }
    })
    private val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (scale > 1.05f) zoomTo(1f, e.x, e.y) else zoomTo(2.5f, e.x, e.y)
            return true
        }
    })

    private fun child(): View? = if (childCount > 0) getChildAt(0) else null

    private fun zoomTo(target: Float, fx: Float, fy: Float) {
        val s2 = target.coerceIn(1f, 4f)
        val ratio = s2 / scale
        tx = fx - (fx - tx) * ratio
        ty = fy - (fy - ty) * ratio
        scale = s2
        apply()
    }

    private fun apply() {
        val c = child() ?: return
        tx = tx.coerceIn(width - width * scale, 0f)
        ty = ty.coerceIn(height - height * scale, 0f)
        c.pivotX = 0f
        c.pivotY = 0f
        c.scaleX = scale
        c.scaleY = scale
        c.translationX = tx
        c.translationY = ty
    }

    fun reset() {
        scale = 1f
        tx = 0f
        ty = 0f
        apply()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        scaler.onTouchEvent(ev)
        taps.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                panning = false
                downX = ev.x
                downY = ev.y
                lastX = ev.x
            }
            MotionEvent.ACTION_MOVE -> if (ev.pointerCount == 1 && scale > 1.01f) {
                if (!panning && abs(ev.x - downX) > slop && abs(ev.x - downX) > abs(ev.y - downY) * 1.5f) {
                    panning = true
                    lastX = ev.x
                }
                if (panning) {
                    tx += ev.x - lastX
                    lastX = ev.x
                    apply()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> panning = false
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean =
        panning || scaler.isInProgress || ev.pointerCount > 1

    override fun onTouchEvent(ev: MotionEvent): Boolean = true
}
