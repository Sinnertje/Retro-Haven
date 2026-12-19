package nl.ourhaven.retrohaven

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
 * zonder apart inloggen werkt.
 */
class PlayerActivity : AppCompatActivity() {
    private lateinit var web: WebView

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
        val baseHost = java.net.URI(base).host

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        web = WebView(this)
        web.setBackgroundColor(Color.BLACK)
        setContentView(web)

        WindowInsetsControllerCompat(window, web).apply {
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

        web.loadUrl("$base/rom/$romId/ejs")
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
        if (::web.isInitialized) {
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }
}
