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
import android.widget.Toast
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
    private var romId = -1
    private var hintShown = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.load(this)
        super.onCreate(savedInstanceState)

        val base = Store.base(this)
        val token = Store.token(this)
        romId = intent.getIntExtra("romId", -1)
        if (token == null || romId < 0) {
            finish()
            return
        }
        val gameName = intent.getStringExtra("name") ?: ""
        val coverUrl = intent.getStringExtra("cover")
        val baseHost = java.net.URI(base).host
        // Staat er al een bewaarstand? Dan drukken we niet zelf op Play, zodat de keuzelijst van RomM zichtbaar blijft.
        val hasSave = if (intent.hasExtra("hasSave")) intent.getBooleanExtra("hasSave", false) else Local.hasSave(this, romId)

        if (savedInstanceState == null) {
            Local.addRecent(this, Game(romId, gameName, coverUrl, intent.getIntExtra("pid", -1)))
            ContinueWidget.refresh(this)
            Shortcuts.update(this)
        }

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
                if (hasSave) {
                    if (!hintShown) {
                        hintShown = true
                        Toast.makeText(this@PlayerActivity, "Pick a saved state (or a new game) and tap Play", Toast.LENGTH_LONG).show()
                        main.postDelayed({ hideOverlay() }, 700)
                    }
                    return
                }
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
                    .setMessage("Quit the game?")
                    .setPositiveButton("Quit") { _, _ -> finish() }
                    .setNegativeButton("Keep playing", null)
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
            if (C.FANTASY) {
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.parseColor("#06100A"), Color.parseColor("#143020"), Color.parseColor("#06100A"))
                )
            } else {
                setBackgroundColor(Color.BLACK)
            }
            isClickable = true
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        if (C.FANTASY) {
            col.addView(TextView(this).apply {
                text = "🌲   🏰   🌲"
                textSize = 28f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(16))
            })
        }
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = roundBg(C.CARD, dp(14).toFloat())
            roundClip(dp(14).toFloat())
            coverEffects()
            layoutParams = LinearLayout.LayoutParams(dp(130), dp(176)).apply { bottomMargin = dp(16) }
        }
        Img.load(img, cover, base, token)
        col.addView(img)
        col.addView(TextView(this).apply {
            text = name
            heading(18f)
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
            text = T.loading()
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
            1 -> "Landscape"
            2 -> "Portrait"
            else -> "Auto"
        }
        val items = arrayOf(
            "Sound: " + if (soundOn) "on (tap to turn off)" else "off (tap to turn on)",
            "Screen: $orientationName (tap to change)",
            "💾  Save state",
            "⏪  Load latest state",
            "DS screen layout...",
            "Quit game"
        )
        AlertDialog.Builder(this)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> toggleSound()
                    1 -> nextOrientation()
                    2 -> clickEmulatorButton("save", "Saving state")
                    3 -> clickEmulatorButton("load", "Loading latest state")
                    4 -> showDsLayout()
                    5 -> finish()
                }
            }
            .show()
    }

    /** Drukt op een knop van de speler zelf (Save State / Load Latest State). Dit hangt af van hoe RomM de pagina opbouwt. */
    private fun clickEmulatorButton(kind: String, okText: String) {
        val wants = if (kind == "save") "['save state','savestate']" else "['load latest','load state','loadstate']"
        val js = """
            (function() {
              function norm(s) { return (s || '').toLowerCase().replace(/\s+/g, ' ').trim(); }
              var all = document.querySelectorAll('button,[role=button],.ejs_menu_button,[data-btn]');
              var wants = __WANTS__;
              for (var w = 0; w < wants.length; w++) {
                for (var i = 0; i < all.length; i++) {
                  var el = all[i];
                  var t = norm(el.innerText || el.textContent) + ' ' + norm(el.getAttribute('title')) + ' ' +
                          norm(el.getAttribute('aria-label')) + ' ' + norm(el.getAttribute('data-btn'));
                  if (t.indexOf(wants[w]) >= 0) { el.click(); return 'ok'; }
                }
              }
              return 'none';
            })();
        """.trimIndent().replace("__WANTS__", wants)
        web.evaluateJavascript(js) { r ->
            val ok = r?.contains("ok") == true
            Toast.makeText(
                this,
                if (ok) okText else "Button not found. Use the player's own menu.",
                Toast.LENGTH_SHORT
            ).show()
            if (ok && kind == "save") Local.setHasSave(this, romId, true)
        }
    }

    /** Wisselt de schermindeling van Nintendo DS-games (twee schermen boven elkaar, naast elkaar, of een enkel scherm). */
    private fun showDsLayout() {
        val names = arrayOf("Top and bottom", "Side by side", "Top screen only", "Bottom screen only")
        val values = arrayOf("Top/Bottom", "Left/Right", "Top Only", "Bottom Only")
        AlertDialog.Builder(this)
            .setTitle("DS screen layout")
            .setItems(names) { _, which ->
                val js = """
                    (function(v) {
                      try {
                        if (window.EJS_emulator && EJS_emulator.changeSettingOption) {
                          EJS_emulator.changeSettingOption('melonds_screen_layout', v);
                          return 'ok';
                        }
                      } catch (e) {}
                      return 'none';
                    })('${values[which]}');
                """.trimIndent()
                web.evaluateJavascript(js) { r ->
                    val ok = r?.contains("ok") == true
                    Toast.makeText(
                        this,
                        if (ok) "Screen layout changed" else "That didn't work. Try the player's own settings menu.",
                        Toast.LENGTH_SHORT
                    ).show()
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
