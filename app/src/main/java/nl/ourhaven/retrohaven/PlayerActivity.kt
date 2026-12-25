package nl.ourhaven.retrohaven

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.util.Base64
import java.io.File
import android.graphics.Bitmap
import android.graphics.Rect
import android.provider.MediaStore
import android.view.PixelCopy
import androidx.core.content.ContextCompat
import androidx.window.java.layout.WindowInfoTrackerCallbackAdapter
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.webkit.JavascriptInterface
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
    private val GB_COLORS = listOf("Gray", "Green", "Color")
    private lateinit var web: WebView
    private lateinit var overlay: View
    private val main = Handler(Looper.getMainLooper())
    private var overlayGone = false
    /** Pas waar als de emulator echt draait; tot die tijd staan onze knoppen niet over de pagina van RomM. */
    private var gameRunning = false
    /** Script met de gekozen emulator en BIOS; null = niets in te stellen. */
    private var playScript: String? = null
    private var slug = ""
    private var playReloaded = false
    /** Gekozen stand om vanaf verder te spelen: adres op de server, en het opgehaalde bestand. */
    private var resumeUrl: String? = null
    private var resumeReady = false
    private var resumeUntil = 0L
    private var soundOn = true
    private var orientationChoice = 0 // 0 automatisch, 1 liggend, 2 rechtop
    private var startedAt = 0L
    // ---- laadbalk op het opstartscherm ----
    private lateinit var loadBar: ProgressBar
    private lateinit var loadText: TextView
    private lateinit var loadInfo: TextView
    /** Grootte van het bestand dat nu binnenkomt (emulator, BIOS of game); 0 = onbekend. */
    @Volatile private var loadTotal = 0L
    private var loadState = ""
    private var romId = -1
    private var hintShown = false
    private var game: Game? = null
    private var tickStart = 0L
    private var fastForward = false
    private var quitting = false
    private lateinit var menuBtn: TextView
    private lateinit var controller: ControllerView
    private var padSpec: PadSpec? = null
    private lateinit var pauseView: View
    private lateinit var editBar: View
    private var editingButtons = false
    private var editingPad = false
    private var padGameScope = false
    private lateinit var padBar: LinearLayout
    private lateinit var padScopeBtn: TextView
    private lateinit var padGroupBtn: TextView
    private lateinit var padHideBtn: TextView
    private lateinit var padSelText: TextView
    private var gameTitle = ""
    private var foldTop = -1
    private var flexTop = -1
    private var tracker: WindowInfoTrackerCallbackAdapter? = null
    private val layoutListener = androidx.core.util.Consumer<WindowLayoutInfo> { info -> onLayoutInfo(info) }

    /** Kleine brug naar het webvenster: laat de telefoon trillen als een aanraakknop wordt ingedrukt. */
    /** Slot -1 is de stand die op de gamepagina is gekozen. */
    private fun slotFile(slot: Int): java.io.File =
        if (slot < 0) java.io.File(cacheDir, "resume.state") else Slots.state(this, romId, slot)

    /**
     * De nieuwste save state van deze game, of null als de opslag van het spel zelf nieuwer is (of er geen state is).
     * Bij afsluiten worden beide soms vlak na elkaar geschreven, daarom twee minuten speling.
     */
    private fun newestState(base: String, token: String): SaveItem? {
        val items = try { Api.saveItems(base, token, romId) } catch (e: Exception) { return null }
        val state = items.filter { it.kind == "state" && it.url != null }.maxByOrNull { it.sortKey } ?: return null
        val save = items.filter { it.kind == "save" }.maxByOrNull { it.sortKey } ?: return state
        val format = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
        fun time(i: SaveItem) = try { format.parse(i.sortKey.take(19))?.time } catch (e: Exception) { null }
        val a = time(state) ?: return null
        val b = time(save) ?: return state
        return if (a >= b - 120_000) state else null
    }

    /** Zet de gekozen stand in het draaiende spel. Even wachten, want RomM laadt na de start zelf ook nog iets. */
    private fun applyResume() {
        if (!resumeReady) return
        main.postDelayed({
            if (isFinishing) return@postDelayed
            web.evaluateJavascript(slotJsLoad.replace("%SLOT%", "-1")) { r ->
                Toast.makeText(
                    this,
                    if (r?.contains("ok") == true) "Continued from your state" else "Couldn't load that state",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }, 2500)
        resumeUntil = System.currentTimeMillis() + 6000
    }

    inner class Bridge {
        @JavascriptInterface
        fun vibrate() {
            try {
                val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
                    (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                } else {
                    getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                // duur en kracht allebei, want niet elke telefoon kan de kracht regelen
                v.vibrate(when (Local.getInt(this@PlayerActivity, "vib_strength", 1)) {
                    0 -> VibrationEffect.createOneShot(8, 70)
                    2 -> VibrationEffect.createOneShot(40, 255)
                    else -> VibrationEffect.createOneShot(14, VibrationEffect.DEFAULT_AMPLITUDE)
                })
            } catch (e: Exception) {
                // geen trilmotor: niets doen
            }
        }

        /** Deel van een spelstand uit het spel (base64); deel 0 begint een nieuw bestand. */
        @JavascriptInterface
        fun slotPart(slot: Int, i: Int, b64: String) {
            try {
                java.io.FileOutputStream(Slots.tmp(this@PlayerActivity, romId, slot), i > 0).use { it.write(Base64.decode(b64, Base64.DEFAULT)) }
            } catch (e: Exception) {
                // mislukt: slotDone ziet dat het bestand niet klopt
            }
        }

        @JavascriptInterface
        fun slotDone(slot: Int): Boolean {
            return try {
                val t = Slots.tmp(this@PlayerActivity, romId, slot)
                if (!t.exists() || t.length() == 0L) return false
                val f = Slots.state(this@PlayerActivity, romId, slot)
                f.delete()
                t.renameTo(f)
            } catch (e: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun slotChunks(slot: Int): Int {
            val f = slotFile(slot)
            if (!f.exists()) return 0
            return ((f.length() + Slots.CHUNK - 1) / Slots.CHUNK).toInt()
        }

        @JavascriptInterface
        fun slotRead(slot: Int, i: Int): String {
            return try {
                val f = slotFile(slot)
                java.io.RandomAccessFile(f, "r").use { r ->
                    r.seek(i.toLong() * Slots.CHUNK)
                    val len = minOf(Slots.CHUNK.toLong(), f.length() - i.toLong() * Slots.CHUNK).toInt()
                    val buf = ByteArray(len)
                    r.readFully(buf)
                    Base64.encodeToString(buf, Base64.NO_WRAP)
                }
            } catch (e: Exception) {
                ""
            }
        }
    }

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
        gameTitle = gameName
        val coverUrl = intent.getStringExtra("cover")
        val baseHost = java.net.URI(base).host
        // Alleen als er bewust om de RomM-pagina gevraagd is (hasSave), drukken we niet zelf op Play.
        resumeUrl = intent.getStringExtra("stateUrl")
        resumeUntil = Long.MAX_VALUE
        val hasSave = intent.getBooleanExtra("hasSave", false)

        game = Game(romId, gameName, coverUrl, intent.getIntExtra("pid", -1))
        if (savedInstanceState == null) {
            Local.addRecent(this, Game(romId, gameName, coverUrl, intent.getIntExtra("pid", -1)))
            if (Local.statusOf(this, romId) == 0) Local.setStatus(this, Game(romId, gameName, coverUrl, intent.getIntExtra("pid", -1)), 2, auto = true)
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
        web.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> web.post { applyDsView() } }
        root.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        controller = ControllerView(this) { idx, value ->
            if (idx == Pads.SWAP) dsSwap(value != 0) else sendInput(idx, value)
            if (idx < 16 && value == 1 && Local.getInt(this, "btn_vibrate", 1) == 1) Bridge().vibrate()
        }.apply { visibility = View.GONE }
        root.addView(controller, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(300), Gravity.BOTTOM))

        // ---- opstartscherm ----
        overlay = buildOverlay(gameName, coverUrl, base, token)
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- klein menuknopje rechtsboven ----
        menuBtn = TextView(this).apply {
            text = "⋮"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundBg(Color.argb(110, 0, 0, 0), dp(20).toFloat())
            alpha = 0.7f
            setOnClickListener { showMenu() }
        }
        root.addView(menuBtn, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(6), dp(10), 0)
        })
        menuBtn.alpha = 0.7f
        fun pill(label: String, action: () -> Unit) = TextView(this).apply {
            text = label
            textSize = 13f
            setTypeface(C.BODY, Typeface.BOLD)
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            background = roundBg(Color.WHITE, dp(16).toFloat())
            setPadding(dp(14), dp(6), dp(14), dp(6))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) }
            setOnClickListener { action() }
        }
        editBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(Color.argb(235, 20, 20, 28), dp(22).toFloat()).apply { setStroke(dp(1), C.ORANGE) }
            setPadding(dp(16), dp(6), dp(8), dp(6))
            visibility = View.GONE
            addView(TextView(this@PlayerActivity).apply {
                text = "Drag a button"
                textSize = 13f
                setTextColor(Color.WHITE)
            })
            addView(pill("−") { web.evaluateJavascript("window.__rhLayout&&window.__rhLayout.size(-0.1);", null) })
            addView(pill("+") { web.evaluateJavascript("window.__rhLayout&&window.__rhLayout.size(0.1);", null) })
            addView(pill("Reset") { web.evaluateJavascript("window.__rhLayout&&window.__rhLayout.reset();", null) })
            addView(pill("Done") { finishEditButtons() })
        }
        root.addView(editBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(8)
        })
        padBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(Color.argb(235, 20, 20, 28), dp(22).toFloat()).apply { setStroke(dp(1), C.ORANGE) }
            setPadding(dp(14), dp(8), dp(14), dp(8))
            visibility = View.GONE
        }
        fun padRow() = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) }
        }
        padSelText = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.WHITE)
            text = "Tap a button to select it"
        }
        padScopeBtn = pill("This system") { togglePadScope() }
        val row1 = padRow().apply {
            addView(padSelText)
            addView(padScopeBtn)
        }
        padHideBtn = pill("Hide") { controller.editToggleHidden() }
        val row2 = padRow().apply {
            addView(pill("−") { controller.editSize(-0.1f) })
            addView(pill("+") { controller.editSize(0.1f) })
            addView(padHideBtn)
            addView(pill("All −") { controller.editAll(-0.1f) })
            addView(pill("All +") { controller.editAll(0.1f) })
        }
        padGroupBtn = pill("Buttons: together") {
            val on = !controller.grouped
            Local.setInt(this, "pad_group", if (on) 1 else 0)
            controller.grouped = on
        }
        val row3 = padRow().apply {
            addView(padGroupBtn)
            addView(pill("Reset") { resetPadLayout() })
            addView(pill("Done") { finishEditPad() })
        }
        padBar.addView(row1)
        padBar.addView(row2)
        padBar.addView(row3)
        root.addView(padBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(8)
        })
        pauseView = buildPause()
        root.addView(pauseView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        setContentView(root)
        resolvePad(base, token, intent.getIntExtra("pid", -1))
        updateController()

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

        web.addJavascriptInterface(Bridge(), "RHBridge")
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            // Zodra de spelpagina geladen is: de Play-knop van RomM zelf indrukken (een keer, maximaal 20 seconden zoeken).
            override fun onPageFinished(view: WebView, url: String?) {
                if (url == null || !url.contains("/ejs")) return
                // Eerst de keuzes invullen; was er iets anders opgeslagen, dan de pagina een keer opnieuw laden.
                val script = playScript
                if (script != null && !playReloaded) {
                    view.evaluateJavascript(script) { r ->
                        playReloaded = true
                        if (r?.contains("changed") == true) view.reload() else onPageFinished(view, url)
                    }
                    return
                }
                applyTouchPrefs()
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
                var u = request.url
                if (u.scheme != "https" || u.host != baseHost) return null
                // Zolang we op de gekozen stand starten: elke stand die RomM ophaalt wordt die gekozen stand.
                val wanted = resumeUrl
                if (wanted != null && System.currentTimeMillis() < resumeUntil &&
                    Regex("/api/states/\\d+/content").matches(u.path ?: "")) u = android.net.Uri.parse(wanted)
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
                    // Grote bestanden niet ingepakt ophalen, dan weten we de grootte (voor de laadbalk).
                    val path = u.path ?: ""
                    val big = path.contains("/content") || path.contains("/cores/")
                    if (big) c.setRequestProperty("Accept-Encoding", "identity")
                    val code = c.responseCode
                    if (code in 300..399) return null
                    if (big && code < 400) loadTotal = c.contentLengthLong.coerceAtLeast(0L)
                    val stream = if (code < 400) c.inputStream else (c.errorStream ?: return null)
                    val ct = c.contentType ?: "application/octet-stream"
                    val mime = ct.substringBefore(';').trim()
                    val enc = Regex("charset=([^;]+)", RegexOption.IGNORE_CASE).find(ct)?.groupValues?.get(1)?.trim()
                    val skip = setOf("content-type", "content-encoding", "transfer-encoding", "set-cookie") +
                        if (big) emptySet() else setOf("content-length")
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
                when {
                    editingPad -> finishEditPad()
                    editingButtons -> finishEditButtons()
                    pauseView.visibility == View.VISIBLE -> hidePause()
                    !overlayGone -> finish()
                    else -> showPause()
                }
            }
        })

        // knikstand (Z Flip): onderste helft wordt een knoppenpaneel
        try {
            val t = WindowInfoTrackerCallbackAdapter(WindowInfoTracker.getOrCreate(this))
            tracker = t
            t.addWindowLayoutInfoListener(this, ContextCompat.getMainExecutor(this), layoutListener)
        } catch (e: Exception) {
            tracker = null
        }

        startedAt = System.currentTimeMillis()
        Thread {
            var core = intent.getStringExtra("stateCore")?.takeIf { it.isNotBlank() }
            // Verder waar je was (ook vanaf de TV): de nieuwste save state, als die niet ouder is dan de opslag van het spel.
            if (resumeUrl == null && !hasSave) newestState(base, token)?.let {
                resumeUrl = it.url
                core = it.emulator.takeIf { e -> e.isNotBlank() }
            }
            val options = Play.load(base, token, romId)
            val script = options?.let { Play.script(this, romId, it, core) }
            resumeUrl?.let { url ->
                resumeReady = try {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 15000
                    c.readTimeout = 60000
                    c.setRequestProperty("Authorization", "Bearer $token")
                    if (c.responseCode !in 200..299) false else {
                        c.inputStream.use { input -> slotFile(-1).outputStream().use { input.copyTo(it) } }
                        true
                    }
                } catch (e: Exception) {
                    false
                }
            }
            main.post {
                if (isFinishing) return@post
                playScript = script
                slug = options?.slug?.lowercase().orEmpty()
                startedAt = System.currentTimeMillis()
                web.loadUrl("$base/rom/$romId/ejs")
                main.postDelayed(checkStarted, 1000)
                main.post(watchGame)
            }
        }.start()
    }

    /** Houdt bij of het spel al draait; dan pas komt de controller tevoorschijn. */
    private val watchGame = object : Runnable {
        override fun run() {
            if (gameRunning || isFinishing) return
            web.evaluateJavascript("(function(){var e=window.EJS_emulator;return !!(e && e.started);})()") { r ->
                if (r == "true") {
                    gameRunning = true
                    updateController()
                    applyGbColors()
                    if (resumeUrl != null) {
                        if (resumeReady) applyResume()
                        else Toast.makeText(this@PlayerActivity, "Couldn't download that state", Toast.LENGTH_LONG).show()
                    }
                } else {
                    main.postDelayed(this, 700)
                }
            }
        }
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
                setBackgroundColor(Color.TRANSPARENT)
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
        loadBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(C.ORANGE)
            progressTintList = ColorStateList.valueOf(C.ORANGE)
            progressBackgroundTintList = ColorStateList.valueOf(C.MUTED)
            layoutParams = LinearLayout.LayoutParams(dp(240), dp(12)).apply { topMargin = dp(20) }
        }
        col.addView(loadBar)
        loadText = TextView(this).apply {
            text = T.loading()
            textSize = 14f
            setTextColor(C.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        col.addView(loadText)
        loadInfo = TextView(this).apply {
            textSize = 13f
            setTextColor(C.MUTED)
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, 0)
        }
        col.addView(loadInfo)
        val tips = listOf(
            "Tip: press back during a game to pause.",
            "Tip: auto-save keeps your progress when you quit.",
            "Tip: ⋮ at the top has a screenshot button.",
            "Tip: half-fold your Z Flip for a controller on the bottom half.",
            "Tip: turn on Rewind in the ⋮ menu to undo a mistake.",
            "Tip: long press a game in Continue to remove it.",
            "Tip: set a game to Finished on its page to track your progress."
        ).shuffled()
        val tipView = TextView(this).apply {
            textSize = 13f
            setTextColor(C.MUTED)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(28), dp(16), 0)
            text = tips[0]
        }
        col.addView(tipView)
        var tipIdx = 0
        val cycle = object : Runnable {
            override fun run() {
                if (overlayGone || isFinishing) return
                tipIdx = (tipIdx + 1) % tips.size
                tipView.animate().alpha(0f).setDuration(250).withEndAction {
                    tipView.text = tips[tipIdx]
                    tipView.animate().alpha(1f).setDuration(250).start()
                }.start()
                main.postDelayed(this, 3500)
            }
        }
        main.postDelayed(cycle, 3500)

        // grote, vage cover als sfeer op de achtergrond
        return FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            isClickable = true
            if (!C.FANTASY) {
                addView(ImageView(this@PlayerActivity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    alpha = 0.4f
                    if (Build.VERSION.SDK_INT >= 31) setRenderEffect(android.graphics.RenderEffect.createBlurEffect(50f, 50f, android.graphics.Shader.TileMode.CLAMP))
                    Img.load(this, cover, base, token)
                }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    /** Kijkt elke seconde of het spel draait (er staat dan een beeld op de pagina); daarna verdwijnt het opstartscherm. */
    private val checkStarted = object : Runnable {
        override fun run() {
            if (overlayGone || isFinishing) return
            web.evaluateJavascript(
                "(function(){var c=document.querySelector('canvas');return !!(c && c.width>0 && c.offsetParent!==null);})()"
            ) { result ->
                if (overlayGone) return@evaluateJavascript
                // Zolang er voortgang is blijft het scherm staan; na 30 seconden stilte gaat het toch weg.
                if (result == "true" || System.currentTimeMillis() - startedAt > 30000) hideOverlay()
                else {
                    web.evaluateJavascript(LOAD_STATE) { r ->
                        val state = try { org.json.JSONObject(r ?: "") } catch (e: Exception) { null }
                        if (state != null && !overlayGone) showLoad(state)
                    }
                    main.postDelayed(this, 700)
                }
            }
        }
    }

    /** Vertaalt de laadmelding van de speler naar een stap, een percentage en de MB's. */
    private fun showLoad(state: org.json.JSONObject) {
        val key = state.optString("key")
        val rest = state.optString("rest")
        if (key + rest != loadState) {
            loadState = key + rest
            startedAt = System.currentTimeMillis()
        }
        if (key.isEmpty()) return
        val what = when {
            key.endsWith("Core") -> "emulator"
            key.endsWith("BIOS") -> "BIOS"
            key.endsWith("State") -> "save state"
            key.endsWith("Patch") -> "patch"
            else -> "game"
        }
        var percent = Regex("(\\d+)\\s*%").find(rest)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100)
        var info = ""
        val mb = Regex("([\\d.]+)\\s*MB").find(rest)?.groupValues?.get(1)?.toDoubleOrNull()
        if (mb != null) {
            val all = loadTotal / 1048576.0
            if (all > 0 && all >= mb) {
                percent = (mb * 100 / all).toInt().coerceIn(0, 100)
                info = "$percent%  -  ${mb.toInt()} of ${all.toInt()} MB"
            } else {
                info = "${mb.toInt()} MB"
            }
        }
        val done = percent == 100 && key == "Download Game Data"
        loadText.text = if (done) "Starting game" else (if (key.startsWith("Decompress")) "Unpacking " else "Downloading ") + what
        val p = if (done) null else percent
        loadBar.isIndeterminate = p == null
        if (p != null) loadBar.progress = p
        loadInfo.text = info.ifEmpty { if (p != null) "$p%" else "" }
    }

    private fun hideOverlay() {
        if (overlayGone) return
        overlayGone = true
        startTick()
        applyTouchPrefs()
        applyScreen()
        if (dsBoth()) dsTopBottom()
        if (Local.getInt(this, "rewind", 0) == 1) setRewind(true)
        overlay.animate().alpha(0f).setDuration(300).withEndAction { overlay.visibility = View.GONE }.start()
    }

    // ---------- menu ----------

    private fun showMenu() {
        Sheet(this, if (gameTitle.isNotBlank()) gameTitle else (game?.name ?: "Menu")) {
            val orientationName = when (orientationChoice) {
                1 -> "Landscape"
                2 -> "Portrait"
                else -> "Auto"
            }
            val auto = Local.getInt(this@PlayerActivity, "autosave", 1) == 1
            val flexOn = Local.getInt(this@PlayerActivity, "flex", 1) == 1
            val rewind = Local.getInt(this@PlayerActivity, "rewind", 0) == 1
            header("Game")
            item("☰", "Emulator menu") { openEmulatorMenu() }
            item("💾", "Save state") { clickEmulatorButton("save", "Saving state") }
            item("⏪", "Load latest state") { clickEmulatorButton("load", "Loading latest state") }
            item("⚡", "Quick slots", "3 slots, only on this phone") { showSlots() }
            item("📸", "Screenshot") { takeScreenshot() }
            item("📖", "Manual") { openManual() }
            header("Play")
            toggle("⏩", "Fast forward", fastForward) {
                toggleFastForward()
                main.postDelayed({ refresh() }, 400)
            }
            toggle("↶", "Rewind", rewind, "Use \"Go back 3 seconds\" below") {
                Local.setInt(this@PlayerActivity, "rewind", if (rewind) 0 else 1)
                setRewind(!rewind)
            }
            item("⏮", "Go back 3 seconds", if (rewind) null else "Turn on Rewind first") {
                if (rewind) rewindNow() else Toast.makeText(this@PlayerActivity, "Turn on Rewind first", Toast.LENGTH_SHORT).show()
            }
            toggle("🔊", "Sound", soundOn) { toggleSound() }
            toggle("🗂", "Auto-save when quitting", auto) {
                Local.setInt(this@PlayerActivity, "autosave", if (auto) 0 else 1)
            }
            header("Controls and screen")
            item("✋", "Edit touch buttons", "Drag and resize") { startEditButtons() }
            item("🕹", "Controller", (if (padMode() == 1) "Own controller" else if (padMode() == 2) "Own, mirrored" else "RomM's buttons")) { showControllerSheet() }
            item("🎮", "Touch buttons", "Opacity and vibration") { showTouchSettings() }
            if (padSpec?.name == "Mega Drive" && (flexTop > 0 || padMode() > 0)) {
                val six = Local.getInt(this@PlayerActivity, "md6_$romId", 0) == 1
                toggle("🥊", "6 buttons", six, "X, Y, Z and Mode, for this game") {
                    Local.setInt(this@PlayerActivity, "md6_$romId", if (six) 0 else 1)
                    updateController()
                }
            }
            toggle("📱", "Folded mode", flexOn, "Controller on the bottom half") {
                Local.setInt(this@PlayerActivity, "flex", if (flexOn) 0 else 1)
                applyFlex(if (!flexOn && foldTop > 0) foldTop else -1)
            }
            item("🔄", "Screen", orientationName, keepOpen = true) { nextOrientation() }
            item("🖼", "Game screen", "Position, size, sharp pixels") { showScreenSheet() }
            if (slug == "gb") item("🎨", "Game Boy colors", GB_COLORS.getOrElse(gbColors()) { "Default" }) { showGbColors() }
            if (padSpec?.name == "Nintendo DS") {
                val both = Local.getInt(this@PlayerActivity, "ds_both", 1) == 1
                toggle("🪟", "DS on both halves", both, "Folded mode: touch screen on the bottom half") {
                    Local.setInt(this@PlayerActivity, "ds_both", if (both) 0 else 1)
                    updateController()
                }
            }
            item("🖥", "DS screen layout") { showDsLayout() }
            header("")
            item("⏏", "Quit game", danger = true) { quitGame() }
        }.show()
    }

    /** Opent het eigen menu van de emulator (EmulatorJS), ook als de knop ervan niet bereikbaar is. */
    private fun openEmulatorMenu() {
        val js = """
            (function() {
              try {
                var e = window.EJS_emulator;
                if (e && e.menu && e.menu.open) {
                  document.documentElement.classList.add('rh-emu');
                  e.menu.open(true);
                  window.__rhEmuOpen = true;
                  return 'ok';
                }
              } catch (err) {}
              try {
                var b = document.querySelector('.ejs_menu_bar_button, .ejs_menu_button, [class*=menu_bar] button');
                if (b) { document.documentElement.classList.add('rh-emu'); b.click(); return 'ok'; }
              } catch (err) {}
              return 'none';
            })();
        """.trimIndent()
        web.evaluateJavascript(js) { r ->
            if (r?.contains("ok") != true) Toast.makeText(this, "Couldn't open the emulator menu", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- pauzemenu ----------

    private fun buildPause(): View {
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // scrollbaar: liggend past niet alle knoppen op het scherm
        val box = android.widget.ScrollView(this).apply {
            background = roundBg(Color.argb(215, Color.red(C.CARD), Color.green(C.CARD), Color.blue(C.CARD)), dp(22).toFloat())
                .apply { setStroke(dp(1), Color.argb(70, 255, 255, 255)) }
            setPadding(dp(20), dp(18), dp(20), dp(14))
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
            layoutParams = FrameLayout.LayoutParams(dp(290), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                .apply { topMargin = dp(10); bottomMargin = dp(10) }
            addView(card)
        }
        card.addView(TextView(this).apply {
            text = "Paused"
            heading(20f)
            setTextColor(C.ON_CARD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(6))
        })
        fun btn(label: String, primary: Boolean, action: () -> Unit) {
            card.addView(TextView(this).apply {
                text = label
                textSize = 16f
                setTypeface(C.BODY, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(if (primary) C.PLAY_TEXT else C.ON_CARD)
                background = roundBg(if (primary) C.PLAY_BG else C.CHIP, dp(24).toFloat())
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) }
                setOnClickListener { action() }
            })
        }
        btn("Resume", true) { hidePause() }
        btn("💾  Save state", false) { clickEmulatorButton("save", "Saving state") }
        btn("⏪  Load latest state", false) {
            clickEmulatorButton("load", "Loading latest state")
            hidePause()
        }
        btn("⚡  Quick slots", false) { showSlots() }
        btn("⚙  Settings...", false) { showMenu() }
        btn("Quit game", false) { quitGame() }
        return FrameLayout(this).apply {
            setBackgroundColor(Color.argb(if (Build.VERSION.SDK_INT >= 31) 90 else 200, 0, 0, 0))
            isClickable = true
            visibility = View.GONE
            addView(box)
        }
    }

    private fun showPause() {
        if (pauseView.visibility == View.VISIBLE) return
        pauseJs(true)
        if (Build.VERSION.SDK_INT >= 31) {
            web.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(24f, 24f, android.graphics.Shader.TileMode.CLAMP))
        }
        pauseView.alpha = 0f
        pauseView.visibility = View.VISIBLE
        pauseView.animate().alpha(1f).setDuration(150).start()
    }

    private fun hidePause() {
        pauseView.visibility = View.GONE
        if (Build.VERSION.SDK_INT >= 31) web.setRenderEffect(null)
        pauseJs(false)
    }

    private fun pauseJs(p: Boolean) {
        val js = """
            (function(p) {
              try {
                var e = window.EJS_emulator;
                if (!e) return 'none';
                var gm = e.gameManager;
                if (p) {
                  if (e.pause) e.pause(true); else if (gm && gm.toggleMainLoop) gm.toggleMainLoop(0);
                } else {
                  if (e.play) e.play(true); else if (gm && gm.toggleMainLoop) gm.toggleMainLoop(1);
                }
                return 'ok';
              } catch (err) {}
              return 'none';
            })($p);
        """.trimIndent()
        web.evaluateJavascript(js, null)
    }

    // ---------- snelle slots ----------

    private val slotJsSave = """
        (function(slot) {
          try {
            var gm = EJS_emulator.gameManager;
            var d = gm.getState();
            if (!d || !d.length) return 'none';
            var CH = %CH%;
            var n = Math.ceil(d.length / CH);
            for (var i = 0; i < n; i++) {
              var s = d.subarray(i * CH, Math.min(d.length, (i + 1) * CH));
              var b = '';
              for (var j = 0; j < s.length; j += 8192) {
                b += String.fromCharCode.apply(null, s.subarray(j, Math.min(s.length, j + 8192)));
              }
              RHBridge.slotPart(slot, i, btoa(b));
            }
            return RHBridge.slotDone(slot) ? 'ok' : 'fail';
          } catch (e) { return 'err'; }
        })(%SLOT%);
    """.trimIndent()

    private val slotJsLoad = """
        (function(slot) {
          try {
            var n = RHBridge.slotChunks(slot);
            if (!n) return 'none';
            var parts = [], tot = 0;
            for (var i = 0; i < n; i++) {
              var b = atob(RHBridge.slotRead(slot, i));
              var u = new Uint8Array(b.length);
              for (var j = 0; j < b.length; j++) u[j] = b.charCodeAt(j);
              parts.push(u);
              tot += u.length;
            }
            var all = new Uint8Array(tot), o = 0;
            for (var k = 0; k < parts.length; k++) { all.set(parts[k], o); o += parts[k].length; }
            EJS_emulator.gameManager.loadState(all);
            return 'ok';
          } catch (e) { return 'err'; }
        })(%SLOT%);
    """.trimIndent()

    private fun saveSlot(n: Int, after: () -> Unit) {
        web.evaluateJavascript(slotJsSave.replace("%CH%", Slots.CHUNK.toString()).replace("%SLOT%", n.toString())) { r ->
            if (r?.contains("ok") != true) {
                Toast.makeText(this, "Couldn't save to slot $n for this game", Toast.LENGTH_LONG).show()
                return@evaluateJavascript
            }
            captureThumb(n) {
                Toast.makeText(this, "Saved to slot $n", Toast.LENGTH_SHORT).show()
                after()
            }
        }
    }

    private fun loadSlot(n: Int) {
        web.evaluateJavascript(slotJsLoad.replace("%SLOT%", n.toString())) { r ->
            Toast.makeText(
                this,
                if (r?.contains("ok") == true) "Loaded slot $n" else "Couldn't load slot $n",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /** Maakt een klein plaatje van het spel voor bij de slot. Werkt alleen met Android 8 of nieuwer (altijd zo hier). */
    private fun captureThumb(n: Int, done: () -> Unit) {
        val w = web.width
        val h = web.height
        if (w <= 0 || h <= 0) {
            done()
            return
        }
        val hadPad = controller.visibility
        web.evaluateJavascript(
            "(function(){var s=document.getElementById('rh-shot');if(!s){s=document.createElement('style');s.id='rh-shot';document.head.appendChild(s);}s.textContent='.ejs_virtualGamepad_parent{visibility:hidden !important;}';})();",
            null
        )
        controller.visibility = View.INVISIBLE
        menuBtn.visibility = View.INVISIBLE
        main.postDelayed({
            val loc = IntArray(2)
            web.getLocationInWindow(loc)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            fun restore() {
                controller.visibility = hadPad
                menuBtn.visibility = View.VISIBLE
                web.evaluateJavascript("(function(){var s=document.getElementById('rh-shot');if(s)s.textContent='';})();", null)
            }
            try {
                PixelCopy.request(window, Rect(loc[0], loc[1], loc[0] + w, loc[1] + h), bmp, { result ->
                    restore()
                    if (result == PixelCopy.SUCCESS) {
                        Thread {
                            try {
                                saveThumb(bmp, n)
                            } catch (e: Exception) {
                                // geen plaatje: de slot werkt gewoon
                            }
                            main.post { done() }
                        }.start()
                    } else {
                        done()
                    }
                }, main)
            } catch (e: Exception) {
                restore()
                done()
            }
        }, 150)
    }

    /** Snijdt de zwarte randen weg en bewaart een klein jpg-plaatje. */
    private fun saveThumb(bmp: Bitmap, n: Int) {
        val small = Bitmap.createScaledBitmap(bmp, 160, (160f * bmp.height / bmp.width).toInt().coerceAtLeast(1), true)
        var minX = small.width
        var minY = small.height
        var maxX = -1
        var maxY = -1
        for (y in 0 until small.height) {
            for (x in 0 until small.width) {
                val c = small.getPixel(x, y)
                if (Color.red(c) + Color.green(c) + Color.blue(c) > 45) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        var src = bmp
        if (maxX > minX && maxY > minY && (maxX - minX) * (maxY - minY) > small.width * small.height / 10) {
            val sx = bmp.width.toFloat() / small.width
            val sy = bmp.height.toFloat() / small.height
            val x0 = (minX * sx).toInt().coerceIn(0, bmp.width - 2)
            val y0 = (minY * sy).toInt().coerceIn(0, bmp.height - 2)
            val x1 = ((maxX + 1) * sx).toInt().coerceIn(x0 + 1, bmp.width)
            val y1 = ((maxY + 1) * sy).toInt().coerceIn(y0 + 1, bmp.height)
            src = Bitmap.createBitmap(bmp, x0, y0, x1 - x0, y1 - y0)
        }
        val tw = 320
        val th = (tw.toFloat() * src.height / src.width).toInt().coerceIn(1, 480)
        val out = Bitmap.createScaledBitmap(src, tw, th, true)
        Slots.thumb(this, romId, n).outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 80, it) }
    }

    private fun px(v: Int): Int = dp(v)

    private fun showSlots() {
        Sheet(this, "Quick slots") {
            header("Only on this phone")
            val sheet = this
            val fmt = java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.getDefault())
            for (n in 1..3) {
                val t = Slots.time(this@PlayerActivity, romId, n)
                val row = LinearLayout(this@PlayerActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = roundBg(C.CHIP, px(14).toFloat())
                    setPadding(px(8), px(8), px(10), px(8))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(6) }
                }
                val img = ImageView(this@PlayerActivity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundColor(Color.argb(60, 0, 0, 0))
                    val tf = Slots.thumb(this@PlayerActivity, romId, n)
                    if (t > 0 && tf.exists()) {
                        try {
                            setImageBitmap(android.graphics.BitmapFactory.decodeFile(tf.absolutePath))
                        } catch (e: Exception) {
                            // geen plaatje
                        }
                    }
                }
                row.addView(img, LinearLayout.LayoutParams(px(92), px(64)))
                val col = LinearLayout(this@PlayerActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(px(12), 0, px(8), 0)
                }
                col.addView(TextView(this@PlayerActivity).apply {
                    text = "Slot $n"
                    textSize = 15f
                    setTypeface(C.BODY, Typeface.BOLD)
                    setTextColor(C.ON_CARD)
                })
                col.addView(TextView(this@PlayerActivity).apply {
                    text = if (t > 0) fmt.format(java.util.Date(t)) else "Empty"
                    textSize = 12f
                    setTextColor(C.ON_CARD_MUTED)
                })
                row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                fun pill(label: String, primary: Boolean, enabled: Boolean, action: () -> Unit) = TextView(this@PlayerActivity).apply {
                    text = label
                    textSize = 13f
                    setTypeface(C.BODY, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setTextColor(if (primary) C.PLAY_TEXT else C.ON_CARD)
                    background = roundBg(if (primary) C.PLAY_BG else C.CARD, px(16).toFloat())
                    alpha = if (enabled) 1f else 0.35f
                    setPadding(px(12), px(7), px(12), px(7))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = px(6) }
                    if (enabled) setOnClickListener { action() }
                }
                row.addView(pill("Save", false, true) {
                    if (t > 0) {
                        AlertDialog.Builder(this@PlayerActivity)
                            .setMessage("Replace what is in slot $n?")
                            .setPositiveButton("Replace") { _, _ -> saveSlot(n) { sheet.refresh() } }
                            .setNegativeButton("Cancel", null)
                            .show()
                    } else {
                        saveSlot(n) { sheet.refresh() }
                    }
                })
                row.addView(pill("Load", true, t > 0) {
                    sheet.dismiss()
                    loadSlot(n)
                    if (pauseView.visibility == View.VISIBLE) hidePause()
                })
                sheet.add(row)
            }
        }.show()
    }

    // ---------- spelscherm: plek, grootte, scherpe pixels ----------

    private fun scrPos(): Int = Local.getInt(this, "scr_pos", 0)

    private fun scrScale(): Int = Local.getInt(this, "scr_scale", 100)

    private fun scrSharp(): Boolean = Local.getInt(this, "scr_sharp", 0) == 1

    private fun showScreenSheet() {
        Sheet(this, "Game screen") {
            header("Position (portrait, own controller)")
            choice("Centered", scrPos() == 0, keepOpen = true) { Local.setInt(this@PlayerActivity, "scr_pos", 0); updateController() }
            choice("At the top, above the controller", scrPos() == 1, keepOpen = true) { Local.setInt(this@PlayerActivity, "scr_pos", 1); updateController() }
            header("Size")
            for (v in listOf(100, 115, 130, 150)) {
                choice(if (v == 100) "Normal" else "$v%", scrScale() == v, keepOpen = true) {
                    Local.setInt(this@PlayerActivity, "scr_scale", v)
                    applyScreen()
                }
            }
            header("Picture")
            toggle("▦", "Sharp pixels", scrSharp(), "No blur when the picture is enlarged") {
                Local.setInt(this@PlayerActivity, "scr_sharp", if (scrSharp()) 0 else 1)
                applyScreen()
            }
        }.show()
    }

    /** Zet grootte en scherpe pixels van het spelbeeld. */
    private fun applyScreen() {
        if (!::web.isInitialized) return
        val sc = scrScale() / 100f
        val origin = if (scrPos() == 1 && flexTop <= 0) "center top" else "center center"
        val css = (if (scrSharp()) "canvas{image-rendering:pixelated !important;image-rendering:crisp-edges !important;}" else "") +
            (if (scrScale() != 100) "canvas{transform:scale($sc) !important;transform-origin:$origin !important;}" else "")
        val js = """
            (function(css) {
              var st = document.getElementById('rh-screen');
              if (!st) { st = document.createElement('style'); st.id = 'rh-screen'; document.head.appendChild(st); }
              st.textContent = css;
              try { window.dispatchEvent(new Event('resize')); } catch (e) {}
            })('$css');
        """.trimIndent()
        web.evaluateJavascript(js, null)
        applyDsView()
    }

    // ---------- kleuren van de eerste Game Boy ----------

    /** -1 = niets aanpassen, anders een plek in GB_COLORS. */
    private fun gbColors(): Int = Local.getInt(this, "gb_colors", -1)

    private fun showGbColors() {
        Sheet(this, "Game Boy colors") {
            for ((i, name) in GB_COLORS.withIndex()) {
                choice(name, gbColors() == i, keepOpen = true) {
                    Local.setInt(this@PlayerActivity, "gb_colors", i)
                    applyGbColors()
                }
            }
        }.show()
    }

    private fun applyGbColors() {
        val gb = gbColors()
        if (slug != "gb" || gb < 0) return
        val colorization = if (gb == 0) "disabled" else if (gb == 1) "internal" else "auto"
        // Bij "Color" zoekt de emulator zelf kleuren bij de game; kent hij die niet, dan niet terugvallen op groen.
        val palette = if (gb == 1) "GB - DMG" else "GBC - Blue"
        web.evaluateJavascript(
            "try{var g=EJS_emulator.gameManager;g.setVariable('gambatte_gb_internal_palette','$palette');" +
                "g.setVariable('gambatte_gb_colorization','$colorization');}catch(e){}", null
        )
    }

    // ---------- screenshot en terugspoelen ----------

    private fun takeScreenshot() {
        if (Build.VERSION.SDK_INT < 29) {
            Toast.makeText(this, "Screenshots need Android 10 or newer", Toast.LENGTH_SHORT).show()
            return
        }
        val w = web.width
        val h = web.height
        if (w <= 0 || h <= 0) return
        web.evaluateJavascript(
            "(function(){var s=document.getElementById('rh-shot');if(!s){s=document.createElement('style');s.id='rh-shot';document.head.appendChild(s);}s.textContent='.ejs_virtualGamepad_parent{visibility:hidden !important;}';})();",
            null
        )
        menuBtn.visibility = View.INVISIBLE
        main.postDelayed({
            val loc = IntArray(2)
            web.getLocationInWindow(loc)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                PixelCopy.request(window, Rect(loc[0], loc[1], loc[0] + w, loc[1] + h), bmp, { result ->
                    menuBtn.visibility = View.VISIBLE
                    web.evaluateJavascript("(function(){var s=document.getElementById('rh-shot');if(s)s.textContent='';})();", null)
                    if (result == PixelCopy.SUCCESS) saveScreenshot(bmp)
                    else Toast.makeText(this, "Screenshot failed", Toast.LENGTH_SHORT).show()
                }, main)
            } catch (e: Exception) {
                menuBtn.visibility = View.VISIBLE
                Toast.makeText(this, "Screenshot failed", Toast.LENGTH_SHORT).show()
            }
        }, 150)
    }

    private fun saveScreenshot(bmp: Bitmap) {
        Thread {
            var ok = false
            try {
                val safe = gameTitle.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').take(40).ifBlank { "game" }
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "RetroHaven_${safe}_${System.currentTimeMillis()}.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/RetroHaven")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
                    val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    contentResolver.update(uri, done, null, null)
                    ok = true
                }
            } catch (e: Exception) {
                ok = false
            }
            main.post {
                Toast.makeText(this, if (ok) "Screenshot saved in Pictures/RetroHaven" else "Couldn't save the screenshot", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    /** Zet terugspoelen aan of uit in de speler (kost wat extra rekenwerk, daarom standaard uit). */
    private fun setRewind(on: Boolean) {
        val js = """
            (function(on) {
              try {
                var e = window.EJS_emulator;
                if (!e || !e.changeSettingOption) return 'none';
                var v = on ? 'enabled' : 'disabled';
                e.changeSettingOption('rewindEnabled', v);
                return 'ok';
              } catch (err) {}
              return 'none';
            })($on);
        """.trimIndent()
        web.evaluateJavascript(js, null)
    }

    private fun rewindNow() {
        val js = """
            (function() {
              try {
                var e = window.EJS_emulator;
                var gm = e && e.gameManager;
                if (gm && gm.toggleRewind) {
                  gm.toggleRewind(1);
                  setTimeout(function() { try { gm.toggleRewind(0); } catch (x) {} }, 3000);
                  return 'ok';
                }
              } catch (err) {}
              return 'none';
            })();
        """.trimIndent()
        web.evaluateJavascript(js) { r ->
            Toast.makeText(
                this,
                if (r?.contains("ok") == true) "Going back..." else "Rewind isn't available for this game",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // ---------- knikstand ----------

    private fun sendInput(idx: Int, v: Int) {
        web.evaluateJavascript("(function(i,v){try{EJS_emulator.gameManager.simulateInput(0,i,v);}catch(e){}})($idx,$v);", null)
    }

    private fun onLayoutInfo(info: WindowLayoutInfo) {
        val fold = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
        foldTop = if (fold != null && fold.state == FoldingFeature.State.HALF_OPENED &&
            fold.orientation == FoldingFeature.Orientation.HORIZONTAL
        ) fold.bounds.top else -1
        applyFlex(if (Local.getInt(this, "flex", 1) == 1) foldTop else -1)
    }

    /** top > 0: spel in de bovenste helft, knoppenpaneel eronder. Anders: gewoon schermvullend. */
    private fun applyFlex(top: Int) {
        if (!::web.isInitialized || top == flexTop) return
        flexTop = top
        if (top > 0) {
            val root = web.parent as ViewGroup
            val total = if (root.height > 0) root.height else resources.displayMetrics.heightPixels
            web.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, top)
            controller.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (total - top).coerceAtLeast(dp(200)), Gravity.BOTTOM
            )
        } else {
            web.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        updateController()
    }

    /** Eigen controller aan of uit, met de knopindeling van dit systeem. In knikstand altijd het paneel onderin; anders eventueel over het spel heen. */
    private fun padMode(): Int = Local.getInt(this, "pad_${game?.platformId ?: -1}", Local.getInt(this, "pad_all", 0))

    private fun padOn(): Boolean = flexTop <= 0 && padSpec != null && padMode() > 0

    /** Mega Drive heeft standaard 3 knoppen; 6 knoppen kies je per game in het menu. */
    private fun shownPad(): PadSpec? =
        if (padSpec?.name == "Mega Drive" && Local.getInt(this, "md6_$romId", 0) == 0) Pads.spec("md3") else padSpec

    private fun updateController() {
        if (!::controller.isInitialized) return
        val mode = padMode()
        val pid = game?.platformId ?: -1
        val move = moveFor(pid)
        controller.dpadStyle = Local.getInt(this, "dpad_style", 2)
        if (!gameRunning) {
            controller.visibility = View.GONE
            web.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        } else if (flexTop > 0) {
            controller.configure(shownPad(), mode == 2, move, null)
            controller.visibility = View.VISIBLE
            if (dsBoth()) {
                web.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                dsTopBottom()
            } else {
                web.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, flexTop)
            }
        } else if (padSpec != null && mode > 0) {
            val dm = resources.displayMetrics
            val land = dm.widthPixels > dm.heightPixels
            controller.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                if (land) ViewGroup.LayoutParams.MATCH_PARENT else (dm.heightPixels * 0.5f).toInt(),
                Gravity.BOTTOM
            )
            if (!editingPad) padGameScope = Local.hasGameLayout(this, romId, padOrient())
            controller.configure(shownPad(), mode == 2, move, Local.padLayout(this, romId, pid, padOrient()))
            controller.visibility = View.VISIBLE
            val topH = if (!land && scrPos() == 1) (dm.heightPixels * 0.5f).toInt() else ViewGroup.LayoutParams.MATCH_PARENT
            web.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, topH)
        } else {
            controller.visibility = View.GONE
            web.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        applyTouchPrefs()
        applyScreen()
    }

    /** Knikstand met een DS-game: het beeld krijgt het hele scherm, het onderste DS-scherm komt op de onderste helft. */
    private fun dsBoth(): Boolean = flexTop > 0 && padSpec?.name == "Nintendo DS" && Local.getInt(this, "ds_both", 1) == 1

    /** Wanneer de wisselknop is ingedrukt; 0 = niet ingedrukt. */
    private var swapDown = 0L
    /** Welk DS-scherm is ingezoomd: -1 = geen (beeld zoals de emulator het tekent), 0 = boven, 1 = onder. */
    private var dsView = -1
    private var dsViewBefore = -1

    /**
     * De wisselknop bij DS. De emulator tekent steeds beide schermen onder elkaar; de app zoomt alleen in op
     * het ene of het andere. Wisselen in de emulator zelf liet het spel na een paar keer vastlopen.
     * Kort tikken laat het zo, lang vasthouden is even gluren: bij loslaten komt het vorige beeld terug.
     */
    private fun dsSwap(down: Boolean) {
        if (down) {
            if (dsBoth()) return
            swapDown = System.currentTimeMillis()
            dsViewBefore = dsView
            if (dsView == -1) {
                // Een keer zorgen dat de emulator beide schermen onder elkaar tekent; daarna blijft dat zo.
                web.evaluateJavascript(
                    "(function(){try{var e=window.EJS_emulator,k='melonds_screen_layout';" +
                        "if(e.getSettingValue(k)!=='Top/Bottom')e.changeSettingOption(k,'Top/Bottom');}catch(x){}})();", null
                )
            }
            dsView = if (dsView == 1) 0 else 1
        } else {
            if (swapDown == 0L) return
            val peeked = System.currentTimeMillis() - swapDown > 350
            swapDown = 0L
            if (!peeked) return
            dsView = dsViewBefore
        }
        applyDsView()
    }

    /**
     * Vergroot het gekozen DS-scherm tot het de ruimte vult en knipt het andere weg. Dit schaalt de hele
     * WebView, zodat Android aanrakingen van het DS-touchscreen zelf terugrekent.
     */
    private fun applyDsView() {
        if (!::web.isInitialized) return
        val w = web.width.toFloat()
        val h = web.height.toFloat()
        if (dsView < 0 || dsBoth() || w <= 0f || h <= 0f) {
            if (web.clipBounds != null) {
                web.clipBounds = null
                web.scaleX = 1f
                web.scaleY = 1f
                web.translationY = 0f
            }
            return
        }
        // Waar staat het beeld (256 x 384) in de WebView: zo groot mogelijk en in het midden.
        val aspect = 256f / 384f
        var iw = if (w / h >= aspect) h * aspect else w
        var ih = iw / aspect
        var top = (h - ih) / 2f
        // Met een kleiner ingestelde schermgrootte krimpt het beeld rond het midden of vanaf boven.
        val sc = scrScale() / 100f
        top = if (scrPos() == 1 && flexTop <= 0) top * sc else h / 2f + (top - h / 2f) * sc
        iw *= sc
        ih *= sc
        val half = ih / 2f
        val y = top + if (dsView == 1) half else 0f
        val k = minOf(w / iw, h / half)
        web.pivotX = w / 2f
        web.pivotY = h / 2f
        web.scaleX = k
        web.scaleY = k
        web.translationY = k * (h / 2f - (y + half / 2f))
        web.clipBounds = Rect(0, y.toInt(), w.toInt(), (y + half).toInt())
    }

    private fun dsTopBottom() {
        web.evaluateJavascript(
            "(function(){try{if(window.EJS_emulator&&EJS_emulator.changeSettingOption){EJS_emulator.changeSettingOption('melonds_screen_layout','Top/Bottom');}}catch(e){}})();",
            null
        )
    }

    private fun padOrient(): String {
        val dm = resources.displayMetrics
        return if (dm.widthPixels > dm.heightPixels) "l" else "p"
    }

    private fun padScopeKey(): String = if (padGameScope) "g$romId" else "s${game?.platformId ?: -1}"

    private fun savePad() {
        Local.savePadLayout(this, padScopeKey(), padOrient(), controller.layoutJson())
    }

    /** Bewerken van de eigen controller: slepen, groter of kleiner maken, verbergen. Het spel staat dan op pauze. */
    private fun startEditPad() {
        if (flexTop > 0) {
            Toast.makeText(this, "Not available in folded mode", Toast.LENGTH_SHORT).show()
            return
        }
        if (!padOn()) {
            Toast.makeText(this, "Turn on the own controller first", Toast.LENGTH_LONG).show()
            return
        }
        editingPad = true
        padGameScope = Local.hasGameLayout(this, romId, padOrient())
        pauseJs(true)
        controller.onEdited = { savePad() }
        controller.onSelected = { updatePadBar() }
        controller.grouped = Local.getInt(this, "pad_group", 1) == 1
        controller.setEditing(true)
        padBar.visibility = View.VISIBLE
        menuBtn.visibility = View.GONE
        updatePadBar()
    }

    private fun finishEditPad() {
        if (!editingPad) return
        editingPad = false
        controller.setEditing(false)
        controller.onEdited = null
        controller.onSelected = null
        padBar.visibility = View.GONE
        menuBtn.visibility = View.VISIBLE
        pauseJs(false)
        Toast.makeText(this, if (padGameScope) "Layout saved for this game" else "Layout saved for this system", Toast.LENGTH_SHORT).show()
    }

    private fun updatePadBar() {
        padGroupBtn.text = if (controller.grouped) "Buttons: together" else "Buttons: separate"
        padScopeBtn.text = if (padGameScope) "This game only" else "This system"
        padSelText.text = if (controller.hasSelection()) "Selected: ${controller.selectedLabel()}" else "Tap a button to select it"
        padHideBtn.text = if (controller.hasSelection() && controller.selectedHidden()) "Show" else "Hide"
    }

    /** Wisselt tussen een indeling voor het hele systeem en een eigen indeling voor alleen deze game. */
    private fun togglePadScope() {
        val pid = game?.platformId ?: -1
        if (!padGameScope) {
            // deze game krijgt een kopie van de indeling van het systeem, die je daarna los aanpast
            padGameScope = true
            savePad()
            Toast.makeText(this, "Changes now apply to this game only", Toast.LENGTH_SHORT).show()
        } else {
            Local.clearPadLayout(this, "g$romId", padOrient())
            padGameScope = false
            controller.configure(shownPad(), padMode() == 2, moveFor(pid), Local.padLayout(this, romId, pid, padOrient()))
            controller.setEditing(true)
            Toast.makeText(this, "This game uses the system layout again", Toast.LENGTH_SHORT).show()
        }
        updatePadBar()
    }

    private fun resetPadLayout() {
        val pid = game?.platformId ?: -1
        if (padGameScope) {
            Local.clearPadLayout(this, "g$romId", padOrient())
            padGameScope = false
            controller.configure(shownPad(), padMode() == 2, moveFor(pid), Local.padLayout(this, romId, pid, padOrient()))
            controller.setEditing(true)
            Toast.makeText(this, "This game uses the system layout again", Toast.LENGTH_SHORT).show()
        } else {
            controller.resetLayout()
            Local.clearPadLayout(this, "s$pid", padOrient())
            Toast.makeText(this, "Layout reset for this system", Toast.LENGTH_SHORT).show()
        }
        updatePadBar()
    }

    /** Kruis of stick voor dit systeem. Arcade en Neo Geo krijgen standaard de arcadestick. */
    private fun moveFor(pid: Int): Int {
        val arcade = padSpec?.name == "Arcade" || padSpec?.name == "Neo Geo"
        return Local.padMove(this, pid, if (arcade) 3 else 0)
    }

    private fun showControllerSheet() {
        val spec = padSpec
        if (spec == null) {
            Toast.makeText(this, "No own controller for this system yet", Toast.LENGTH_SHORT).show()
            return
        }
        val pid = game?.platformId ?: -1
        Sheet(this, "Controller") {
            val mode = padMode()
            header("This system")
            choice("RomM's own buttons", mode == 0, keepOpen = true) { Local.setPadMode(this@PlayerActivity, pid, 0); updateController() }
            choice("Own controller", mode == 1, spec.name, keepOpen = true) { Local.setPadMode(this@PlayerActivity, pid, 1); updateController() }
            choice("Own controller, mirrored", mode == 2, "For left-handed play", keepOpen = true) { Local.setPadMode(this@PlayerActivity, pid, 2); updateController() }
            val move = moveFor(pid)
            val eff = if (move == 2 && !spec.floating) 1 else move
            header("Moving around")
            choice("D-pad", eff == 0, keepOpen = true) { Local.setPadMove(this@PlayerActivity, pid, 0); updateController() }
            choice("Thumbstick", eff == 1, "Presses the D-pad directions", keepOpen = true) { Local.setPadMove(this@PlayerActivity, pid, 1); updateController() }
            choice("Arcade stick", eff == 3, "Red ball joystick, 8 directions", keepOpen = true) { Local.setPadMove(this@PlayerActivity, pid, 3); updateController() }
            if (spec.floating) {
                choice("Floating thumbstick", eff == 2, "Appears under your thumb", keepOpen = true) { Local.setPadMove(this@PlayerActivity, pid, 2); updateController() }
            }
            header("D-pad style")
            val style = Local.getInt(this@PlayerActivity, "dpad_style", 2)
            listOf("Classic cross", "Separate buttons", "Round disc", "Ring with arrows").forEachIndexed { i, name ->
                choice(name, eff == 0 && style == i, keepOpen = true) {
                    Local.setInt(this@PlayerActivity, "dpad_style", i)
                    Local.setPadMove(this@PlayerActivity, pid, 0)
                    updateController()
                }
            }
            header("Layout")
            item("✋", "Edit layout", "Drag, resize and hide buttons") { startEditPad() }
            header("All systems")
            item("🕹", "Own controller everywhere", keepOpen = true) { Local.setPadModeAll(this@PlayerActivity, 1); updateController() }
            item("🎮", "RomM's buttons everywhere", keepOpen = true) { Local.setPadModeAll(this@PlayerActivity, 0); updateController() }
            item("⭕", "Thumbstick everywhere", keepOpen = true) { Local.setPadMoveAll(this@PlayerActivity, 1); updateController() }
            item("✚", "D-pad everywhere", keepOpen = true) { Local.setPadMoveAll(this@PlayerActivity, 0); updateController() }
        }.show()
    }

    /** Zoekt uit welke eigen controller bij het systeem van deze game hoort (onthouden per systeem). */
    private fun resolvePad(base: String, token: String, pid: Int) {
        val cached = if (pid >= 0) Local.padKind(this, pid) else null
        if (!cached.isNullOrEmpty() && Pads.spec(cached) != null) {
            padSpec = Pads.spec(cached)
            return
        }
        Thread {
            val name = try { Api.gameInfo(base, token, romId).platform } catch (e: Exception) { null }
            if (name != null) {
                val kind = Pads.kind("", name)
                if (pid >= 0 && kind != null) Local.setPadKind(this, pid, kind)
                main.post {
                    padSpec = kind?.let { Pads.spec(it) }
                    if (!isFinishing) updateController()
                }
            }
        }.start()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::controller.isInitialized) controller.post { updateController() }
    }

    /** Sluit het spel af. Staat auto-save aan, dan wordt eerst een bewaarstand gemaakt. */
    private fun quitGame() {
        if (quitting) return
        if (Local.getInt(this, "autosave", 1) == 1 && overlayGone) {
            quitting = true
            Toast.makeText(this, "Saving state...", Toast.LENGTH_SHORT).show()
            clickEmulatorButton("save", null) { ok ->
                if (ok) main.postDelayed({ finish() }, 1500) else finish()
            }
        } else {
            finish()
        }
    }

    /** Zoekt de handleiding van deze game en opent hem in de lezer; het spel staat dan op pauze (de speler staat stil op de achtergrond). */
    private fun openManual() {
        val base = Store.base(this)
        val token = Store.token(this) ?: return
        Toast.makeText(this, "Looking for the manual...", Toast.LENGTH_SHORT).show()
        Thread {
            val url = try { Api.gameInfo(base, token, romId).manual } catch (e: Exception) { null }
            main.post {
                if (isFinishing) return@post
                if (url.isNullOrBlank()) {
                    Toast.makeText(this, if (url == null) "Couldn't reach the server" else "There is no manual for this game", Toast.LENGTH_LONG).show()
                } else {
                    Manual.open(this, romId, url, game?.name ?: gameTitle)
                }
            }
        }.start()
    }

    private fun toggleFastForward() {
        val want = !fastForward
        val js = """
            (function(on) {
              try {
                var e = window.EJS_emulator;
                if (!e) return 'none';
                var gm = e.gameManager;
                if (gm && gm.toggleFastForward) {
                  if (gm.setFastForwardRatio) gm.setFastForwardRatio(3);
                  gm.toggleFastForward(on ? 1 : 0);
                  return 'ok';
                }
                if (e.changeSettingOption) {
                  e.changeSettingOption('fastForward', on ? 'enabled' : 'disabled');
                  return 'ok';
                }
              } catch (err) {}
              return 'none';
            })($want);
        """.trimIndent()
        web.evaluateJavascript(js) { r ->
            if (r?.contains("ok") == true) {
                fastForward = want
                Toast.makeText(this, if (want) "Fast forward on" else "Fast forward off", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Fast forward isn't available for this game", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showTouchSettings() {
        Sheet(this, "Touch buttons") {
            val opacity = Local.getInt(this@PlayerActivity, "btn_opacity", 100)
            val vib = Local.getInt(this@PlayerActivity, "btn_vibrate", 1) == 1
            header("Button opacity")
            for (v in listOf(100, 70, 40)) {
                choice("$v%", opacity == v, keepOpen = true) {
                    Local.setInt(this@PlayerActivity, "btn_opacity", v)
                    applyTouchPrefs()
                }
            }
            header("Feedback")
            toggle("📳", "Vibrate on touch", vib) {
                Local.setInt(this@PlayerActivity, "btn_vibrate", if (vib) 0 else 1)
                applyTouchPrefs()
            }
            if (vib) {
                header("Vibration strength")
                val strength = Local.getInt(this@PlayerActivity, "vib_strength", 1)
                listOf("Light", "Normal", "Strong").forEachIndexed { n, name ->
                    choice(name, strength == n, keepOpen = true) {
                        Local.setInt(this@PlayerActivity, "vib_strength", n)
                        Bridge().vibrate()
                    }
                }
            }
        }.show()
    }

    /** Zet de doorzichtigheid van de aanraakknoppen en de trilfunctie in de speler. */
    // ---------- eigen knopindeling ----------

    /** Script dat de aanraakknoppen van de speler versleepbaar maakt en de plekken per systeem en stand onthoudt. */
    private fun layoutScript(): String = """
        (function(pid) {
          if (window.__rhLayout) { window.__rhLayout.pid = pid; return 'ok'; }
          var SEL = '.ejs_virtualGamepad_parent .ejs_virtualGamepad_button, .ejs_virtualGamepad_parent .ejs_dpad_main, .ejs_virtualGamepad_parent [class*=ejs_dpad]';
          var L = { pid: pid, editing: false };
          var map = {}, cur = null, id0 = '', sx = 0, sy = 0, bx = 0, by = 0, sel = null, selId = '';
          function key() { return 'rh_layout:' + L.pid + ':' + (window.innerWidth > window.innerHeight ? 'l' : 'p'); }
          function items() {
            var out = [], all = document.querySelectorAll(SEL);
            for (var i = 0; i < all.length; i++) {
              var skip = false;
              for (var j = 0; j < out.length; j++) { if (out[j].contains(all[i])) { skip = true; break; } }
              if (!skip) out.push(all[i]);
            }
            return out;
          }
          function idOf(e, i) { return i + ':' + (((e.textContent || '').trim().slice(0, 8)) || String(e.className || '').slice(0, 24)); }
          function load() { try { return JSON.parse(localStorage.getItem(key()) || '{}'); } catch (x) { return {}; } }
          function put(e, o) { e.style.translate = o ? (o[0] + 'px ' + o[1] + 'px') : ''; e.style.scale = (o && o[2]) ? String(o[2]) : ''; }
          L.apply = function() {
            var m = load(), its = items();
            for (var i = 0; i < its.length; i++) put(its[i], m[idOf(its[i], i)]);
          };
          function pt(e) { return (e.changedTouches && e.changedTouches[0]) || e; }
          function down(e) {
            if (!L.editing) return;
            var its = items(), hit = -1;
            for (var i = 0; i < its.length; i++) { if (its[i].contains(e.target)) { hit = i; break; } }
            if (hit < 0) return;
            e.preventDefault(); e.stopPropagation();
            var t = pt(e);
            cur = its[hit]; id0 = idOf(cur, hit);
            var o = map[id0] || [0, 0, 1];
            bx = o[0]; by = o[1]; sx = t.clientX; sy = t.clientY;
            for (var k = 0; k < its.length; k++) its[k].style.outline = '1.5px dashed rgba(255,255,255,0.7)';
            cur.style.outline = '2.5px solid #ffffff';
            sel = cur; selId = id0;
          }
          function move(e) {
            if (!L.editing || !cur) return;
            e.preventDefault(); e.stopPropagation();
            var t = pt(e);
            var o = [Math.round(bx + t.clientX - sx), Math.round(by + t.clientY - sy), (map[id0] && map[id0][2]) || 1];
            map[id0] = o; put(cur, o);
          }
          function up(e) {
            if (!L.editing || !cur) return;
            e.preventDefault(); e.stopPropagation();
            cur = null;
          }
          L.size = function(d) {
            if (!sel) return 0;
            var o = map[selId] || [0, 0, 1];
            var s = Math.max(0.5, Math.min(2.2, (o[2] || 1) + d));
            map[selId] = [o[0], o[1], Math.round(s * 100) / 100];
            put(sel, map[selId]);
            return s;
          };
          var opt = { capture: true, passive: false };
          document.addEventListener('touchstart', down, opt);
          document.addEventListener('touchmove', move, opt);
          document.addEventListener('touchend', up, opt);
          document.addEventListener('touchcancel', up, opt);
          L.edit = function() {
            map = load(); L.editing = true; sel = null;
            var its = items();
            for (var i = 0; i < its.length; i++) its[i].style.outline = '1.5px dashed rgba(255,255,255,0.7)';
            return its.length;
          };
          L.done = function() {
            L.editing = false; cur = null;
            try { localStorage.setItem(key(), JSON.stringify(map)); } catch (x) {}
            var its = items();
            for (var i = 0; i < its.length; i++) its[i].style.outline = '';
          };
          L.reset = function() {
            map = {};
            try { localStorage.removeItem(key()); } catch (x) {}
            var its = items();
            for (var i = 0; i < its.length; i++) put(its[i], null);
          };
          window.addEventListener('resize', function() { setTimeout(L.apply, 400); });
          window.__rhLayout = L;
          return 'ok';
        })(${game?.platformId ?: -1});
    """.trimIndent()

    private fun applyLayout() {
        web.evaluateJavascript(layoutScript() + "\nwindow.__rhLayout && window.__rhLayout.apply();", null)
    }

    private fun startEditButtons() {
        if (flexTop > 0) {
            Toast.makeText(this, "Not available in folded mode", Toast.LENGTH_SHORT).show()
            return
        }
        if (padOn()) {
            Toast.makeText(this, "Not available with the own controller. Choose RomM's buttons under Controller.", Toast.LENGTH_LONG).show()
            return
        }
        web.evaluateJavascript(layoutScript() + "\nwindow.__rhLayout.edit();") { r ->
            val n = r?.trim('"')?.toIntOrNull() ?: 0
            if (n <= 0) {
                Toast.makeText(this, "No touch buttons found on this screen", Toast.LENGTH_SHORT).show()
                return@evaluateJavascript
            }
            editingButtons = true
            pauseJs(true)
            menuBtn.visibility = View.INVISIBLE
            editBar.visibility = View.VISIBLE
        }
    }

    private fun finishEditButtons() {
        if (!editingButtons) return
        editingButtons = false
        web.evaluateJavascript("window.__rhLayout&&window.__rhLayout.done();", null)
        pauseJs(false)
        editBar.visibility = View.GONE
        menuBtn.visibility = View.VISIBLE
        Toast.makeText(this, "Button layout saved for this system", Toast.LENGTH_SHORT).show()
    }

    private fun applyTouchPrefs() {
        val op = Local.getInt(this, "btn_opacity", 100) / 100f
        val vib = Local.getInt(this, "btn_vibrate", 1)
        val flex = if (flexTop > 0 || padOn()) 1 else 0
        val js = """
            (function(op, vib, flex) {
              var st = document.getElementById('rh-style');
              if (!st) { st = document.createElement('style'); st.id = 'rh-style'; document.head.appendChild(st); }
              st.textContent = '.ejs_virtualGamepad_parent{opacity:' + op + ' !important;' + (flex ? 'display:none !important;' : '') + '}';
              window.__rhVib = vib;
              if (!window.__rhVibHook) {
                window.__rhVibHook = true;
                document.addEventListener('touchstart', function(e) {
                  if (!window.__rhVib || !window.RHBridge) return;
                  var t = e.target;
                  if (!t || !t.closest) return;
                  var p = t.closest('.ejs_virtualGamepad_parent');
                  if (p && t !== p) window.RHBridge.vibrate();
                }, true);
              }
            })($op, $vib, $flex);
        """.trimIndent()
        web.evaluateJavascript(js, null)
        hideEmulatorMenu()
        applyLayout()
    }

    /**
     * Verbergt de menuknop en de menubalk van EmulatorJS zodra het spel draait, zodat alleen ons menu overblijft.
     * Via "Emulator menu" (class rh-emu) is de balk tijdelijk weer zichtbaar.
     */
    private fun hideEmulatorMenu() {
        val js = """
            (function() {
              if (!document.getElementById('rh-menu')) {
                var st = document.createElement('style'); st.id = 'rh-menu';
                st.textContent = 'html.rh-run .ejs_virtualGamepad_open{display:none !important;}' +
                  'html.rh-run:not(.rh-emu) .ejs_menu_bar{display:none !important;}';
                document.head.appendChild(st);
              }
              if (window.__rhMenuTimer) return;
              window.__rhMenuTimer = setInterval(function() {
                var e = window.EJS_emulator;
                document.documentElement.classList.toggle('rh-run', !!(e && e.started && !e.failedToStart));
                var bar = document.querySelector('.ejs_menu_bar');
                if (window.__rhEmuOpen && (!bar || bar.classList.contains('ejs_menu_bar_hidden'))) {
                  window.__rhEmuOpen = false;
                  document.documentElement.classList.remove('rh-emu');
                }
              }, 500);
            })();
        """.trimIndent()
        web.evaluateJavascript(js, null)
    }

    private fun startTick() {
        if (overlayGone && tickStart == 0L) tickStart = System.currentTimeMillis()
    }

    private fun stopTick() {
        val g = game
        if (tickStart > 0L && g != null) Local.addPlayTime(this, g, System.currentTimeMillis() - tickStart)
        tickStart = 0L
    }

    /** Drukt op een knop van de speler zelf (Save State / Load Latest State). Dit hangt af van hoe RomM de pagina opbouwt. */
    private fun clickEmulatorButton(kind: String, okText: String?, onDone: ((Boolean) -> Unit)? = null) {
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
            if (okText != null) {
                Toast.makeText(
                    this,
                    if (ok) okText else "Button not found. Use the player's own menu.",
                    Toast.LENGTH_SHORT
                ).show()
            }
            if (ok && kind == "save") Local.setHasSave(this, romId, true)
            onDone?.invoke(ok)
        }
    }

    /** Wisselt de schermindeling van Nintendo DS-games (twee schermen boven elkaar, naast elkaar, of een enkel scherm). */
    private fun showDsLayout() {
        val names = arrayOf("Top and bottom", "Side by side", "Top screen only", "Bottom screen only")
        val values = arrayOf("Top/Bottom", "Left/Right", "Top Only", "Bottom Only")
        Sheet(this, "DS screen layout") {
            for ((which, n) in names.withIndex()) choice(n, false) {
                // Een keuze uit dit menu gaat voor: eerst het inzoomen van de wisselknop uitzetten.
                dsView = -1
                applyDsView()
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
                        this@PlayerActivity,
                        if (ok) "Screen layout changed" else "That didn't work. Try the player's own settings menu.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }.show()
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
        stopTick()
        if (::web.isInitialized) web.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::web.isInitialized) web.onResume()
        startTick()
    }

    override fun onDestroy() {
        try { tracker?.removeWindowLayoutInfoListener(layoutListener) } catch (e: Exception) { }
        main.removeCallbacksAndMessages(null)
        if (::web.isInitialized) {
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }

    companion object {
        private const val LOAD_STATE = """(function(){
  var e = window.EJS_emulator;
  if (!e) return {};
  // textElem wordt pas leeggemaakt nadat de game gestart is; soms komt 'started' daarna niet meer.
  if (e.started || e.textElem === null) return {started: true};
  var t = e.textElem ? (e.textElem.innerText || '') : '';
  if (e.failedToStart) return {error: t || 'The emulator failed to start.'};
  var keys = ['Download Game Core','Decompress Game Core','Download Game BIOS','Decompress Game BIOS','Download Game Data','Decompress Game Data','Download Game State','Download Game Patch','Decompress Game Patch','Download Game Parent','Decompress Game Parent'];
  for (var i = 0; i < keys.length; i++) {
    var l = e.localization(keys[i]);
    if (t.indexOf(l) === 0) return {key: keys[i], rest: t.slice(l.length)};
  }
  return {};
})()"""
    }
}
