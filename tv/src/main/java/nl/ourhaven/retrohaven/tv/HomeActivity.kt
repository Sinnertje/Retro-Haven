package nl.ourhaven.retrohaven.tv

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import nl.ourhaven.retrohaven.Api
import nl.ourhaven.retrohaven.ApiException
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Img
import nl.ourhaven.retrohaven.Local
import nl.ourhaven.retrohaven.Platform
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.Updater
import nl.ourhaven.retrohaven.dp
import java.util.concurrent.Executors

/** Startscherm met rijen: verder spelen, favorieten, onlangs toegevoegd en systemen. */
class HomeActivity : AppCompatActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var platforms: List<Platform> = emptyList()
    /** Ook de verborgen systemen, voor de lijst in Instellingen. */
    private var allPlatforms: List<Platform> = emptyList()
    private var shown = ""
    private var error = ""
    private var backdrop: Backdrop? = null
    /** De smalle balk links; klapt uit zodra je erin staat. */
    private var rail: LinearLayout? = null
    private var lastContent: View? = null
    private var screen: ScrollView? = null
    private var systems: Carousel? = null
    private var coversChecked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Store.token(this) == null) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener { _, v ->
            val g = (v as? Tile)?.game ?: v?.tag as? Game
            if (g != null) backdrop?.show(g)
            val inRail = v != null && v.parent === rail
            if (v != null && !inRail) place(v)
            if (!inRail) lastContent = v
            openRail(inRail)
        }
        build()
        load()
    }

    /** Boven: alleen de draaimolen op een rustige achtergrond. Eronder: verder spelen. */
    private fun place(v: View) {
        val c = systems
        val top = c != null && v === c
        backdrop?.picture(!top)
        val scroll = screen ?: return
        if (c != null) scroll.post { scroll.smoothScrollTo(0, if (top) 0 else c.bottom) }
    }

    override fun onStop() {
        super.onStop()
        systems?.release()
    }

    override fun onResume() {
        super.onResume()
        systems?.invalidate()
        if (Store.token(this) != null && shown != signature()) build()
    }

    private fun signature() = Local.recent(this).joinToString { "${it.id}:${it.coverUrl}" } + "|" +
        Local.favorites(this).joinToString { "${it.id}:${it.coverUrl}" } + "|" + platforms.size + "|" + error

    private fun load() {
        val base = Store.base(this)
        val token = Store.token(this) ?: return
        error = ""
        io.execute {
            try {
                val p = Api.platforms(base, token)
                main.post { allPlatforms = p; platforms = Hidden.platforms(this, p); build(); checkCovers() }
            } catch (e: ApiException) {
                main.post {
                    if (e.code == 401 || e.code == 403) {
                        Store.clear(this)
                        startActivity(Intent(this, LoginActivity::class.java))
                        finish()
                    } else {
                        error = "Server error ${e.code}"
                        build()
                    }
                }
            } catch (e: Exception) {
                main.post { error = "Can't reach the server"; build() }
            }
        }
    }

    /** Eén keer per start: haal de hoezen van verder spelen en favorieten opnieuw van de server. */
    private fun checkCovers() {
        if (coversChecked) return
        coversChecked = true
        val base = Store.base(this)
        val token = Store.token(this) ?: return
        val games = (Local.recent(this) + Local.favorites(this)).distinctBy { it.id }
        io.execute {
            val found = games.mapNotNull { g ->
                val url = try { Api.cover(base, token, g.id) } catch (e: Exception) { null }
                if (url != null && url != g.coverUrl) g.id to url else null
            }
            main.post {
                if (isFinishing || found.isEmpty()) return@post
                for ((id, url) in found) Local.setCover(this, id, url)
                build()
            }
        }
    }

    private fun build() {
        shown = signature()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(84), dp(8), dp(32), dp(32))
            clipChildren = false
            clipToPadding = false
        }
        if (error.isNotEmpty()) {
            col.addView(label(error, 14f, Tv.STAR).margins(t = 12))
            col.addView(button("Try again") { load() }.margins(t = 8))
        }

        var first: View? = null
        val recent = Hidden.games(this, Local.recent(this))
        // Eerst de systemen, schermvullend; verder spelen staat een scherm lager.
        var carousel: Carousel? = null
        if (platforms.isNotEmpty()) {
            val hint = if (recent.isEmpty()) "" else "\u25BC  Continue playing"
            val c = Carousel(this, platforms, system, hint, { system = it }) { grid(it.id, name = it.name) }
            col.addView(c, LinearLayout.LayoutParams(-1, resources.displayMetrics.heightPixels).apply {
                setMargins(-dp(20), -dp(8), -dp(32), 0)
            })
            carousel = c
            first = c
        }
        // Minstens een scherm hoog, zodat er niets van de draaimolen blijft staan als je hier bent.
        val below = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            if (recent.isNotEmpty()) minimumHeight = resources.displayMetrics.heightPixels
        }
        recent.firstOrNull()?.let { g -> hero(below, g).also { if (first == null) first = it } }
        row(below, "Continue playing", recent.drop(1))?.let { if (first == null) first = it }
        col.addView(below, LinearLayout.LayoutParams(-1, -2))
        systems = carousel

        val back = Backdrop(this)
        backdrop = back
        val scroll = ScrollView(this).apply {
            isFocusable = false
            addView(col)
        }
        back.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        val home = first
        back.addView(buildRail {
            scroll.smoothScrollTo(0, 0)
            home?.requestFocus()
        }, FrameLayout.LayoutParams(dp(RAIL_CLOSED), -1))
        screen = scroll
        setContentView(back)
        recent.firstOrNull()?.let { back.show(it) }
        first?.requestFocus()
    }

    private fun buildRail(home: () -> Unit): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(20), dp(8), dp(20))
            setBackgroundColor((Tv.PANEL and 0x00FFFFFF) or (0xE6 shl 24))
        }
        bar.addView(ImageView(this).apply { setImageResource(R.drawable.logo) },
            LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginStart = dp(6) })
        bar.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val items = ArrayList<View>()
        fun tool(text: String, icon: Int, action: () -> Unit) {
            val v = button("", false, action)
            v.id = View.generateViewId()
            v.tag = text
            v.contentDescription = text
            v.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            v.setPadding(dp(14), dp(10), dp(10), dp(10))
            v.maxLines = 1
            v.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
            v.compoundDrawablePadding = dp(12)
            v.margins(t = 8, w = -1)
            // Naar rechts: terug naar waar je was.
            v.setOnKeyListener { _, code, e ->
                val back = lastContent
                if (code != KeyEvent.KEYCODE_DPAD_RIGHT || back == null || !back.isAttachedToWindow) return@setOnKeyListener false
                if (e.action == KeyEvent.ACTION_DOWN) back.requestFocus()
                true
            }
            bar.addView(v)
            items.add(v)
        }
        tool("Home", R.drawable.ic_home, home)
        tool("Search", R.drawable.ic_search) { grid(search = true) }
        tool("Favorites", R.drawable.ic_star) { startActivity(Intent(this, GridActivity::class.java).putExtra("favorites", true)) }
        tool("Controller", R.drawable.ic_pad) { startActivity(Intent(this, PadActivity::class.java)) }
        tool("Storage", R.drawable.ic_storage) { Downloads.show(this) }
        tool("Settings", R.drawable.ic_settings) {
            Settings.show(this, allPlatforms) {
                platforms = Hidden.platforms(this, allPlatforms)
                system = 0
                build()
            }
        }
        tool("Update", R.drawable.ic_update) { Updater.check(this) }
        items.first().nextFocusUpId = items.first().id
        items.last().nextFocusDownId = items.last().id
        bar.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        rail = bar
        return bar
    }

    private fun openRail(open: Boolean) {
        val bar = rail ?: return
        val width = dp(if (open) RAIL_OPEN else RAIL_CLOSED)
        if (bar.layoutParams.width == width) return
        for (i in 0 until bar.childCount) {
            val v = bar.getChildAt(i) as? TextView ?: continue
            v.text = if (open) v.tag as String else ""
        }
        bar.layoutParams = bar.layoutParams.apply { this.width = width }
    }

    private fun grid(platformId: Int = -1, search: Boolean = false, name: String = "") {
        startActivity(
            Intent(this, GridActivity::class.java).putExtra("pid", platformId).putExtra("search", search).putExtra("name", name)
        )
    }

    /** Grote balk bovenaan met het laatst gespeelde spel en een screenshot als achtergrond. */
    private fun hero(col: LinearLayout, g: Game): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val cover = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        Img.load(cover, g.coverUrl, Store.base(this), Store.token(this))
        box.addView(cover, LinearLayout.LayoutParams(dp(96), dp(130)).apply { marginEnd = dp(20) })
        val text = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
        }
        text.addView(label("Continue playing", 13f, Tv.STAR))
        text.addView(label(g.name, 28f, Tv.TEXT, true).apply { maxLines = 2 }.margins(b = 12))
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
        }
        val play = button("Play", true) {
            startActivity(
                Intent(this, PlayerActivity::class.java)
                    .putExtra("romId", g.id).putExtra("name", g.name).putExtra("pid", g.platformId).putExtra("cover", g.coverUrl)
            )
        }.margins(r = 12)
        buttons.addView(play)
        val load = button("Load state") { openGame(g) }
        buttons.addView(load)
        play.tag = g
        load.tag = g
        text.addView(buttons)
        box.addView(text, LinearLayout.LayoutParams(0, -2, 1f))

        val frame = FrameLayout(this).apply {
            background = this@HomeActivity.box(Tv.CARD, 12)
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            clipToOutline = true
        }
        val shot = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        frame.addView(shot, FrameLayout.LayoutParams(-1, -1))
        val rgb = Tv.CARD and 0x00FFFFFF
        frame.addView(View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(rgb or (0xF5 shl 24), rgb or (0xC0 shl 24), rgb or (0x30 shl 24))
            )
        }, FrameLayout.LayoutParams(-1, -1))
        frame.addView(box, FrameLayout.LayoutParams(-1, -1))
        Shots.get(this, g.id) { url -> Img.load(shot, url, Store.base(this), Store.token(this)) }
        col.addView(frame, LinearLayout.LayoutParams(-1, dp(186)).apply { topMargin = dp(16) })
        return play
    }

    private fun line() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(6), dp(6), dp(6), dp(6))
        clipChildren = false
        clipToPadding = false
    }

    private fun scroller(line: LinearLayout) = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        isFocusable = false
        clipChildren = false
        clipToPadding = false
        addView(line)
    }

    private fun row(col: LinearLayout, title: String, games: List<Game>): View? {
        if (games.isEmpty()) return null
        col.addView(label(title, 16f, Tv.TEXT, true).margins(t = 16))
        val line = line()
        var first: View? = null
        for (g in games) {
            val t = Tile(this, dp(108), dp(144))
            t.bind(g)
            t.setOnClickListener { openGame(g) }
            t.favoriteOnY({ g })
            line.addView(t.margins(r = 14))
            if (first == null) first = t
        }
        col.addView(scroller(line))
        return first
    }

    private companion object {
        const val RAIL_CLOSED = 64
        const val RAIL_OPEN = 180
        /** Gekozen systeem in de draaimolen, zodat je er terugkomt na opnieuw opbouwen. */
        var system = 0
    }
}
