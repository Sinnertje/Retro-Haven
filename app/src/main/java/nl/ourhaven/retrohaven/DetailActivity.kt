package nl.ourhaven.retrohaven

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

/** Gamepagina: hoes, titel, Play / Stand laden, favoriet en de info uit RomM. */
class DetailActivity : AppCompatActivity() {
    private val io = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var base: String
    private lateinit var token: String
    private lateinit var game: Game

    private lateinit var metaLine: TextView
    private lateinit var ratingLine: TextView
    private lateinit var playBtn: TextView
    private lateinit var manualBtn: TextView
    private var manualUrl = ""
    private lateinit var titleView: TextView
    private lateinit var loadBtn: TextView
    private lateinit var heart: TextView
    private lateinit var details: LinearLayout
    private lateinit var seriesBox: LinearLayout
    private lateinit var loading: ProgressBar
    private lateinit var statusBtn: TextView
    private lateinit var optionRow: LinearLayout
    private var options: PlayOptions? = null
    private var accentColor = 0
    private lateinit var bannerBox: FrameLayout
    private lateinit var banner: ImageView

    // Console Pictures: kleur van het systeem en een groot filmpje bovenaan.
    private lateinit var rootView: FrameLayout
    private lateinit var media: FrameLayout
    private lateinit var chipRow: LinearLayout
    private var preview: Preview? = null
    private var resumed = false
    private val chipColor get() = if (C.PICTURES) Color.argb(60, 0, 0, 0) else C.CHIP
    private val outline get() = if (C.PICTURES) Color.argb(150, 255, 255, 255) else C.OUTLINE

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        Themes.bars(this)
        val t = Store.token(this)
        val id = intent.getIntExtra("romId", -1)
        if (t == null || id < 0) {
            finish()
            return
        }
        token = t
        base = Store.base(this)
        game = Game(id, intent.getStringExtra("name") ?: "", intent.getStringExtra("cover"), intent.getIntExtra("pid", -1))

        val root = FrameLayout(this).apply { setBackgroundColor(C.BG) }

        // vaag, vergroot hoesje als achtergrond (vervaagd op Android 12 en hoger)
        val bg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = if (C.LIGHT) 0.22f else 0.35f
            if (Build.VERSION.SDK_INT >= 31) setRenderEffect(RenderEffect.createBlurEffect(60f, 60f, Shader.TileMode.CLAMP))
        }
        bg.coverEffects(false)
        Img.load(bg, game.coverUrl, base, token)
        root.addView(bg, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        rootView = root
        if (C.PICTURES) bg.visibility = View.GONE

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(28))
        }

        // brede screenshot bovenaan, schuift trager mee dan de rest (parallax) en vervaagt naar de achtergrond
        bannerBox = FrameLayout(this).apply { visibility = View.GONE }
        banner = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        bannerBox.addView(banner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        bannerBox.addView(View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.argb(60, Color.red(C.BG), Color.green(C.BG), Color.blue(C.BG)),
                    Color.argb(150, Color.red(C.BG), Color.green(C.BG), Color.blue(C.BG)),
                    C.BG
                )
            )
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(bannerBox, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(250)))

        col.addView(TextView(this).apply {
            text = "‹"
            textSize = 34f
            setTextColor(C.TEXT)
            setPadding(dp(4), 0, dp(16), dp(4))
            setOnClickListener { finish() }
        })

        media = FrameLayout(this).apply { visibility = View.GONE }
        if (C.PICTURES) {
            val height = (resources.displayMetrics.widthPixels - dp(32)) * 3 / 4
            col.addView(media, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height).apply { bottomMargin = dp(16) })
        } else {
            col.addView(View(this), LinearLayout.LayoutParams(1, dp(70)))
        }

        // ---- hoes + titel ----
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = roundBg(C.CARD, dp(14).toFloat())
            roundClip(dp(14).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(if (C.PICTURES) 90 else 120), dp(if (C.PICTURES) 122 else 162)).apply { marginEnd = dp(16) }
            transitionName = "cover"
        }
        cover.coverEffects()
        Img.load(cover, game.coverUrl, base, token)
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleView = TextView(this).apply {
            text = game.name
            heading(26f)
            setTextColor(C.TEXT)
        }
        titleCol.addView(titleView)
        metaLine = TextView(this).apply {
            textSize = 14f
            setTextColor(C.MUTED)
            setPadding(0, dp(6), 0, 0)
        }
        titleCol.addView(metaLine)
        ratingLine = TextView(this).apply {
            textSize = 15f
            setTextColor(C.YELLOW)
            setPadding(0, dp(6), 0, 0)
            visibility = View.GONE
        }
        titleCol.addView(ratingLine)
        chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        titleCol.addView(chipRow)
        head.addView(cover)
        head.addView(titleCol)
        col.addView(head)

        // ---- knoppen ----
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(18), 0, dp(14))
        }
        playBtn = TextView(this).apply {
            // klein tandwiel achter de tekst: lang indrukken toont de instellingen van RomM (engine, BIOS)
            text = android.text.SpannableString(T.play() + "  ⚙").apply {
                setSpan(android.text.style.RelativeSizeSpan(0.75f), length - 1, length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            textSize = 16f
            setTypeface(C.BODY, Typeface.BOLD)
            setTextColor(C.PLAY_TEXT)
            gravity = Gravity.CENTER
            background = roundBg(C.PLAY_BG, dp(24).toFloat())
            setPadding(dp(8), 0, dp(8), 0)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(8) }
            setOnClickListener { start(false) }
            setOnLongClickListener {
                Toast.makeText(this@DetailActivity, "Game settings: choose the engine, then press Play", Toast.LENGTH_SHORT).show()
                start(true)
                true
            }
        }
        loadBtn = TextView(this).apply {
            text = "💾"
            contentDescription = T.load()
            textSize = 20f
            gravity = Gravity.CENTER
            background = roundBg(chipColor, dp(24).toFloat()).apply { setStroke(dp(1), outline) }
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) }
            setOnClickListener { showResume() }
        }
        heart = TextView(this).apply {
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(C.YELLOW)
            background = roundBg(chipColor, dp(24).toFloat()).apply { setStroke(dp(1), outline) }
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            setOnClickListener {
                Local.toggleFavorite(this@DetailActivity, game)
                updateHeart()
            }
        }
        // In Console Pictures is Play een brede witte knop op een eigen rij.
        if (C.PICTURES) {
            playBtn.background = roundBg(Color.WHITE, dp(28).toFloat())
            playBtn.setTextColor(Color.BLACK)
            playBtn.textSize = 19f
            col.addView(playBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)).apply { topMargin = dp(18) })
            buttons.setPadding(0, dp(10), 0, dp(12))
        } else {
            buttons.addView(playBtn)
        }
        buttons.addView(loadBtn)
        manualBtn = TextView(this).apply {
            text = "📖"
            textSize = 20f
            gravity = Gravity.CENTER
            background = roundBg(chipColor, dp(24).toFloat()).apply { setStroke(dp(1), outline) }
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(8) }
            setOnClickListener { Manual.open(this@DetailActivity, game.id, manualUrl, game.name) }
        }
        buttons.addView(heart)
        buttons.addView(manualBtn)
        statusBtn = TextView(this).apply {
            textSize = 20f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(8) }
            setOnClickListener { pickStatus() }
        }
        buttons.addView(statusBtn)
        col.addView(buttons)
        if (C.PICTURES) {
            // De kleine knoppen verdelen de breedte.
            for (i in 0 until buttons.childCount) {
                buttons.getChildAt(i).layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = if (i == 0) 0 else dp(8) }
            }
        }
        updateHeart()

        // ---- emulator en BIOS (zoals Settings in RomM) ----
        optionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(optionRow)
        loadOptions()

        updateStatus()

        // ---- info ----
        loading = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(C.ORANGE)
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { topMargin = dp(10) }
        }
        details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        col.addView(loading)
        col.addView(details)
        seriesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(seriesBox)
        loadSeries()

        root.addView(ScrollView(this).apply {
            addView(col)
            setOnScrollChangeListener { _, _, y, _, _ ->
                bannerBox.translationY = -y * 0.5f
                bannerBox.alpha = (1f - y / dp(220).toFloat()).coerceIn(0f, 1f)
            }
        },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        // kleur uit het hoesje voor knoppen en titel (niet in de retro-thema's, die houden hun eigen kleuren)
        if (!C.PIXEL && !C.GB && !C.FANTASY && !C.PICTURES) {
            Img.bitmap(game.coverUrl, base, token) { b ->
                if (b != null && !isFinishing) applyAccent(Img.accentOf(b, C.ORANGE))
            }
        }

        if (C.PICTURES) {
            titleView.setTextColor(Color.WHITE)
            metaLine.setTextColor(Color.argb(210, 255, 255, 255))
            paint(Color.rgb(48, 44, 72))
        }

        load()
    }

    /** Hele scherm, ook de strook bij de camera, in een verloop van de systeemkleur. */
    private fun paint(color: Int) {
        fun shade(f: Float) = Color.rgb((Color.red(color) * f).toInt(), (Color.green(color) * f).toInt(), (Color.blue(color) * f).toInt())
        rootView.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(shade(0.75f), shade(0.25f))
        )
        paintEdge(shade(0.75f))
        window.navigationBarColor = shade(0.25f)
    }

    /** Kleur van het systeem, chips en het grote filmpje (of de eerste screenshot). */
    private fun showPictures(info: GameInfo) {
        if (info.slug.isNotBlank()) {
            paint(accentFor(info.slug))
            Img.bitmap("$base/assets/romm/resources/system-art/phone/${info.slug}.jpg", base, token) { bmp ->
                if (bmp != null && !isFinishing) paint(bmp.getPixel(2, bmp.height / 2))
            }
        }
        metaLine.text = info.platform
        ratingLine.visibility = View.GONE
        chipRow.removeAllViews()
        for (text in listOf(info.year, info.rating.removeSuffix(" / 5"))) {
            if (text.isBlank()) continue
            chipRow.addView(TextView(this).apply {
                this.text = text
                textSize = 13f
                setTypeface(C.BODY, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = roundBg(Color.argb(70, 0, 0, 0), dp(14).toFloat())
                setPadding(dp(12), dp(5), dp(12), dp(5))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
        }
        val first = info.screenshots.firstOrNull()
        val big: View = when {
            info.video.isNotBlank() -> Preview(this, info.video, base, token, first).also {
                preview = it
                if (resumed) it.start()
            }
            first != null -> ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                roundClip(dp(10).toFloat())
                Img.load(this, first, base, token)
            }
            else -> return
        }
        media.addView(big, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        media.visibility = View.VISIBLE
    }

    /** Tijdens het spelen mag het filmpje geen geheugen kosten. */
    override fun onPause() {
        resumed = false
        preview?.stop()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        preview?.start()
        if (::game.isInitialized && ::heart.isInitialized) updateHeart()
    }

    private val statusNames = listOf("Backlog", "Playing", "Finished")

    /** Het ronde knopje toont de status; een gekleurde rand betekent dat er een gekozen is. */
    private fun updateStatus() {
        val cur = Local.statusOf(this, game.id)
        val acc = if (accentColor != 0) accentColor else C.ORANGE
        statusBtn.text = when (cur) { 1 -> "⏳"; 2 -> "🎮"; 3 -> "✅"; else -> "🏷" }
        statusBtn.contentDescription = "Status: " + (statusNames.getOrNull(cur - 1) ?: "none")
        statusBtn.background = roundBg(chipColor, dp(24).toFloat()).apply { setStroke(dp(if (cur == 0) 1 else 2), if (cur == 0) outline else acc) }
    }

    private fun pickStatus() {
        val cur = Local.statusOf(this, game.id)
        Sheet(this, "Status") {
            for ((i, label) in statusNames.withIndex()) {
                choice(label, cur == i + 1) { Local.setStatus(this@DetailActivity, game, i + 1); updateStatus() }
            }
            choice("No status", cur == 0) { Local.setStatus(this@DetailActivity, game, 0); updateStatus() }
        }.show()
    }

    private fun applyAccent(acc: Int) {
        accentColor = acc
        updateStatus()
        val lum = (0.299 * Color.red(acc) + 0.587 * Color.green(acc) + 0.114 * Color.blue(acc)) / 255.0
        playBtn.background = roundBg(acc, dp(24).toFloat())
        playBtn.setTextColor(if (lum > 0.6) Color.BLACK else Color.WHITE)
        loadBtn.background = roundBg(C.CHIP, dp(24).toFloat()).apply { setStroke(dp(2), acc) }
        heart.background = roundBg(C.CHIP, dp(24).toFloat()).apply { setStroke(dp(2), acc) }
        titleView.setTextColor(if (C.LIGHT) blend(acc, C.TEXT, 0.5f) else blend(acc, C.TEXT, 0.35f))
    }

    private fun updateHeart() {
        heart.text = if (Local.isFavorite(this, game.id)) T.starOn() else T.starOff()
    }

    private fun start(withSave: Boolean) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("romId", game.id)
                .putExtra("name", game.name)
                .putExtra("cover", game.coverUrl)
                .putExtra("pid", game.platformId)
                .putExtra("hasSave", withSave)
        )
    }

    private fun loadOptions() {
        io.execute {
            val o = Play.load(base, token, game.id)
            main.post {
                if (isFinishing) return@post
                options = o
                showOptions()
            }
        }
    }

    private fun showOptions() {
        optionRow.removeAllViews()
        val o = options ?: return
        fun chip(label: String, action: () -> Unit) {
            optionRow.addView(TextView(this).apply {
                text = "$label  ▾"
                textSize = 13f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                gravity = Gravity.CENTER
                setTextColor(C.TEXT)
                background = roundBg(chipColor, dp(18).toFloat()).apply { setStroke(dp(1), outline) }
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
                setOnClickListener { action() }
            })
        }
        if (o.cores.size > 1) {
            val own = Play.core(this, game.id)?.takeIf { it in o.cores }
            val def = Play.systemCore(this, o.slug)?.takeIf { it in o.cores }
            chip("Emulator: ${own ?: def ?: "Auto"}") { pickCore(o) }
        }
        if (o.bios.isNotEmpty()) {
            val own = o.bios.firstOrNull { it.id == Play.bios(this, game.id) }
            val auto = Play.regionBios(o)
            chip("BIOS: ${own?.name ?: auto?.name?.let { "Auto ($it)" } ?: "Auto"}") { pickBios(o) }
        }
    }

    private fun pickCore(o: PlayOptions) {
        val own = Play.core(this, game.id)
        val def = Play.systemCore(this, o.slug)?.takeIf { it in o.cores }
        Sheet(this, "Emulator") {
            header("This game")
            choice("Auto", own == null || own !in o.cores, def?.let { "Follows the system: $it" } ?: "What RomM would choose") {
                Play.setCore(this@DetailActivity, game.id, null); showOptions()
            }
            for (core in o.cores) choice(core, own == core) { Play.setCore(this@DetailActivity, game.id, core); showOptions() }
            header("All games of this system")
            choice("No fixed emulator", def == null) { Play.setSystemCore(this@DetailActivity, o.slug, null); showOptions() }
            for (core in o.cores) choice("Always $core", def == core, "Unless a game has its own choice") {
                Play.setSystemCore(this@DetailActivity, o.slug, core); showOptions()
            }
        }.show()
    }

    private fun pickBios(o: PlayOptions) {
        val own = Play.bios(this, game.id)
        Sheet(this, "BIOS") {
            choice("Auto", o.bios.none { it.id == own }, Play.regionBios(o)?.let { "By region: ${it.name}" } ?: "What RomM would choose") {
                Play.setBios(this@DetailActivity, game.id, 0); showOptions()
            }
            for (f in o.bios) choice(f.name, own == f.id) { Play.setBios(this@DetailActivity, game.id, f.id); showOptions() }
        }.show()
    }

    private fun load() {
        io.execute {
            val info = try { Api.gameInfo(base, token, game.id) } catch (e: Exception) { null }
            val saves = try { Api.saveInfo(base, token, game.id) } catch (e: Exception) { null }
            if (saves != null) Local.setHasSave(this, game.id, saves.any)
            main.post {
                if (isFinishing) return@post
                loading.visibility = View.GONE
                if (saves != null && saves.any) loadBtn.visibility = View.VISIBLE
                if (info == null) {
                    details.addView(note("No extra information found in RomM."))
                    return@post
                }
                if (info.manual.isNotBlank()) {
                    manualUrl = info.manual
                    manualBtn.visibility = View.VISIBLE
                }
                metaLine.text = listOf(info.platform, info.date.ifBlank { info.year }).filter { it.isNotBlank() }.joinToString("  ·  ")
                if (info.rating.isNotBlank()) {
                    ratingLine.text = info.rating
                    ratingLine.visibility = View.VISIBLE
                }
                if (C.PICTURES) showPictures(info)
                if (info.screenshots.isNotEmpty()) {
                    if (!C.PICTURES) Img.load(banner, info.screenshots.first(), base, token)
                    bannerBox.alpha = 0f
                    if (!C.PICTURES) bannerBox.visibility = View.VISIBLE
                    bannerBox.animate().alpha(1f).setDuration(400).start()
                    val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    for (u in info.screenshots) {
                        strip.addView(ImageView(this).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            roundClip(dp(10).toFloat())
                            layoutParams = LinearLayout.LayoutParams(dp(220), dp(124)).apply { marginEnd = dp(8) }
                            Img.load(this, u, base, token)
                        })
                    }
                    details.addView(android.widget.HorizontalScrollView(this).apply {
                        isHorizontalScrollBarEnabled = false
                        setPadding(0, dp(4), 0, dp(14))
                        addView(strip)
                    })
                }
                if (info.summary.isNotBlank()) {
                    details.addView(TextView(this).apply {
                        text = info.summary
                        textSize = 14f
                        setTextColor(C.TEXT)
                        setLineSpacing(0f, 1.15f)
                        setPadding(0, dp(4), 0, dp(14))
                    })
                }
                addRow("PLAYERS", info.players)
                addRow("AGE RATING", info.ageRating)
                addRow("GENRES", info.genres)
                if (info.developers.isNotBlank() || info.publishers.isNotBlank()) {
                    addRow("DEVELOPER", info.developers)
                    addRow("PUBLISHER", info.publishers)
                } else {
                    addRow("COMPANIES", info.companies)
                }
                addRow("SIZE", info.size.takeIf { it != "0,0 MB" && it != "0.0 MB" } ?: "")
                addRow("PLAY TIME", Local.playTimeOf(this, game.id).let { if (it > 0) Local.formatTime(it) else "" })
                if (saves != null && saves.any) {
                    addRow("SAVED STATES", "${saves.saves} saves, ${saves.states} states")
                    details.addView(TextView(this).apply {
                        text = "Manage saved states"
                        textSize = 14f
                        setTypeface(C.BODY, Typeface.BOLD)
                        setTextColor(C.TEXT)
                        gravity = Gravity.CENTER
                        background = roundBg(chipColor, dp(22).toFloat()).apply { setStroke(dp(1), outline) }
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)).apply { topMargin = dp(12) }
                        setOnClickListener { showSaves() }
                    })
                }
                if (details.childCount == 0) details.addView(note("No extra information found in RomM."))
            }
        }
    }

    // ---------- meer uit de serie ----------

    private fun loadSeries() {
        io.execute {
            val hidden = Local.hiddenPlatforms(this)
            val list = try { Api.series(base, token, game.id, game.name) } catch (e: Exception) { return@execute }
                .filter { it.first.platformId !in hidden }
            if (list.isEmpty()) return@execute
            main.post { if (!isFinishing) showSeries(list) }
        }
    }

    private fun showSeries(list: List<Pair<Game, String>>) {
        seriesBox.addView(TextView(this).apply {
            text = "More in this series"
            textSize = 17f
            setTypeface(C.BODY, Typeface.BOLD)
            setTextColor(C.TEXT)
            setPadding(0, dp(20), 0, dp(10))
        })
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((g, platform) in list) {
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setOnClickListener {
                    startActivity(
                        android.content.Intent(this@DetailActivity, DetailActivity::class.java)
                            .putExtra("romId", g.id).putExtra("name", g.name)
                            .putExtra("cover", g.coverUrl).putExtra("pid", g.platformId)
                    )
                }
            }
            tile.addView(ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = roundBg(C.CARD, dp(10).toFloat())
                roundClip(dp(10).toFloat())
                Img.load(this, g.coverUrl, base, token)
            }, LinearLayout.LayoutParams(dp(108), dp(146)))
            tile.addView(TextView(this).apply {
                text = g.name
                textSize = 12f
                setTextColor(C.TEXT)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(5), 0, 0)
            })
            tile.addView(TextView(this).apply {
                text = platform
                textSize = 11f
                setTextColor(C.MUTED)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            strip.addView(tile, LinearLayout.LayoutParams(dp(108), ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) })
        }
        seriesBox.addView(android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(strip)
        })
    }

    // ---------- verder spelen vanaf een stand ----------

    private fun showResume() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val msg = TextView(this).apply {
            text = "Loading..."
            textSize = 14f
            setTextColor(C.ON_CARD_MUTED)
        }
        box.addView(msg)
        val dlg = AlertDialog.Builder(this)
            .setTitle("Continue from a state")
            .setView(ScrollView(this).apply { addView(box) })
            .setNeutralButton("RomM page") { _, _ -> start(true) }
            .setNegativeButton("Close", null)
            .show()
        io.execute {
            val items = try {
                Api.saveItems(base, token, game.id).filter { it.kind == "state" && it.url != null }
            } catch (e: Exception) { null }
            main.post {
                if (isFinishing || !dlg.isShowing) return@post
                if (items == null || items.isEmpty()) {
                    msg.text = if (items == null) "Couldn't load the saved states." else "No saved states."
                    return@post
                }
                box.removeAllViews()
                for (item in items) box.addView(resumeCard(item) {
                    dlg.dismiss()
                    startFromState(item)
                })
            }
        }
    }

    private fun resumeCard(item: SaveItem, pick: () -> Unit): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = roundBg(C.CHIP, dp(14).toFloat()).apply { setStroke(dp(1), C.OUTLINE) }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
            setOnClickListener { pick() }
        }
        if (item.thumb != null) {
            val shot = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(android.graphics.Color.BLACK)
                roundClip(dp(10).toFloat())
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(160)).apply { bottomMargin = dp(8) }
            }
            Img.load(shot, item.thumb, base, token)
            card.addView(shot)
        }
        card.addView(TextView(this).apply {
            text = "▶  " + item.date.ifBlank { item.name }
            textSize = 14f
            setTypeface(C.BODY, Typeface.BOLD)
            setTextColor(C.ON_CARD)
        })
        if (item.emulator.isNotBlank()) card.addView(TextView(this).apply {
            text = item.emulator
            textSize = 12f
            setTextColor(C.ON_CARD_MUTED)
        })
        return card
    }

    private fun startFromState(item: SaveItem) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("romId", game.id)
                .putExtra("name", game.name)
                .putExtra("cover", game.coverUrl)
                .putExtra("pid", game.platformId)
                .putExtra("hasSave", false)
                .putExtra("stateUrl", item.url)
                .putExtra("stateCore", item.emulator)
        )
    }

    // ---------- bewaarstanden beheren ----------

    private fun showSaves() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val msg = TextView(this).apply {
            text = "Loading..."
            textSize = 14f
            setTextColor(C.ON_CARD_MUTED)
        }
        box.addView(msg)
        val dlg = AlertDialog.Builder(this)
            .setTitle("Saved states")
            .setView(ScrollView(this).apply { addView(box) })
            .setNegativeButton("Close", null)
            .show()
        io.execute {
            val items = try { Api.saveItems(base, token, game.id) } catch (e: Exception) { null }
            main.post {
                if (isFinishing || !dlg.isShowing) return@post
                box.removeAllViews()
                if (items == null || items.isEmpty()) {
                    msg.text = if (items == null) "Couldn't load the saved states." else "No saved states."
                    box.addView(msg)
                    return@post
                }
                for (it in items) box.addView(saveRow(it, box))
            }
        }
    }

    private fun saveRow(item: SaveItem, box: LinearLayout): View {
        val thumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            roundClip(dp(8).toFloat())
            setBackgroundColor(C.CHIP)
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(48)).apply { marginEnd = dp(12) }
        }
        if (item.thumb != null) Img.load(thumb, item.thumb, base, token)
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(this@DetailActivity).apply {
                text = if (item.kind == "state") "State" else "Save"
                textSize = 14f
                setTypeface(C.BODY, Typeface.BOLD)
                setTextColor(C.ON_CARD)
            })
            addView(TextView(this@DetailActivity).apply {
                text = item.date.ifBlank { item.name }
                textSize = 12f
                setTextColor(C.ON_CARD_MUTED)
            })
        }
        val del = TextView(this).apply {
            text = "🗑"
            textSize = 20f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
            addView(thumb)
            addView(texts)
            addView(del)
        }
        del.setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage("Delete this ${if (item.kind == "state") "state" else "save"}${if (item.date.isNotBlank()) " from ${item.date}" else ""}? This can't be undone.")
                .setPositiveButton("Delete") { _, _ ->
                    io.execute {
                        val ok = try { Api.deleteSave(base, token, item); true } catch (e: Exception) { false }
                        main.post {
                            if (ok) {
                                box.removeView(row)
                                if (box.childCount == 0) box.addView(TextView(this).apply {
                                    text = "No saved states."
                                    textSize = 14f
                                    setTextColor(C.ON_CARD_MUTED)
                                })
                                Local.setHasSave(this, game.id, box.childCount > 0 && box.getChildAt(0) is LinearLayout)
                            } else {
                                Toast.makeText(this, "Couldn't delete it", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        return row
    }

    private fun note(text: String) = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(C.MUTED)
    }

    private fun addRow(label: String, value: String) {
        if (value.isBlank()) return
        details.addView(TextView(this).apply {
            text = label
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(C.MUTED)
            letterSpacing = 0.08f
            setPadding(0, dp(10), 0, dp(6))
        })
        details.addView(TextView(this).apply {
            text = value
            textSize = 14f
            setTextColor(C.TEXT)
            background = roundBg(C.CHIP, dp(10).toFloat())
            setPadding(dp(12), dp(7), dp(12), dp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        })
    }
}
