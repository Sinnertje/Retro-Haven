package nl.ourhaven.retrohaven

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.net.HttpURLConnection
import java.net.URL

/**
 * Speelt een spel schermvullend in een webvenster (de EmulatorJS-speler van RomM).
 * Verzoeken naar de eigen server krijgen de sleutel van de gebruiker mee, zodat het venster
 * zonder apart inloggen werkt. Een eigen opstartscherm ligt eroverheen tot het spel draait.
 */
class PlayerActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private lateinit var overlay: View
    private val main = Handler(Looper.getMainLooper())
    private var overlayGone = false
    private var soundOn = true
    private var orientationChoice = 0 // 0 automatisch, 1 liggend, 2 rechtop
    private var startedAt = 0L

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val base = Store.base(this)
        val token = Store.token(this)
        val romId = intent.getIntExtra("romId", -1)
        if (token == null || romId < 0) {
            finish()
            return
        }
        val gameName = intent.getStringExtra("name") ?: ""
        val coverUrl = intent.getStringExtra("cover")
        val baseHost = java.net.URI(base).host

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        web = WebView(this)
        web.setBackgroundColor(Color.BLACK)
        root.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- opstartscherm ----
        overlay = buildOverlay(gameName, coverUrl, base, token)
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- klein menuknopje rechtsboven ----
        val menuBtn = TextView(this).apply {
            text = "⋮"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundBg(Color.argb(110, 0, 0, 0), dp(20).toFloat())
            alpha = 0.7f
            setOnClickListener { showMenu() }
        }
        root.addView(menuBtn, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(10), dp(10), 0)
        })

        setContentView(root)

        WindowInsetsControllerCompat(window, root).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }

        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            // Zodra de spelpagina geladen is: de Play-knop van RomM zelf indrukken (een keer, maximaal 20 seconden zoeken).
            override fun onPageFinished(view: WebView, url: String?) {
                if (url == null || !url.contains("/ejs")) return
                view.evaluateJavascript(
                    """
                    (function() {
                      if (window.__retroAutoPlay) return;
                      window.__retroAutoPlay = true;
                      var tries = 0;
                      var timer = setInterval(function() {
                        tries++;
                        var btns = document.querySelectorAll('button');
                        for (var i = 0; i < btns.length; i++) {
                          var t = (btns[i].innerText || '').trim().toLowerCase();
                          if (t === 'play') { btns[i].click(); clearInterval(timer); return; }
                        }
                        if (tries > 40) clearInterval(timer);
                      }, 500);
                    })();
                    """.trimIndent(),
                    null
                )
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (request.method != "GET") return null
                val u = request.url
                if (u.scheme != "https" || u.host != baseHost) return null
                return try {
                    val c = URL(u.toString()).openConnection() as HttpURLConnection
                    c.connectTimeout = 15000
                    c.readTimeout = 60000
                    for ((k, v) in request.requestHeaders) {
                        // Accept-Encoding laten we aan Android over, anders komt er ingepakte data terug.
                        if (k.equals("Authorization", true) || k.equals("Accept-Encoding", true)) continue
                        c.setRequestProperty(k, v)
                    }
                    c.setRequestProperty("Authorization", "Bearer $token")
                    val code = c.responseCode
                    if (code in 300..399) return null
                    val stream = if (code < 400) c.inputStream else (c.errorStream ?: return null)
                    val ct = c.contentType ?: "application/octet-stream"
                    val mime = ct.substringBefore(';').trim()
                    val enc = Regex("charset=([^;]+)", RegexOption.IGNORE_CASE).find(ct)?.groupValues?.get(1)?.trim()
                    val skip = setOf("content-type", "content-encoding", "content-length", "transfer-encoding", "set-cookie")
                    val headers = HashMap<String, String>()
                    for ((k, v) in c.headerFields) {
                        if (k == null || v == null || k.lowercase() in skip) continue
                        headers[k] = v.joinToString(",")
                    }
                    val reason = c.responseMessage?.takeIf { it.isNotBlank() } ?: "OK"
                    WebResourceResponse(mime, enc, code, reason, headers, stream)
                } catch (e: Exception) {
                    null
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                AlertDialog.Builder(this@PlayerActivity)
                    .setMessage("Spel afsluiten?")
                    .setPositiveButton("Afsluiten") { _, _ -> finish() }
                    .setNegativeButton("Verder spelen", null)
                    .show()
            }
        })

        startedAt = System.currentTimeMillis()
        web.loadUrl("$base/rom/$romId/ejs")
        main.postDelayed(checkStarted, 1000)
    }

    private fun buildOverlay(name: String, cover: String?, base: String, token: String): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            isClickable = true
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = roundBg(C.CARD, dp(14).toFloat())
            roundClip(dp(14).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(130), dp(176)).apply { bottomMargin = dp(16) }
        }
        Img.load(img, cover, base, token)
        col.addView(img)
        col.addView(TextView(this).apply {
            text = name
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(C.TEXT)
            gravity = Gravity.CENTER
            maxLines = 2
        })
        col.addView(ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(C.ORANGE)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { topMargin = dp(18) }
        })
        col.addView(TextView(this).apply {
            text = "Spel laden..."
            textSize = 14f
            setTextColor(C.MUTED)
            setPadding(0, dp(8), 0, 0)
        })
        return col
    }

    /** Kijkt elke seconde of het spel draait (er staat dan een beeld op de pagina); daarna verdwijnt het opstartscherm. */
    private val checkStarted = object : Runnable {
        override fun run() {
            if (overlayGone || isFinishing) return
            val waited = System.currentTimeMillis() - startedAt
            web.evaluateJavascript(
                "(function(){var c=document.querySelector('canvas');return !!(c && c.width>0 && c.offsetParent!==null);})()"
            ) { result ->
                if (result == "true" || waited > 30000) hideOverlay() else main.postDelayed(this, 700)
            }
        }
    }

    private fun hideOverlay() {
        if (overlayGone) return
        overlayGone = true
        overlay.animate().alpha(0f).setDuration(300).withEndAction { overlay.visibility = View.GONE }.start()
    }

    // ---------- menu ----------

    private fun showMenu() {
        val orientationName = when (orientationChoice) {
            1 -> "Liggend"
            2 -> "Rechtop"
            else -> "Automatisch"
        }
        val items = arrayOf(
            "Geluid: " + if (soundOn) "aan (tik om uit te zetten)" else "uit (tik om aan te zetten)",
            "Scherm: $orientationName (tik om te wisselen)",
            "Spel afsluiten"
        )
        AlertDialog.Builder(this)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> toggleSound()
                    1 -> nextOrientation()
                    2 -> finish()
                }
            }
            .show()
    }

    private fun toggleSound() {
        soundOn = !soundOn
        val v = if (soundOn) 1 else 0
        web.evaluateJavascript(
            """
            (function(v) {
              try { if (window.EJS_emulator && EJS_emulator.setVolume) EJS_emulator.setVolume(v); } catch (e) {}
              document.querySelectorAll('audio,video').forEach(function(m) { m.muted = (v === 0); });
            })($v);
            """.trimIndent(),
            null
        )
    }

    private fun nextOrientation() {
        orientationChoice = (orientationChoice + 1) % 3
        requestedOrientation = when (orientationChoice) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_USER
        }
    }

    override fun onPause() {
        super.onPause()
        web.onPause()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (::web.isInitialized) {
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }
}
