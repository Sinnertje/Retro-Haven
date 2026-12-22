package nl.ourhaven.retrohaven.tv

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import nl.ourhaven.retrohaven.Api
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Img
import nl.ourhaven.retrohaven.Local
import nl.ourhaven.retrohaven.Play
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.dp
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

/**
 * Speelt een spel in de speler van RomM (EmulatorJS). De app leest zelf de controllers uit en geeft
 * de knoppen door aan de emulator, zodat instellen en twee spelers altijd hetzelfde werken.
 */
class PlayerActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private lateinit var loading: Loading
    private lateinit var menu: View
    private lateinit var controls: Controls
    private var slug = ""
    /** Het systeem van deze game, voor de schermkeuze. Leeg tot RomM het verteld heeft. */
    private var system = ""
    private var lastPad: InputDevice? = null
    private lateinit var favorite: MenuRow
    private lateinit var diag: Diag
    private var lastReply = 0L
    private lateinit var resume: View
    private val main = Handler(Looper.getMainLooper())
    private var romId = -1
    private var running = false
    private var playScript: String? = null
    /** Zelf gekozen emulator; die dwingen we af in de speler. */
    private var chosenCore: String? = null
    private var reloaded = false
    private var resumeUrl: String? = null
    /** Start fresh: de speler krijgt geen save states te zien en begint dus vooraan. */
    private var fresh = false
    private var resumeData: ByteArray? = null
    private var resumeUntil = Long.MAX_VALUE
    private var fast = false
    private var quitting = false
    private var startedAt = 0L
    private var lastState = ""
    private var screenStyle = Settings.ORIGINAL
    private var borders: Borders? = null
    private lateinit var root: FrameLayout
    private var artColor = Color.rgb(84, 91, 170)
    private var artCover: Bitmap? = null
    private var artPicture: Bitmap? = null
    /** Het rijtje met schermkeuzes naast het pauzemenu. */
    private lateinit var screens: View
    private lateinit var screenList: LinearLayout
    private lateinit var screenRow: MenuRow
    private lateinit var colorRow: MenuRow
    private var gbRow: MenuRow? = null
    private var gbaRow: MenuRow? = null
    private var sharpOn = false
    /** Het eigen menu van de emulator staat open; de controller bedient dan dat menu. */
    private var emuMenu = false
    private val thumbs = ArrayList<View>()
    /** Grootte van het bestand dat nu binnenkomt (game, emulator of BIOS), 0 als de server die niet noemt. */
    @Volatile
    private var total = 0L
    /** Grootte van de game. */
    @Volatile
    private var romSize = 0L
    private var tickStart = 0L
    private var game: Game? = null
    /** Systemen met een analoge stick; bij de rest werkt de stick als kruis. */
    private var analog = false
    private var base = ""
    private var token = ""
    private var retried = false
    private var failed = false
    private var comboDown = false
    private var selectHeld = false
    /** De knop die nu als snelknop is ingedrukt; het loslaten gaat ook niet naar het spel. */
    private var quickDown = 0
    private var rewinding = false
    /** Menuknoppen lang vasthouden: bewaren en terug naar het startscherm. */
    private val holdQuit = Runnable {
        comboDown = false
        releaseAll()
        quit()
    }

    private val players = HashMap<Int, Int>()
    private val keys = Array(2) { HashSet<Int>() }
    private val axes = Array(2) { HashMap<Int, Int>() }
    private val sent = Array(2) { HashMap<Int, Int>() }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val base = Store.base(this)
        val token = Store.token(this)
        romId = intent.getIntExtra("romId", -1)
        if (token == null || romId < 0) {
            finish()
            return
        }
        val name = intent.getStringExtra("name") ?: ""
        resumeUrl = intent.getStringExtra("stateUrl")
        fresh = intent.getBooleanExtra("fresh", false)
        val host = java.net.URI(base).host
        this.base = base
        this.token = token
        val pid = intent.getIntExtra("pid", -1)
        val old = (Local.recent(this) + Local.favorites(this)).firstOrNull { it.id == romId }
        game = Game(romId, name, intent.getStringExtra("cover") ?: old?.coverUrl, pid)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        web = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable = false
        }
        root.addView(web, FrameLayout.LayoutParams(-1, -1))
        screenStyle = Settings.screen(this)
        makeBorders()
        loading = Loading(this, name)
        loading.cover(game?.coverUrl)
        artwork()
        root.addView(loading, FrameLayout.LayoutParams(-1, -1))
        menu = buildMenu()
        root.addView(menu, FrameLayout.LayoutParams(-1, -1))
        controls = Controls(this).apply { visibility = View.GONE }
        root.addView(controls, FrameLayout.LayoutParams(-1, -1))
        diag = Diag(this).apply { visibility = View.GONE }
        root.addView(diag, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, root).hide(WindowInsetsCompat.Type.systemBars())

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                diag.add("${m.messageLevel().name.take(1)} ${m.message()}")
                return true
            }
        }
        web.webViewClient = object : WebViewClient() {
            // Zonder dit sluit Android de hele app als de speler crasht (vaak te weinig geheugen).
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                // Na het afsluiten stoppen we de speler zelf; dan is er niets te melden.
                if (isFinishing || isDestroyed) return true
                diag.add(if (detail.didCrash()) "APP: the player crashed" else "APP: Android stopped the player (out of memory)")
                running = false
                failed = true
                main.removeCallbacks(watch)
                menu.visibility = View.GONE
                diag.visibility = View.VISIBLE
                diag.refresh("player gone", romSize)
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                view.evaluateJavascript(NO_WEB_GAMEPADS, null)
                view.evaluateJavascript(authScript(), null)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                if (!running && url != null && url.startsWith("$base/login")) loginShown()
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (url == null || !url.contains("/ejs")) return
                val script = playScript
                if (script != null && !reloaded) {
                    view.evaluateJavascript(script) { r ->
                        reloaded = true
                        if (r?.contains("changed") == true) view.reload() else onPageFinished(view, url)
                    }
                    return
                }
                view.evaluateJavascript(NO_WEB_GAMEPADS, null)
                view.evaluateJavascript(authScript(), null)
                pressPlay()
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (request.method != "GET") return null
                var u = request.url
                if (u.scheme != "https" || u.host != host) return null
                // Start je vanaf een gekozen stand, dan krijgt RomM die stand.
                val wanted = resumeUrl
                if (wanted != null && System.currentTimeMillis() < resumeUntil &&
                    Regex("/api/states/\\d+/content").matches(u.path ?: "")) u = android.net.Uri.parse(wanted)
                // Staat de game al op het apparaat, dan komt hij uit dat bestand.
                val isGame = (u.path ?: "").startsWith("/api/roms/$romId/content/")
                val saved = if (isGame) Downloads.file(this@PlayerActivity, romId, u.toString()) else null
                if (saved != null && saved.isFile && sameAsServer(u.toString(), saved.length())) {
                    saved.setLastModified(System.currentTimeMillis())
                    total = saved.length()
                    romSize = saved.length()
                    diag.add("APP: game from this device, ${saved.length()} bytes")
                    val headers = hashMapOf("Content-Length" to saved.length().toString())
                    return WebResourceResponse("application/octet-stream", null, 200, "OK", headers, saved.inputStream())
                }
                return try {
                    val c = URL(u.toString()).openConnection() as HttpURLConnection
                    c.connectTimeout = 15000
                    c.readTimeout = 60000
                    for ((k, v) in request.requestHeaders) {
                        if (k.equals("Authorization", true) || k.equals("Accept-Encoding", true) || k.equals("Cookie", true)) continue
                        if (fresh && k.equals("If-None-Match", true)) continue
                        c.setRequestProperty(k, v)
                    }
                    c.setRequestProperty("Authorization", "Bearer $token")
                    // Grote bestanden niet ingepakt ophalen, dan weten we de grootte.
                    val big = (u.path ?: "").let { it.contains("/content") || it.contains("/cores/") }
                    if (big) c.setRequestProperty("Accept-Encoding", "identity")
                    val code = c.responseCode
                    val what = u.path ?: ""
                    if (code >= 400 || what.contains("/content") || what.contains("/cores/"))
                        diag.add("APP: $code ${c.contentLengthLong} bytes $what")
                    if (code in 300..399) return null
                    val path = u.path ?: ""
                    if (code < 400 && (path.contains("/content") || path.contains("/cores/"))) total = c.contentLengthLong.coerceAtLeast(0L)
                    if (code < 400 && path.contains("/roms/") && path.contains("/content")) romSize = c.contentLengthLong.coerceAtLeast(0L)
                    var stream = if (code < 400) c.inputStream else (c.errorStream ?: return null)
                    // Start fresh: haal de save states uit de gegevens van de game (op de server blijft alles staan).
                    if (fresh && code < 400 && path == "/api/roms/$romId") {
                        val rom = JSONObject(stream.use { it.readBytes() }.toString(Charsets.UTF_8))
                        rom.put("user_states", org.json.JSONArray())
                        stream = rom.toString().toByteArray(Charsets.UTF_8).inputStream()
                    }
                    if (saved != null && code == 200) stream = Downloads.keep(this@PlayerActivity, stream, saved, c.contentLengthLong)
                    val ct = c.contentType ?: "application/octet-stream"
                    val enc = Regex("charset=([^;]+)", RegexOption.IGNORE_CASE).find(ct)?.groupValues?.get(1)?.trim()
                    val skip = setOf("content-type", "content-encoding", "transfer-encoding", "set-cookie") +
                        if (fresh && path == "/api/roms/$romId") setOf("content-length", "etag") else emptySet()
                    val headers = HashMap<String, String>()
                    // Content-Length blijft staan: daarmee kan de speler de voortgang tonen.
                    for ((k, v) in c.headerFields) {
                        if (k == null || v == null || k.lowercase() in skip) continue
                        headers[k] = v.joinToString(",")
                    }
                    val reason = c.responseMessage?.takeIf { it.isNotBlank() } ?: "OK"
                    WebResourceResponse(ct.substringBefore(';').trim(), enc, code, reason, headers, stream)
                } catch (e: Exception) {
                    diag.add("APP: ${e.javaClass.simpleName} ${u.path}")
                    null
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    menu.visibility == View.VISIBLE && screens.visibility == View.VISIBLE -> closeScreens()
                    menu.visibility == View.VISIBLE -> hideMenu()
                    emuMenu -> emulatorNav("back")
                    !running -> finish()
                    else -> showMenu()
                }
            }
        })

        Thread {
            val core = intent.getStringExtra("stateCore")?.takeIf { it.isNotBlank() }
            val options = Play.load(base, token, romId)
            // Eerder zonder hoes onthouden: haal hem alsnog op.
            val found = if (game?.coverUrl == null) try { Api.cover(base, token, romId) } catch (e: Exception) { null } else null
            val script = options?.let { Play.script(this, romId, it, core) }
            resumeData = resumeUrl?.let { url ->
                try {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 15000
                    c.readTimeout = 60000
                    c.setRequestProperty("Authorization", "Bearer $token")
                    if (c.responseCode in 200..299) c.inputStream.use { it.readBytes() } else null
                } catch (e: Exception) {
                    null
                }
            }
            main.post {
                if (isFinishing) return@post
                val known = game
                if (found != null && known != null) {
                    val full = known.copy(coverUrl = found)
                    game = full
                    Local.addRecent(this, full)
                    loading.cover(found)
                }
                slug = options?.slug?.lowercase().orEmpty()
                analog = options?.slug?.lowercase() in setOf("n64", "psx", "ps", "psp", "ngc")
                playScript = script
                chosenCore = options?.let { Play.chosenCore(this, romId, it, core) }
                startedAt = System.currentTimeMillis()
                openPlayer()
                main.postDelayed(watch, 1000)
                main.postDelayed(stuck, 1000)
            }
        }.start()

        game?.let {
            Local.addRecent(this, it)
            if (Local.statusOf(this, romId) == 0) Local.setStatus(this, it, 2)
        }
    }

    /** Klopt het bewaarde bestand nog met dat op de server? Zonder antwoord gebruiken we het bestand. */
    private fun sameAsServer(address: String, size: Long): Boolean = try {
        val c = URL(address).openConnection() as HttpURLConnection
        c.requestMethod = "HEAD"
        c.connectTimeout = 10000
        c.readTimeout = 10000
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Accept-Encoding", "identity")
        val server = if (c.responseCode == 200) c.contentLengthLong else -1L
        server <= 0 || server == size
    } catch (e: Exception) {
        true
    }

    /** Begint altijd zonder cookies van een vorig spel; de app logt in met zijn eigen sleutel. */
    private fun openPlayer() {
        CookieManager.getInstance().removeAllCookies {
            if (!isFinishing) web.loadUrl("$base/rom/$romId/ejs")
        }
    }

    /** Ook wat de pagina zelf verstuurt (speeltijd, standen) krijgt de sleutel mee, anders volgt de inlogpagina. */
    private fun authScript(): String {
        val auth = JSONObject.quote("Bearer $token")
        val origin = JSONObject.quote(base.trimEnd('/'))
        return """
            (function(auth, origin) {
              if (location.origin !== origin || window.__retroAuth) return;
              window.__retroAuth = true;
              function own(u) { try { return new URL(u, location.href).origin === origin; } catch (e) { return false; } }
              var open = XMLHttpRequest.prototype.open;
              XMLHttpRequest.prototype.open = function(method, url) {
                var r = open.apply(this, arguments);
                if (own(url)) this.setRequestHeader('Authorization', auth);
                return r;
              };
              var f = window.fetch;
              window.fetch = function(input, init) {
                var req = new Request(input, init);
                if (own(req.url)) req.headers.set('Authorization', auth);
                return f.call(window, req);
              };
            })($auth, $origin);
        """.trimIndent()
    }

    /** RomM toont de inlogpagina: eerst een keer opnieuw, daarna zeggen wat er mis is. */
    private fun loginShown() {
        if (failed) return
        loading.visibility = View.VISIBLE
        if (!retried) {
            retried = true
            startedAt = System.currentTimeMillis()
            loading.progress("Opening RomM", null)
            openPlayer()
            return
        }
        failed = true
        main.removeCallbacks(watch)
        Thread {
            val code = try {
                val c = URL("$base/api/users/me").openConnection() as HttpURLConnection
                c.connectTimeout = 15000
                c.readTimeout = 15000
                c.setRequestProperty("Authorization", "Bearer $token")
                c.responseCode
            } catch (e: Exception) {
                0
            }
            val why = when (code) {
                0 -> "No connection with the server."
                401 -> "RomM doesn't accept the pairing anymore (error 401)."
                403, 429 -> "The server is blocking this device (error $code)."
                200 -> "The pairing works, but RomM still asked to log in."
                else -> "The server answered with error $code."
            }
            main.post { loading.fail(why) }
        }.start()
    }

    /** Drukt op de Play-knop van RomM. */
    private fun pressPlay() {
        web.evaluateJavascript(
            """
            (function() {
              if (window.__retroAutoPlay) clearInterval(window.__retroAutoPlay);
              // De gekozen emulator rechtstreeks afdwingen: RomM pakt anders soms toch de eerste uit zijn lijst.
              var core = __CORE__;
              if (core) {
                Object.defineProperty(window, 'EJS_core', { configurable: true, get: function() { return core; }, set: function(v) {
                  if (v !== core) console.log('emulator forced: ' + core + ' instead of ' + v);
                } });
              }
              // De app bewaart de games zelf; de speler hoeft dat niet ook nog te doen.
              Object.defineProperty(window, 'EJS_CacheLimit', { configurable: true, get: function() { return 0; }, set: function() {} });
              // Alles wat de speler en de emulator melden doorgeven aan de app.
              if (!window.__retroLog) {
                window.__retroLog = true;
                window.addEventListener('error', function(e) { console.error('JS: ' + e.message + ' ' + (e.filename || '').split('/').pop() + ':' + e.lineno); });
                window.addEventListener('unhandledrejection', function(e) { console.error('JS promise: ' + (e.reason && e.reason.message || e.reason)); });
                var runtime = window.EJS_Runtime;
                var wrap = function(orig) {
                  return function(cfg) {
                    cfg.print = cfg.printErr = function(m) { console.log('core: ' + m); };
                    cfg.onAbort = function(m) { console.error('core abort: ' + m); };
                    console.log('emulator loading');
                    return orig.apply(this, arguments).then(function(mod) {
                      // Grote games niet nog eens kopiëren: de nagemaakte schijf neemt het blok geheugen over.
                      var write = mod.FS && mod.FS.writeFile;
                      if (write) mod.FS.writeFile = function(path, data, opts) {
                        if (data && data.BYTES_PER_ELEMENT === 1 && data.byteLength > 33554432) {
                          opts = Object.assign({}, opts, { canOwn: true });
                          console.log('game not copied: ' + data.byteLength + ' bytes');
                        }
                        return write.call(this, path, data, opts);
                      };
                      var call = mod.callMain;
                      mod.callMain = function(args) {
                        args.unshift('-v');
                        console.log('game starting: ' + args.join(' '));
                        var r = call.apply(this, arguments);
                        console.log('game started');
                        return r;
                      };
                      return mod;
                    });
                  };
                };
                if (runtime) runtime = wrap(runtime);
                Object.defineProperty(window, 'EJS_Runtime', {
                  configurable: true,
                  get: function() { return runtime; },
                  set: function(v) { runtime = v ? wrap(v) : v; }
                });
              }
              // Grotere geluidsbuffer (128 in plaats van 64 ms) tegen haperen.
              if (!window.__retroAudio) window.__retroAudio = setInterval(function() {
                var g = window.EJS_GameManager;
                if (!g || !g.prototype.getRetroArchCfg) return;
                clearInterval(window.__retroAudio);
                var cfg = g.prototype.getRetroArchCfg;
                g.prototype.getRetroArchCfg = function() {
                  // Terugspoelen alleen aanzetten als er een knop voor is, want het kost snelheid.
                  if (__REWIND__ && this.EJS) this.EJS.rewindEnabled = true;
                  var text = cfg.apply(this, arguments).replace('audio_latency = 64', 'audio_latency = 128');
                  // PlayStation: een DualShock (met twee sticks) in beide poorten, sommige games eisen die.
                  try {
                    if (this.EJS.getCore() === 'pcsx_rearmed') {
                      var fs = this.FS, dir = '/remaps/PCSX-ReARMed';
                      try { fs.mkdir('/remaps'); } catch (x) {}
                      try { fs.mkdir(dir); } catch (x) {}
                      var pads = 'input_libretro_device_p1 = "517"\n' + 'input_libretro_device_p2 = "517"\n';
                      fs.writeFile(dir + '/PCSX-ReARMed.rmp', pads);
                      text += 'input_remapping_directory = "/remaps"\n' + 'auto_remaps_enable = "true"\n' + pads;
                    }
                  } catch (x) {}
                  return text;
                };
              }, 30);
              var tries = 0;
              window.__retroAutoPlay = setInterval(function() {
                tries++;
                var btns = document.querySelectorAll('button');
                for (var i = 0; i < btns.length; i++) {
                  if ((btns[i].innerText || '').trim().toLowerCase() === 'play') { btns[i].click(); clearInterval(window.__retroAutoPlay); return; }
                }
                if (tries > 60) clearInterval(window.__retroAutoPlay);
              }, 500);
            })();
            """.trimIndent().replace("__CORE__", chosenCore?.let { JSONObject.quote(it) } ?: "null")
                .replace("__REWIND__", (Pad.quick(this, "rewind") != null && slug !in Pad.NO_REWIND).toString()), null
        )
    }

    /** Wacht tot het spel draait en laat intussen zien hoe ver het is; dan verdwijnt het laadscherm. */
    private val watch = object : Runnable {
        override fun run() {
            if (running || failed || isFinishing) return
            web.evaluateJavascript(LOAD_STATE) { r ->
                if (running || failed) return@evaluateJavascript
                lastReply = System.currentTimeMillis()
                val state = try { JSONObject(r ?: "") } catch (e: Exception) { null }
                if (state?.optBoolean("started") == true) {
                    running = true
                    loading.visibility = View.GONE
                    tickStart = System.currentTimeMillis()
                    web.evaluateJavascript(HIDE_TOUCH, null)
                    web.evaluateJavascript(NO_WEB_GAMEPADS, null)
                    applyResume()
                    applyPicture()
                    main.post(fit)
                } else {
                    if (state != null) showState(state)
                    // Een minuut niets nieuws: toch het scherm van RomM laten zien, met een eventuele foutmelding.
                    if (System.currentTimeMillis() - startedAt > 60000) loading.visibility = View.GONE
                    main.postDelayed(this, 400)
                }
            }
        }
    }

    /** Plaatjes voor het laadscherm en de randen. */
    private fun artwork() {
        game?.coverUrl?.let { url ->
            Img.bitmap(url.replace("/cover/small.", "/cover/big."), base, token) { artCover = it; borders?.cover = it }
        }
        Thread {
            val info = try { Api.gameInfo(base, token, romId) } catch (e: Exception) { null } ?: return@Thread
            main.post {
                if (isFinishing) return@post
                system = info.slug.lowercase()
                val chosen = Settings.screen(this, system)
                if (chosen != screenStyle) {
                    screenStyle = chosen
                    makeBorders()
                    refit()
                }
                val color = Tv.accentFor(info.slug)
                artColor = color
                borders?.color = color
                loading.backdrop(null, color)
                info.screenshots.firstOrNull()?.let { url ->
                    Img.bitmap(url, base, token) { if (it != null && !running) loading.backdrop(it, color) }
                }
                if (info.slug.isNotBlank()) {
                    Img.bitmap("$base/assets/romm/resources/system-art/${info.slug}.jpg", base, token, 1920) {
                        artPicture = it
                        borders?.picture = it
                    }
                }
            }
        }.start()
    }

    /** Scherpe pixels en de kleuren van Game Boy (Advance); kan tijdens het spelen. */
    private fun applyPicture() {
        val on = Settings.sharp(this)
        if (on != sharpOn) {
            sharpOn = on
            val script = if (on) {
                "e.config.shaders=e.config.shaders||{};" +
                    "e.config.shaders['retro-sharp']={shader:{type:'text',value:" + JSONObject.quote(SHARP_PRESET) + "}," +
                    "resources:[{name:'retro-sharp.glsl',type:'text',value:" + JSONObject.quote(SHARP_SHADER) + "}]};" +
                    "try{e.Module.FS.mkdir('/shader');}catch(x){}e.enableShader('retro-sharp');"
            } else "e.enableShader('disabled');"
            web.evaluateJavascript("try{var e=window.EJS_emulator;$script}catch(x){console.error('shader: '+x);}", null)
        }
        val gb = Settings.gbColors(this)
        val colorization = if (gb == 0) "disabled" else if (gb == 1) "internal" else "auto"
        // Bij "Color" zoekt de emulator zelf kleuren bij de game; kent hij die niet, dan niet terugvallen op groen.
        val palette = if (gb == 1) "GB - DMG" else "GBC - Blue"
        val gba = if (Settings.gbaFix(this)) "GBA" else "OFF"
        web.evaluateJavascript(
            "try{var g=EJS_emulator.gameManager;g.setVariable('gambatte_gb_internal_palette','$palette');" +
                "g.setVariable('gambatte_gb_colorization','$colorization');g.setVariable('mgba_color_correction','$gba');}catch(e){}", null
        )
    }

    private fun newBorders(style: Int, maxPx: Int = 1920) = Borders(this, style).also { view ->
        view.color = artColor
        view.picture = artPicture
        view.cover = artCover
        Handheld.of(style)?.let { frame ->
            Handheld.load(frame, Settings.frameColor(this, frame.id), base, token, maxPx) {
                view.art = it
                // Nu pas weten we waar de opening zit.
                if (view === borders && !emuMenu) refit()
            }
        }
    }

    /** Zet het scherm weer gewoon en legt daarna de randen van de huidige keuze erover. */
    private fun makeBorders() {
        borders?.let { root.removeView(it) }
        borders = null
        web.scaleX = 1f
        web.scaleY = 1f
        web.translationX = 0f
        web.translationY = 0f
        if (screenStyle >= Settings.COLOR) {
            borders = newBorders(screenStyle).also { root.addView(it, root.indexOfChild(web) + 1, FrameLayout.LayoutParams(-1, -1)) }
        }
    }

    private fun refit() = web.evaluateJavascript(VIDEO_RECT) { place(it) }

    /** Vraagt af en toe de beeldverhouding (die kan in een game wisselen) en past randen of rekken aan. */
    private val fit: Runnable = object : Runnable {
        override fun run() {
            if (isFinishing) return
            if (!emuMenu) refit()
            main.postDelayed(this, 2000)
        }
    }

    private fun place(reply: String?) {
        val v = try { org.json.JSONArray(reply ?: "") } catch (e: Exception) { return }
        val aspect = v.optDouble(0, 0.0).toFloat()
        val wide = web.width.toFloat()
        val high = web.height.toFloat()
        if (aspect.isNaN() || aspect < 0.4f || aspect > 3f || wide <= 0f || high <= 0f) return
        // Het vak van de emulator op de pagina, en daarbinnen het beeld in de juiste verhouding.
        val boxW = v.optDouble(3, 1.0).toFloat() * wide
        val boxH = v.optDouble(4, 1.0).toFloat() * high
        val cx = v.optDouble(1, 0.0).toFloat() * wide + boxW / 2
        val cy = v.optDouble(2, 0.0).toFloat() * high + boxH / 2
        val w = minOf(boxW, boxH * aspect)
        val h = w / aspect
        if (w < 1f || h < 1f) return
        val opening = borders?.art?.frame?.screen
        if (screenStyle >= Settings.FIRST_HANDHELD && opening != null) {
            // Het beeld precies in de opening van het handheld-plaatje.
            val high2 = minOf(opening.height() * high, opening.width() * wide / aspect)
            val wide2 = high2 * aspect
            val x = opening.centerX() * wide
            val y = opening.centerY() * high
            web.pivotX = cx
            web.pivotY = cy
            web.translationX = x - cx
            web.translationY = y - cy
            web.scaleX = high2 / h
            web.scaleY = high2 / h
            borders?.place(android.graphics.RectF(x - wide2 / 2, y - high2 / 2, x + wide2 / 2, y + high2 / 2))
        } else if (screenStyle >= Settings.FIRST_HANDHELD) {
            // Het beeld iets kleiner en in het midden, zodat de handheld eromheen past.
            var high2 = high * 0.84f
            if (high2 * aspect > wide * 0.68f) high2 = wide * 0.68f / aspect
            val wide2 = high2 * aspect
            web.pivotX = cx
            web.pivotY = cy
            web.translationX = wide / 2 - cx
            web.translationY = high / 2 - cy
            web.scaleX = high2 / h
            web.scaleY = high2 / h
            borders?.place(android.graphics.RectF((wide - wide2) / 2, (high - high2) / 2, (wide + wide2) / 2, (high + high2) / 2))
        } else if (screenStyle == Settings.STRETCH) {
            web.pivotX = cx
            web.pivotY = cy
            web.translationX = wide / 2 - cx
            web.translationY = high / 2 - cy
            web.scaleX = wide / w
            web.scaleY = high / h
        } else {
            borders?.place(android.graphics.RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2))
        }
    }

    /** Na 45 seconden zonder voortgang (of bij een fout) komt de foutmelding in beeld. */
    private val stuck = object : Runnable {
        override fun run() {
            if (isFinishing) return
            if (running) {
                diag.visibility = View.GONE
                return
            }
            val now = System.currentTimeMillis()
            if (failed || diag.visibility == View.VISIBLE || now - startedAt > 45000) {
                diag.visibility = View.VISIBLE
                val quiet = if (lastReply > 0 && now - lastReply > 5000) "  (player not answering for ${(now - lastReply) / 1000} s)" else ""
                diag.refresh(lastState.ifEmpty { "opening" } + quiet, romSize)
            }
            main.postDelayed(this, 2000)
        }
    }

    /** Vertaalt de laadmelding van de speler naar een stap en een percentage. */
    private fun showState(state: JSONObject) {
        val key = state.optString("key")
        val rest = state.optString("rest")
        val error = state.optString("error")
        if (error.isNotEmpty()) {
            failed = true
            loading.visibility = View.VISIBLE
            loading.fail(error)
            return
        }
        if (key + rest != lastState) {
            lastState = key + rest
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
        val unpack = key.startsWith("Decompress")
        var percent = Regex("(\\d+)\\s*%").find(rest)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100)
        var info = ""
        val mb = Regex("([\\d.]+)\\s*MB").find(rest)?.groupValues?.get(1)?.toDoubleOrNull()
        if (mb != null) {
            val all = total / 1048576.0
            if (all >= mb && all > 0) {
                percent = (mb * 100 / all).toInt().coerceIn(0, 100)
                info = "$percent%  -  ${mb.toInt()} of ${all.toInt()} MB"
            } else {
                info = "${mb.toInt()} MB"
            }
        }
        if (percent == 100 && key == "Download Game Data") loading.progress("Starting game", null)
        else loading.progress((if (unpack) "Unpacking " else "Downloading ") + what, percent, info)
    }

    private fun applyResume() {
        if (resumeUrl == null) return
        val data = resumeData
        if (data == null) {
            Toast.makeText(this, "Couldn't download that state", Toast.LENGTH_LONG).show()
            return
        }
        resumeUntil = System.currentTimeMillis() + 6000
        val b64 = android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP)
        main.postDelayed({
            web.evaluateJavascript(
                "(function(){try{var b=atob('$b64');var u=new Uint8Array(b.length);for(var i=0;i<b.length;i++)u[i]=b.charCodeAt(i);EJS_emulator.gameManager.loadState(u);return 'ok';}catch(e){return 'err';}})();"
            ) { r ->
                Toast.makeText(this, if (r?.contains("ok") == true) "Continued from your state" else "Couldn't load that state", Toast.LENGTH_SHORT).show()
            }
        }, 2500)
    }

    // ---------- controllers ----------

    /** Speler 1 is de eerste controller waarop je drukt, speler 2 de volgende. */
    private fun player(d: InputDevice?): Int {
        if (d == null || !Pad.isGamepad(d)) return 0
        players[d.id]?.let { return it }
        val present = InputDevice.getDeviceIds().toSet()
        players.keys.retainAll(present)
        val n = if (0 !in players.values) 0 else 1
        players[d.id] = n
        if (n == 1) Toast.makeText(this, "Player 2 joined", Toast.LENGTH_SHORT).show()
        return n
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        // Bij de controllertekening sluit elke knop hem weer.
        if (controls.visibility == View.VISIBLE) {
            if (e.action == KeyEvent.ACTION_UP) controls.visibility = View.GONE
            return true
        }
        if (menu.visibility == View.VISIBLE) return super.dispatchKeyEvent(e)
        if (emuMenu) {
            emulatorKey(e)
            return true
        }
        // Zolang er geen spel draait, gaat Terug altijd terug.
        // Op de controller doet B hetzelfde; die heeft vaak geen Terug-knop.
        if (!running && (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_BUTTON_B)) {
            if (e.action == KeyEvent.ACTION_UP) finish()
            return true
        }
        val gamepad = Pad.isGamepad(e.device)
        if (gamepad && running && quickKey(e)) return true
        // De Terug-knop van de afstandsbediening opent het menu; op sommige controllers is Terug de Select-knop.
        val index = if (e.keyCode == KeyEvent.KEYCODE_BACK) {
            if (gamepad) 2 else null
        } else Pad.map(this, e.device, Pad.group(slug))[e.keyCode]
        if (gamepad) lastPad = e.device
        if (index == null) return super.dispatchKeyEvent(e)
        if (!running) {
            // Start het spel niet vanzelf, dan drukt de onderste knop opnieuw op Play.
            if (e.action == KeyEvent.ACTION_UP && index == 0) pressPlay()
            return true
        }
        val p = player(e.device)
        if (e.action == KeyEvent.ACTION_DOWN) {
            if (e.repeatCount > 0) return true
            keys[p].add(index)
        } else {
            keys[p].remove(index)
        }
        update(p, index)
        // Kort indrukken opent het menu, 1,5 seconde vasthouden stopt het spel.
        val full = keys[p].containsAll(Pad.COMBOS[Pad.combo(this)].second)
        if (full && !comboDown) {
            comboDown = true
            main.postDelayed(holdQuit, 1500)
        } else if (!full && comboDown) {
            comboDown = false
            main.removeCallbacks(holdQuit)
            showMenu()
        }
        return true
    }

    /** Snel opslaan of laden. Geeft true als deze druk niet meer naar het spel mag. */
    private fun quickKey(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_BUTTON_SELECT || e.keyCode == KeyEvent.KEYCODE_BACK) {
            selectHeld = e.action == KeyEvent.ACTION_DOWN
            return false
        }
        if (e.keyCode == quickDown) {
            if (e.action == KeyEvent.ACTION_UP) {
                quickDown = 0
                rewind(false)
            }
            return true
        }
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount > 0) return false
        fun hit(id: String) = Pad.quick(this, id)?.let { it.key == e.keyCode && (!it.select || selectHeld) } == true
        // Eerst de keuze met Select, anders wint de losse knop het daarvan.
        val id = listOf("save", "load", "rewind").filter { hit(it) }.maxByOrNull { if (Pad.quick(this, it)!!.select) 1 else 0 } ?: return false
        quickDown = e.keyCode
        when (id) {
            "save" -> emulator("['save state','savestate']", "Saving state")
            "load" -> emulator("['load latest','load state','loadstate']", "Loading latest state")
            else -> if (slug in Pad.NO_REWIND) Toast.makeText(this, "No rewind on this system", Toast.LENGTH_SHORT).show() else rewind(true)
        }
        return true
    }

    /** Spoelt terug zolang de knop ingedrukt is (knop 28 van de emulator). */
    private fun rewind(on: Boolean) {
        if (rewinding == on) return
        rewinding = on
        web.evaluateJavascript("try{EJS_emulator.gameManager.simulateInput(0,28,${if (on) 1 else 0});}catch(e){}", null)
    }

    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        if (menu.visibility == View.VISIBLE || emuMenu || !running ||
            e.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK ||
            e.action != MotionEvent.ACTION_MOVE
        ) return super.dispatchGenericMotionEvent(e)
        val p = player(e.device)
        val x = e.getAxisValue(MotionEvent.AXIS_X)
        val y = e.getAxisValue(MotionEvent.AXIS_Y)
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val stick = !analog
        set(p, 4, if (hy < -0.5f || (stick && y < -0.5f)) 1 else 0)
        set(p, 5, if (hy > 0.5f || (stick && y > 0.5f)) 1 else 0)
        set(p, 6, if (hx < -0.5f || (stick && x < -0.5f)) 1 else 0)
        set(p, 7, if (hx > 0.5f || (stick && x > 0.5f)) 1 else 0)
        if (analog) {
            stick(p, 16, x)
            stick(p, 18, y)
        }
        stick(p, 20, e.getAxisValue(MotionEvent.AXIS_Z))
        stick(p, 22, e.getAxisValue(MotionEvent.AXIS_RZ))
        val lt = max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
        val rt = max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
        set(p, 12, if (lt > 0.4f) 1 else 0)
        set(p, 13, if (rt > 0.4f) 1 else 0)
        return true
    }

    /** Een analoge as: plus is nummer first, min is first + 1. */
    private fun stick(p: Int, first: Int, v: Float) {
        val value = if (abs(v) < 0.15f) 0 else (v * 32767).toInt().coerceIn(-32767, 32767)
        set(p, first, if (value > 0) value else 0)
        set(p, first + 1, if (value < 0) -value else 0)
    }

    private fun set(p: Int, index: Int, value: Int) {
        if ((axes[p][index] ?: 0) == value) return
        axes[p][index] = value
        update(p, index)
    }

    /** Stuurt de knop door als er iets veranderde (knop of as). */
    private fun update(p: Int, index: Int) {
        val value = if (index in keys[p]) 1 else axes[p][index] ?: 0
        if ((sent[p][index] ?: 0) == value) return
        sent[p][index] = value
        // De knoppen op het handheld-plaatje volgen speler 1.
        if (p == 0) borders?.press(sent[0].filterValues { it != 0 }.keys.toSet())
        web.evaluateJavascript("try{EJS_emulator.gameManager.simulateInput($p,$index,$value);}catch(e){}", null)
    }

    private fun releaseAll() {
        comboDown = false
        selectHeld = false
        quickDown = 0
        rewind(false)
        main.removeCallbacks(holdQuit)
        for (p in 0..1) {
            keys[p].clear()
            axes[p].clear()
            for (i in sent[p].keys.toList()) update(p, i)
        }
    }

    // ---------- menu ----------

    private fun buildMenu(): View {
        val card = menuPanel()
        card.menuTitle("Paused", intent.getStringExtra("name") ?: "")
        fun add(icon: String, text: String, action: (MenuRow) -> Unit): MenuRow {
            lateinit var row: MenuRow
            row = MenuRow(this, icon, text) { action(row) }
            card.addView(row)
            return row
        }
        resume = add("play", "Resume") { hideMenu() }
        add("save", "Save state") { emulator("['save state','savestate']", "Saving state") }
        add("load", "Load latest state") {
            emulator("['load latest','load state','loadstate']", "Loading latest state")
            hideMenu()
        }
        card.menuLine()
        add("ff", "Fast forward") { row ->
            fast = !fast
            web.evaluateJavascript(
                "try{var g=EJS_emulator.gameManager;if(g.setFastForwardRatio)g.setFastForwardRatio(3);g.toggleFastForward(${if (fast) 1 else 0});}catch(e){}", null
            )
            row.value = if (fast) "On" else "Off"
        }.value = "Off"
        screenRow = add("screen", "Screen") { openScreens() }
        colorRow = add("palette", "Handheld color") {
            Handheld.of(screenStyle)?.let { frame ->
                val next = (Settings.frameColor(this, frame.id) + 1) % frame.colors.size
                Settings.setFrameColor(this, frame.id, next)
                showColor()
                makeBorders()
                main.post { refit() }
            }
        }
        add("sharp", "Sharp pixels") { row ->
            val on = !Settings.sharp(this)
            Settings.setSharp(this, on)
            row.value = if (on) "On" else "Off"
            applyPicture()
        }.value = if (Settings.sharp(this)) "On" else "Off"
        // Alleen bij de systemen waar het iets doet; welk systeem dit is weten we pas later.
        gbRow = add("palette", "Game Boy colors") { row ->
            Settings.setGbColors(this, (Settings.gbColors(this) + 1) % Settings.GB_COLORS.size)
            row.value = Settings.GB_COLORS[Settings.gbColors(this)]
            applyPicture()
        }.apply { value = Settings.GB_COLORS[Settings.gbColors(this@PlayerActivity)] }
        gbaRow = add("palette", "GBA color fix") { row ->
            val on = !Settings.gbaFix(this)
            Settings.setGbaFix(this, on)
            row.value = if (on) "On" else "Off"
            applyPicture()
        }.apply { value = if (Settings.gbaFix(this@PlayerActivity)) "On" else "Off" }
        add("pad", "Controls") { showControls() }
        add("gear", "Emulator menu") { openEmulatorMenu() }
        card.menuLine()
        add("restart", "Restart game") {
            web.evaluateJavascript("try{EJS_emulator.gameManager.restart();}catch(e){}", null)
            hideMenu()
        }
        favorite = add("nostar", "Favorite") { toggleFavorite() }
        add("quit", "Quit game") { quit() }
        screenList = menuPanel()
        screens = android.widget.ScrollView(this).apply {
            isFocusable = false
            isFillViewport = true
            visibility = View.GONE
            addView(screenList)
        }
        return FrameLayout(this).apply {
            setBackgroundColor(Color.argb(60, 0, 0, 0))
            isClickable = true
            visibility = View.GONE
            val scroll = android.widget.ScrollView(context).apply {
                isFocusable = false
                isFillViewport = true
                addView(card)
            }
            addView(scroll, FrameLayout.LayoutParams(dp(290), -1, Gravity.END).apply { setMargins(0, dp(8), dp(8), dp(8)) })
            addView(screens, FrameLayout.LayoutParams(dp(150), -1, Gravity.END).apply { setMargins(0, dp(8), dp(306), dp(8)) })
        }
    }

    /** Het menu van EmulatorJS zelf, voor alles wat ons menu niet heeft. */
    private fun openEmulatorMenu() {
        web.evaluateJavascript(EMU_NAV) { r ->
            if (r?.contains("ok") != true) {
                Toast.makeText(this, "Couldn't open the emulator menu", Toast.LENGTH_SHORT).show()
                return@evaluateJavascript
            }
            emuMenu = true
            menu.visibility = View.GONE
            // Het hele scherm vrij: de balk van de emulator staat onderaan.
            borders?.visibility = View.GONE
            web.scaleX = 1f
            web.scaleY = 1f
            web.translationX = 0f
            web.translationY = 0f
            Toast.makeText(this, "D-pad to choose, A to select, B to close", Toast.LENGTH_LONG).show()
        }
    }

    private fun emulatorKey(e: KeyEvent) {
        if (e.action != KeyEvent.ACTION_DOWN) return
        val command = when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> "up"
            KeyEvent.KEYCODE_DPAD_DOWN -> "down"
            KeyEvent.KEYCODE_DPAD_LEFT -> "left"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "right"
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A -> "ok"
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B -> "back"
            KeyEvent.KEYCODE_BUTTON_START -> "close"
            else -> return
        }
        if (e.repeatCount > 0 && (command == "ok" || command == "back")) return
        if (command == "close") closeEmulatorMenu() else emulatorNav(command)
    }

    private fun emulatorNav(command: String) {
        web.evaluateJavascript("window.__rhNav?window.__rhNav('$command'):'close'") { r ->
            if (r?.contains("close") == true) closeEmulatorMenu()
        }
    }

    private fun closeEmulatorMenu() {
        if (!emuMenu) return
        emuMenu = false
        web.evaluateJavascript("try{window.__rhNav('end');}catch(e){}", null)
        makeBorders()
        refit()
        pause(false)
    }

    private fun screenName(i: Int) = Settings.SCREENS[i].removePrefix("Border: ").removePrefix("Handheld: ").replaceFirstChar { it.uppercase() }

    /** De plaatjes worden elke keer opnieuw gemaakt, met de hoes en console van deze game. */
    private fun openScreens() {
        val panel = screenList
        panel.removeAllViews()
        thumbs.clear()
        panel.gravity = Gravity.CENTER_HORIZONTAL
        panel.addView(label("Screen", 16f, Tv.TEXT, true).margins(b = 6))
        for (i in Settings.SCREENS.indices) {
            val name = label(screenName(i), 10f, Tv.MUTED)
            val frame = FrameLayout(this)
            // Een nagemaakt spelbeeldje: lucht en grond.
            frame.addView(View(this).apply {
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.rgb(92, 148, 252), Color.rgb(92, 148, 252), Color.rgb(196, 104, 48))
                )
            }, FrameLayout.LayoutParams(-1, -1))
            if (i != Settings.STRETCH) {
                val sides = newBorders(i, 480)
                frame.addView(sides, FrameLayout.LayoutParams(-1, -1))
                val wide = dp(88).toFloat()
                val high = dp(50).toFloat()
                val small = if (i >= Settings.FIRST_HANDHELD) high * 0.76f else high
                val game = small * 4f / 3f
                sides.place(android.graphics.RectF((wide - game) / 2, (high - small) / 2, (wide + game) / 2, (high + small) / 2))
            }
            frame.tvFocus(1.1f, 4)
            frame.id = View.generateViewId()
            frame.setOnFocusChangeListener { v, has ->
                v.animate().scaleX(if (has) 1.1f else 1f).scaleY(if (has) 1.1f else 1f).setDuration(100).start()
                name.setTextColor(if (has) Tv.TEXT else Tv.MUTED)
                if (has) chooseScreen(i)
            }
            frame.setOnClickListener { closeScreens() }
            panel.addView(frame, LinearLayout.LayoutParams(dp(88), dp(50)))
            panel.addView(name.margins(t = 2, b = 4))
            thumbs.add(frame)
        }
        for (t in thumbs) {
            t.nextFocusLeftId = t.id
            t.nextFocusRightId = t.id
        }
        thumbs.first().nextFocusUpId = thumbs.first().id
        thumbs.last().nextFocusDownId = thumbs.last().id
        screens.visibility = View.VISIBLE
        thumbs[screenStyle].requestFocus()
    }

    /** Meteen toepassen, zodat je achter het menu ziet hoe het wordt. */
    private fun chooseScreen(i: Int) {
        if (i == screenStyle) return
        screenStyle = i
        Settings.setScreen(this, i, system)
        screenRow.value = screenName(i)
        showColor()
        makeBorders()
        main.post { refit() }
    }

    /** De kleurkeuze staat er alleen als de gekozen handheld meer kleuren heeft. */
    private fun showColor() {
        val frame = Handheld.of(screenStyle)
        val many = frame != null && frame.colors.size > 1
        colorRow.visibility = if (many) View.VISIBLE else View.GONE
        if (frame != null && many) colorRow.value = frame.colors[Settings.frameColor(this, frame.id).coerceIn(0, frame.colors.size - 1)]
    }

    private fun closeScreens() {
        screens.visibility = View.GONE
        screenRow.requestFocus()
    }

    private fun favoriteText() {
        val on = Local.isFavorite(this, romId)
        favorite.icon = if (on) "star" else "nostar"
        favorite.value = if (on) "Yes" else "No"
    }

    private fun toggleFavorite() {
        val g = game ?: return
        Local.toggleFavorite(this, g)
        favoriteText()
    }

    /** Tekening met wat elke knop doet bij dit systeem. */
    private fun showControls() {
        web.evaluateJavascript("(function(){try{return EJS_emulator.getCore(true);}catch(e){return '';}})()") { r ->
            // Voor elke plek op de controller: welke knop van het spel zit daar nu.
            val places = Pad.map(this, lastPad)
            val now = Pad.map(this, lastPad, Pad.group(slug))
            val moved = places.mapNotNull { (key, place) -> now[key]?.let { place to it } }.toMap()
            controls.set(r?.trim('"').orEmpty(), slug, Pad.COMBOS[Pad.combo(this)].first, moved)
            controls.visibility = View.VISIBLE
        }
    }

    private fun showMenu() {
        releaseAll()
        pause(true)
        favoriteText()
        screenRow.value = screenName(screenStyle)
        showColor()
        gbRow?.visibility = if (slug == "gb") View.VISIBLE else View.GONE
        gbaRow?.visibility = if (slug == "gba") View.VISIBLE else View.GONE
        screens.visibility = View.GONE
        menu.visibility = View.VISIBLE
        resume.requestFocus()
    }

    private fun hideMenu() {
        menu.visibility = View.GONE
        pause(false)
    }

    private fun pause(p: Boolean) {
        web.evaluateJavascript(
            "try{var e=window.EJS_emulator;if($p){if(e.pause)e.pause(true);}else{if(e.play)e.play(true);}}catch(x){}", null
        )
    }

    /** Drukt op de knop Save State of Load State van de speler zelf, zodat de stand ook op de server komt. */
    private fun emulator(wants: String, okText: String, done: ((Boolean) -> Unit)? = null) {
        web.evaluateJavascript(
            """
            (function(wants) {
              function norm(s) { return (s || '').toLowerCase().replace(/\s+/g, ' ').trim(); }
              var all = document.querySelectorAll('button,[role=button],.ejs_menu_button,[data-btn]');
              for (var w = 0; w < wants.length; w++) {
                for (var i = 0; i < all.length; i++) {
                  var el = all[i];
                  var t = norm(el.innerText || el.textContent) + ' ' + norm(el.getAttribute('title')) + ' ' +
                          norm(el.getAttribute('aria-label')) + ' ' + norm(el.getAttribute('data-btn'));
                  if (t.indexOf(wants[w]) >= 0) { el.click(); return 'ok'; }
                }
              }
              return 'none';
            })($wants);
            """.trimIndent()
        ) { r ->
            val ok = r?.contains("ok") == true
            Toast.makeText(this, if (ok) okText else "That didn't work for this game", Toast.LENGTH_SHORT).show()
            done?.invoke(ok)
        }
    }

    /** Bewaart eerst een stand en sluit dan af. */
    private fun quit() {
        if (quitting) return
        quitting = true
        if (!Settings.autoSave(this)) {
            goHome()
            return
        }
        emulator("['save state','savestate']", "Saving state...") { ok ->
            if (ok) main.postDelayed({ goHome() }, 1500) else goHome()
        }
    }

    private fun goHome() {
        startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    override fun onPause() {
        super.onPause()
        val g = game
        if (tickStart > 0L && g != null) Local.addPlayTime(this, g, System.currentTimeMillis() - tickStart)
        tickStart = 0L
        if (::web.isInitialized) web.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::web.isInitialized) web.onResume()
        if (running) tickStart = System.currentTimeMillis()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (::web.isInitialized) {
            web.stopLoading()
            // Het geheugen van de speler helemaal vrijgeven, anders past de volgende grote game er niet in.
            val player = web
            (player.parent as? android.view.ViewGroup)?.removeView(player)
            if (android.os.Build.VERSION.SDK_INT >= 29) player.webViewRenderProcess?.terminate()
            Handler(Looper.getMainLooper()).postDelayed({ player.destroy() }, 500)
        }
        super.onDestroy()
    }

    private companion object {
        /** Beeldverhouding van de game plus het vak van de emulator, als delen van de pagina. */
        const val VIDEO_RECT = "(function(){try{var e=window.EJS_emulator,g=e.gameManager;var a=g.getVideoDimensions('aspect');" +
            "if(!(a>0.1))a=g.getVideoDimensions('width')/g.getVideoDimensions('height');" +
            "var r=(e.canvas||document.querySelector('canvas')).getBoundingClientRect(),W=window.innerWidth,H=window.innerHeight;" +
            "return [a,r.left/W,r.top/H,r.width/W,r.height/H];}catch(x){return null;}})()"
        /** De app geeft de knoppen zelf door; anders zou elke druk dubbel tellen. */
        /** Scherp vergroten, met alleen op de randen van een pixel een zachte overgang. */
        const val SHARP_PRESET = "shaders = \"1\"\nshader0 = \"retro-sharp.glsl\"\nfilter_linear0 = \"true\"\n"
        val SHARP_SHADER = """
#if defined(VERTEX)
#if __VERSION__ >= 130
#define VARY out
#define ATTR in
#else
#define VARY varying
#define ATTR attribute
#endif
ATTR vec4 VertexCoord;
ATTR vec4 TexCoord;
VARY vec2 vTex;
uniform mat4 MVPMatrix;
void main() {
    gl_Position = MVPMatrix * VertexCoord;
    vTex = TexCoord.xy;
}
#elif defined(FRAGMENT)
#ifdef GL_ES
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
#endif
#if __VERSION__ >= 130
#define VARY in
#define TEX texture
out vec4 FragColor;
#else
#define VARY varying
#define TEX texture2D
#define FragColor gl_FragColor
#endif
uniform sampler2D Texture;
uniform vec2 TextureSize;
uniform vec2 InputSize;
uniform vec2 OutputSize;
VARY vec2 vTex;
void main() {
    vec2 texel = vTex * TextureSize;
    vec2 scale = max(floor(OutputSize / InputSize), vec2(1.0));
    vec2 region = 0.5 - 0.5 / scale;
    vec2 center = fract(texel) - 0.5;
    vec2 f = (center - clamp(center, -region, region)) * scale + 0.5;
    FragColor = vec4(TEX(Texture, (floor(texel) + f) / TextureSize).rgb, 1.0);
}
#endif
"""
        /** Opent het menu van de emulator en maakt het te bedienen met het kruis. */
        const val EMU_NAV = """(function(){
            var e = window.EJS_emulator;
            if (!e || !e.menu) return 'none';
            if (!document.getElementById('rh-nav')) {
                var st = document.createElement('style'); st.id = 'rh-nav';
                st.textContent = '.rh-sel{outline:3px solid #fff !important;outline-offset:-3px;background:rgba(255,255,255,.28) !important;}';
                document.head.appendChild(st);
            }
            function seen(el) { return el.getClientRects().length > 0 && getComputedStyle(el).visibility !== 'hidden'; }
            function first(q) { return [].slice.call(document.querySelectorAll(q)).filter(seen)[0]; }
            var sel = null;
            function mark(el) {
                if (sel) sel.classList.remove('rh-sel');
                sel = el;
                if (el) { el.classList.add('rh-sel'); el.scrollIntoView({block: 'nearest', inline: 'nearest'}); }
            }
            function items() {
                var popup = first('.ejs_popup_container');
                var q = 'button,a,input,select,.ejs_menu_button,.ejs_settings_main_bar,.ejs_cheat_row label';
                var roots = popup ? [popup] : (e.settingsMenuOpen || e.disksMenuOpen)
                    ? [].slice.call(document.querySelectorAll('.ejs_settings_parent')).filter(seen)
                    : [document.querySelector('.ejs_menu_bar')];
                var out = [];
                roots.forEach(function(r) { if (r) [].push.apply(out, [].slice.call(r.querySelectorAll(q)).filter(seen)); });
                return out;
            }
            function move(dir) {
                var list = items();
                if (!list.length) return;
                if (!sel || list.indexOf(sel) < 0) { mark(list[0]); return; }
                if (sel.type === 'range' && (dir === 'left' || dir === 'right')) {
                    if (dir === 'left') sel.stepDown(10); else sel.stepUp(10);
                    sel.dispatchEvent(new Event('input')); sel.dispatchEvent(new Event('change'));
                    return;
                }
                var a = sel.getBoundingClientRect(), best = null, score = 1e9;
                list.forEach(function(el) {
                    if (el === sel) return;
                    var b = el.getBoundingClientRect();
                    var dx = (b.left + b.right - a.left - a.right) / 2, dy = (b.top + b.bottom - a.top - a.bottom) / 2;
                    var main = dir === 'up' ? -dy : dir === 'down' ? dy : dir === 'left' ? -dx : dx;
                    if (main <= 3) return;
                    var s = main + 3 * Math.abs(dir === 'up' || dir === 'down' ? dx : dy);
                    if (s < score) { score = s; best = el; }
                });
                if (best) mark(best);
            }
            function back() {
                if (first('.ejs_popup_container')) { e.closePopup(); mark(null); move('down'); return 'ok'; }
                if (e.settingsMenuOpen || e.disksMenuOpen) {
                    var b = first('.ejs_back_button');
                    if (b) b.click();
                    else {
                        if (e.settingsMenu) e.settingsMenu.style.display = 'none';
                        if (e.disksMenu) e.disksMenu.style.display = 'none';
                        e.settingsMenuOpen = false; e.disksMenuOpen = false;
                    }
                    mark(null); setTimeout(function() { move('down'); }, 150);
                    return 'ok';
                }
                return 'close';
            }
            window.__rhNav = function(cmd) {
                if (cmd === 'end') { mark(null); e.menu.close(); document.documentElement.classList.remove('rh-emu'); return 'ok'; }
                if (cmd === 'back') return back();
                if (cmd === 'ok') {
                    if (sel && items().indexOf(sel) >= 0) sel.click();
                    setTimeout(function() { if (!sel || items().indexOf(sel) < 0) { mark(null); move('down'); } }, 200);
                } else move(cmd);
                return 'ok';
            };
            document.documentElement.classList.add('rh-emu');
            e.menu.open(true);
            setTimeout(function() { move('down'); }, 100);
            return 'ok';
        })();"""
        const val NO_WEB_GAMEPADS = "try{navigator.getGamepads=function(){return [];};}catch(e){}"

        /** Draait het spel al, en zo niet: welke laadmelding toont de speler (los van de taal). */
        const val LOAD_STATE = """(function(){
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

        const val HIDE_TOUCH = "(function(){var s=document.createElement('style');s.textContent='.ejs_virtualGamepad_parent,.ejs_virtualGamepad_open,html:not(.rh-emu) .ejs_menu_bar{display:none !important;}';document.head.appendChild(s);})();"
    }
}
