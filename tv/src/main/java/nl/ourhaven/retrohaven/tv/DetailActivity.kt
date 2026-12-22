package nl.ourhaven.retrohaven.tv

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import nl.ourhaven.retrohaven.Api
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Img
import nl.ourhaven.retrohaven.Local
import nl.ourhaven.retrohaven.Play
import nl.ourhaven.retrohaven.PlayOptions
import nl.ourhaven.retrohaven.Preview
import nl.ourhaven.retrohaven.SaveItem
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.dp
import java.util.concurrent.Executors

/** Gamepagina: hoes, info, spelen, stand laden en favoriet. */
class DetailActivity : AppCompatActivity() {
    private val SOFT = Color.argb(200, 255, 255, 255)
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var game: Game
    private lateinit var optionRow: LinearLayout
    private var options: PlayOptions? = null
    private var preview: Preview? = null
    private var resumed = false
    private var playId = 0

    private var summaryBox: ScrollView? = null
    private var scrolled = 0f

    /** Wacht even, schuift rustig tot het einde, wacht weer en begint opnieuw. */
    private val autoScroll = object : Runnable {
        override fun run() {
            val box = summaryBox ?: return
            val end = (box.getChildAt(0)?.height ?: 0) - box.height
            if (scrolled >= end && end > 0) {
                scrolled = 0f
                box.scrollTo(0, 0)
                main.postDelayed(this, 5000)
                return
            }
            // Ongeveer een regel per 2,5 seconde.
            if (end > 0) scrolled = minOf(end.toFloat(), scrolled + dp(1) * 0.3f)
            box.scrollTo(0, scrolled.toInt())
            main.postDelayed(this, if (end > 0 && scrolled >= end) 5000L else if (end > 0) 40L else 1000L)
        }
    }

    private fun startScroll() {
        main.removeCallbacks(autoScroll)
        main.postDelayed(autoScroll, 5000)
    }

    private val idle = Idle(this)

    override fun onUserInteraction() {
        super.onUserInteraction()
        idle.reset()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        idle.reset()
        preview?.start()
        startScroll()
        if (::played.isInitialized) showPlayed()
    }

    /** Tijdens het spelen mag het filmpje geen geheugen kosten. */
    override fun onPause() {
        resumed = false
        idle.stop()
        main.removeCallbacks(autoScroll)
        preview?.stop()
        super.onPause()
    }

    private lateinit var played: android.widget.TextView

    /** Hoe lang er op deze tv al aan gespeeld is; pas vanaf een minuut. */
    private fun showPlayed() {
        val min = (Local.playTimes(this).firstOrNull { it.first.id == game.id }?.second ?: 0L) / 60000
        played.text = if (min < 60) "Played $min min" else "Played ${min / 60} h ${min % 60} min"
        played.visibility = if (min < 1) android.view.View.GONE else android.view.View.VISIBLE
    }

    private fun pill(v: android.widget.TextView) = v.apply {
        background = box(if (currentTextColor == Color.BLACK) Color.WHITE else Tv.BUTTON, 24)
        tvFocus(radius = 24)
    }

    private fun shade(c: Int, f: Float) = Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    private fun tint(color: Int) = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(shade(color, 0.75f), shade(color, 0.25f))
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = Game(
            intent.getIntExtra("romId", -1), intent.getStringExtra("name") ?: "",
            intent.getStringExtra("cover"), intent.getIntExtra("pid", -1)
        )
        val base = Store.base(this)
        val token = Store.token(this) ?: return finish()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(42), dp(32), dp(42), dp(22))
            background = tint(Color.rgb(60, 56, 90))
            clipToPadding = false
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = box(Tv.CARD, 10)
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            clipToOutline = true
            elevation = dp(10).toFloat()
        }
        Img.load(cover, game.coverUrl, base, token)
        left.addView(cover, LinearLayout.LayoutParams(dp(203), dp(287)))
        // Emulator en BIOS staan onder de hoes, zodat het filmpje de ruimte krijgt.
        optionRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
        }
        left.addView(optionRow.margins(t = 12))
        val details = label("", 12f, SOFT)
        left.addView(details.margins(t = 16))
        root.addView(left, LinearLayout.LayoutParams(dp(203), -1).apply { marginEnd = dp(33) })

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        col.addView(label(game.name, 30f, Tv.TEXT, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        played = label("", 12f, Tv.STAR, true).apply {
            maxLines = 1
            background = box(Color.argb(70, 0, 0, 0), 14)
            setPadding(dp(11), dp(4), dp(11), dp(4))
            visibility = android.view.View.GONE
        }
        col.addView(chips.margins(t = 8))
        // Drie regels hoog; een langere beschrijving schuift vanzelf langzaam omhoog.
        val summary = label("", 13f, Tv.TEXT).apply { includeFontPadding = false }
        val about = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = android.view.View.OVER_SCROLL_NEVER
            // Het scherm laat onderdelen buiten hun vak tekenen (voor de focusrand); de tekst mag dat niet.
            outlineProvider = android.view.ViewOutlineProvider.BOUNDS
            clipToOutline = true
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            addView(summary)
        }
        col.addView(about.margins(w = -1, h = summary.lineHeight * 3, t = 10, b = 10))
        summaryBox = about

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
        }
        val play = pill(button("▶  Play", true) { play(null) }).apply {
            id = android.view.View.generateViewId()
            textSize = 17f
            setPadding(dp(46), dp(11), dp(46), dp(11))
        }
        buttons.addView(play.margins(r = 14))
        buttons.addView(pill(button("Start fresh") { play(null, fresh = true) }).margins(r = 10))
        buttons.addView(pill(button("Load state") { states() }).margins(r = 10))
        val fav = pill(button("") {})
        fun favText() { fav.text = if (Local.isFavorite(this, game.id)) "★ Favorite" else "☆ Favorite" }
        fav.setOnClickListener {
            Local.toggleFavorite(this, game)
            favText()
        }
        favText()
        buttons.addView(fav)
        // Verschijnt alleen als er meer games uit dezelfde serie zijn.
        val series = pill(button("Series") {})
        series.visibility = android.view.View.GONE
        buttons.addView(series.margins(l = 10))
        col.addView(buttons)
        io.execute {
            val found = try { Api.series(base, token, game.id, game.name) } catch (e: Exception) { return@execute }
            val list = Hidden.games(this, found.map { it.first })
            if (list.isEmpty()) return@execute
            main.post {
                if (isFinishing) return@post
                series.visibility = android.view.View.VISIBLE
                series.setOnClickListener {
                    GridActivity.series = list
                    startActivity(Intent(this, GridActivity::class.java).putExtra("series", true))
                }
            }
        }
        // Onderaan: groot vak voor het filmpje met rechts twee screenshots; vult de rest van het scherm.
        val media = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(media, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(14) })
        playId = play.id
        root.addView(col, LinearLayout.LayoutParams(0, -1, 1f))
        setContentView(root)
        play.requestFocus()

        io.execute {
            val info = try { Api.gameInfo(base, token, game.id) } catch (e: Exception) { null } ?: return@execute
            main.post {
                if (isFinishing) return@post
                for (text in listOf(info.platform, info.year, info.genres.substringBefore(","), info.players, info.rating.removeSuffix(" / 5"))) {
                    if (text.isBlank()) continue
                    val chip = label(text, 12f, Tv.TEXT, true).apply {
                        maxLines = 1
                        maxWidth = dp(190)
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        background = box(Color.argb(70, 0, 0, 0), 14)
                        setPadding(dp(11), dp(4), dp(11), dp(4))
                    }
                    chips.addView(chip.margins(r = 7))
                }
                chips.addView(played)
                showPlayed()
                summary.text = info.summary.replace(Regex("\\s+"), " ")
                details.text = listOf(info.developers, info.size).filter { it.isNotBlank() }.joinToString("  ·  ")
                if (info.coverLarge.isNotBlank()) Img.bitmap(info.coverLarge, base, token) { if (it != null) cover.setImageBitmap(it) }
                if (info.slug.isNotBlank()) {
                    root.background = tint(Tv.accentFor(info.slug))
                    Img.bitmap("$base/assets/romm/resources/system-art/${info.slug}.jpg", base, token) { bmp ->
                        if (bmp != null && !isFinishing) root.background = tint(bmp.getPixel(2, bmp.height / 2))
                    }
                }
                fun picture(url: String?) = ImageView(this@DetailActivity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    if (url != null) {
                        background = box(Tv.CARD)
                        outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                        clipToOutline = true
                        Img.load(this, url, base, token)
                    }
                }
                val first = info.screenshots.firstOrNull()
                val big: android.view.View? = when {
                    info.video.isNotBlank() -> Preview(this@DetailActivity, info.video, base, token, first).also {
                        preview = it
                        if (resumed) it.start()
                    }
                    first != null -> picture(first)
                    else -> null
                }
                if (big == null) return@post
                media.addView(big, LinearLayout.LayoutParams(0, -1, 405f).apply { marginEnd = dp(12) })
                val side = LinearLayout(this@DetailActivity).apply { orientation = LinearLayout.VERTICAL }
                for (i in 1..2) {
                    side.addView(picture(info.screenshots.getOrNull(i)), LinearLayout.LayoutParams(-1, 0, 1f).apply {
                        if (i == 2) topMargin = dp(10)
                    })
                }
                media.addView(side, LinearLayout.LayoutParams(0, -1, 220f))
            }
        }
        io.execute {
            val o = Play.load(base, token, game.id)
            main.post {
                if (isFinishing) return@post
                options = o
                showOptions()
            }
        }
    }

    /** Knoppen voor emulator en BIOS, net als op de telefoon. */
    private fun showOptions(focus: Int = -1) {
        optionRow.removeAllViews()
        val o = options ?: return
        fun chip(text: String, action: () -> Unit) {
            val v = pill(button("$text  ▾", false, action))
            v.textSize = 13f
            v.maxLines = 1
            v.maxWidth = dp(203)
            v.id = android.view.View.generateViewId()
            v.nextFocusRightId = playId
            v.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            optionRow.addView(v.margins(b = 8))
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
        optionRow.getChildAt(0)?.let { findViewById<android.view.View>(playId)?.nextFocusLeftId = it.id }
        if (focus >= 0) optionRow.getChildAt(focus)?.requestFocus()
    }

    private fun pickCore(o: PlayOptions) {
        val own = Play.core(this, game.id)?.takeIf { it in o.cores }
        val def = Play.systemCore(this, o.slug)?.takeIf { it in o.cores }
        val items = ArrayList<Pair<String, () -> Unit>>()
        items.add("This game: Auto" to { Play.setCore(this, game.id, null) })
        for (core in o.cores) items.add("This game: $core" to { Play.setCore(this, game.id, core) })
        for (core in o.cores) items.add("All ${o.slug} games: $core" to { Play.setSystemCore(this, o.slug, core) })
        items.add("All ${o.slug} games: no fixed emulator" to { Play.setSystemCore(this, o.slug, null) })
        val checked = if (own != null) 1 + o.cores.indexOf(own) else 0
        val menu = SideMenu(this, "Emulator", if (def == null) "" else "System: $def")
        for ((i, item) in items.withIndex()) {
            menu.row(if (i == checked) "check" else "play", item.first) {
                item.second()
                menu.dismiss()
                showOptions(0)
            }
        }
        menu.show(checked)
    }

    private fun pickBios(o: PlayOptions) {
        val own = Play.bios(this, game.id)
        val names = listOf("Auto") + o.bios.map { it.name }
        val menu = SideMenu(this, "BIOS")
        val checked = o.bios.indexOfFirst { it.id == own } + 1
        for ((i, name) in names.withIndex()) {
            menu.row(if (i == checked) "check" else "save", name) {
                Play.setBios(this, game.id, if (i == 0) 0 else o.bios[i - 1].id)
                menu.dismiss()
                showOptions(if (o.cores.size > 1) 1 else 0)
            }
        }
        menu.show(checked)
    }

    private fun play(state: SaveItem?, fresh: Boolean = false) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("romId", game.id).putExtra("name", game.name).putExtra("pid", game.platformId).putExtra("cover", game.coverUrl)
                .putExtra("stateUrl", state?.url).putExtra("stateCore", state?.emulator).putExtra("fresh", fresh)
        )
    }

    private fun states() {
        val base = Store.base(this)
        val token = Store.token(this) ?: return
        io.execute {
            val list = try {
                Api.saveItems(base, token, game.id).filter { it.kind == "state" && it.url != null }
            } catch (e: Exception) { null }
            main.post {
                if (isFinishing) return@post
                if (list.isNullOrEmpty()) {
                    Toast.makeText(this, if (list == null) "Can't reach the server" else "No saved states yet", Toast.LENGTH_SHORT).show()
                    return@post
                }
                val menu = SideMenu(this, "Load state", game.name)
                for (item in list) {
                    val row = menu.row("load", item.date) {
                        menu.dismiss()
                        play(item)
                    }
                    item.thumb?.let { row.picture(it) }
                }
                menu.show()
            }
        }
    }
}
