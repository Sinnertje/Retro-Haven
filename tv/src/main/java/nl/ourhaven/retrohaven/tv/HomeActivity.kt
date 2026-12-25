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
import nl.ourhaven.retrohaven.Splash
import nl.ourhaven.retrohaven.Api
import nl.ourhaven.retrohaven.ApiException
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Img
import nl.ourhaven.retrohaven.FavSync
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
    /** Het menu bovenin, over de draaimolen heen. */
    private var menu: LinearLayout? = null
    /** Draaimolen en menu samen: het eerste scherm. */
    private var topArea: View? = null
    private var screen: ScrollView? = null
    private var systems: Carousel? = null
    private var coversChecked = false
    /** Het vak onder de draaimolen: verder spelen van het gekozen systeem. */
    private var below: LinearLayout? = null
    private val picks = HashMap<Int, List<Game>>()
    private val picking = HashSet<Int>()
    private val fill = Runnable { fillBelow() }
    private val idle = Idle(this)

    override fun onPause() {
        idle.stop()
        super.onPause()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        idle.reset()
    }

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
            if (v != null) place(v)
        }
        build()
        load()
        if (savedInstanceState == null) {
            Splash.show(this)
            Updater.checkOnStart(this)
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN && Splash.skip()) return true
        return super.dispatchKeyEvent(event)
    }

    /** Boven: alleen de draaimolen op een rustige achtergrond. Eronder: verder spelen. */
    private fun place(v: View) {
        val area = topArea ?: return
        val top = v === systems || v.parent === menu
        backdrop?.picture(!top)
        if (!top) tint()
        val scroll = screen ?: return
        if (systems != null) scroll.post { scroll.smoothScrollTo(0, if (top) 0 else area.bottom) }
    }

    /** De kleur van het gekozen systeem achter verder spelen. */
    private fun tint() {
        systems?.color(system)?.let { backdrop?.tint(it) }
    }

    override fun onStop() {
        super.onStop()
        systems?.release()
    }

    override fun onResume() {
        super.onResume()
        idle.reset()
        systems?.invalidate()
        if (Store.token(this) != null && shown != signature()) build()
        FavSync.sync(this) { if (!isFinishing && !isDestroyed && shown != signature()) build() }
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
            setPadding(dp(32), dp(8), dp(32), dp(32))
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
        val area = FrameLayout(this)
        if (platforms.isNotEmpty()) {
            val hint = { i: Int ->
                val played = platforms.getOrNull(i)?.let { Local.recentFor(this, it.id).isNotEmpty() } == true
                if (played) "\u25BC  Continue playing" else "\u25BC  Try a game"
            }
            val c = Carousel(this, platforms, system, hint, { select(it) }) { grid(it.id, name = it.name) }
            c.id = View.generateViewId()
            area.addView(c, FrameLayout.LayoutParams(-1, -1))
            carousel = c
            first = c
        }
        val bar = buildMenu(carousel)
        area.addView(bar, FrameLayout.LayoutParams(-1, -2))
        // Zonder systemen (laden of geen verbinding) is het menu alles wat er bovenaan staat.
        val height = if (carousel == null) -2 else resources.displayMetrics.heightPixels
        col.addView(area, 0, LinearLayout.LayoutParams(-1, height).apply {
            setMargins(-dp(32), -dp(8), -dp(32), 0)
        })
        topArea = area
        if (first == null && error.isEmpty() && recent.isEmpty()) first = bar.getChildAt(0)
        // Minstens een scherm hoog, zodat er niets van de draaimolen blijft staan als je hier bent.
        val under = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            if (carousel != null) minimumHeight = resources.displayMetrics.heightPixels
        }
        below = under
        col.addView(under, LinearLayout.LayoutParams(-1, -2))
        systems = carousel

        val back = Backdrop(this)
        backdrop = back
        val scroll = ScrollView(this).apply {
            isFocusable = false
            addView(col)
        }
        back.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        screen = scroll
        setContentView(back)
        val hero = fillBelow()
        (first ?: hero)?.requestFocus()
    }

    private fun select(i: Int) {
        system = i
        // Meteen leeg, en pas vullen als je even op een systeem blijft staan.
        below?.removeAllViews()
        main.removeCallbacks(fill)
        main.postDelayed(fill, 300)
    }

    /** Vult het vak onder de draaimolen en geeft de Play-knop terug. */
    private fun fillBelow(): View? {
        val under = below ?: return null
        under.removeAllViews()
        val platform = if (systems == null) null else platforms.getOrNull(system.coerceIn(0, maxOf(0, platforms.size - 1)))
        var games = if (platform == null) Hidden.games(this, Local.recent(this)) else Local.recentFor(this, platform.id)
        var heading = "Continue playing"
        var more = "Continue playing"
        if (platform != null) {
            heading = "Continue playing  \u00B7  ${platform.name}"
            more = "More ${platform.name} games you played"
            if (games.isEmpty()) {
                heading = "Try one of these  \u00B7  ${platform.name}"
                more = "More to try"
                games = picks[platform.id] ?: emptyList<Game>().also { pick(platform.id) }
            }
        }
        val g = games.firstOrNull() ?: return null
        val play = hero(under, g, heading)
        row(under, more, games.drop(1))
        backdrop?.show(g)
        tint()
        return play
    }

    /** Een paar willekeurige games voor een systeem waarop nog niet gespeeld is. */
    private fun pick(pid: Int) {
        if (!picking.add(pid)) return
        val base = Store.base(this)
        val token = Store.token(this) ?: return
        io.execute {
            val found = try {
                val total = Api.games(base, token, pid, null, 0, 1, "").total
                val off = if (total > 12) (0..(total - 12)).random() else 0
                Api.games(base, token, pid, null, off, 12, "").items.shuffled()
            } catch (e: Exception) {
                null
            }
            main.post {
                picking.remove(pid)
                if (found == null || isFinishing) return@post
                picks[pid] = found
                if (platforms.getOrNull(system)?.id == pid && below?.childCount == 0) fillBelow()
            }
        }
    }

    /** Tekstmenu bovenin. Onder "Systems" staat een streep, het gekozen item krijgt een wit vlak. */
    private fun buildMenu(carousel: Carousel?): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(40), dp(20), dp(32), dp(12))
        }
        val items = ArrayList<TextView>()
        fun tool(text: String, current: Boolean, action: () -> Unit) {
            val v = TextView(this)
            v.id = View.generateViewId()
            v.text = text
            v.textSize = 16f
            v.typeface = android.graphics.Typeface.DEFAULT_BOLD
            v.setPadding(dp(12), dp(6), dp(12), dp(8))
            v.isFocusable = true
            v.isClickable = true
            v.setOnClickListener { action() }
            fun paint(focused: Boolean) {
                v.setTextColor(if (focused) Color.BLACK else if (current) Color.WHITE else Color.argb(185, 255, 255, 255))
                v.setShadowLayer(if (focused) 0f else dp(4).toFloat(), 0f, dp(1).toFloat(), Color.argb(150, 0, 0, 0))
                v.background = when {
                    focused -> box(Color.WHITE, 20)
                    current -> LayerDrawable(arrayOf<Drawable>(box(Color.WHITE, 2))).apply {
                        setLayerGravity(0, Gravity.BOTTOM or Gravity.FILL_HORIZONTAL)
                        setLayerHeight(0, dp(3))
                        setLayerInset(0, dp(12), 0, dp(12), 0)
                    }
                    else -> null
                }
                // Een nieuwe achtergrond zet de marges opnieuw.
                v.setPadding(dp(12), dp(6), dp(12), dp(8))
            }
            paint(false)
            v.setOnFocusChangeListener { _, has -> paint(has) }
            carousel?.let { v.nextFocusDownId = it.id }
            bar.addView(v, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
            items.add(v)
        }
        tool("Systems", true) { carousel?.requestFocus() }
        tool("Search", false) { grid(search = true) }
        tool("Favorites", false) { startActivity(Intent(this, GridActivity::class.java).putExtra("favorites", true)) }
        tool("Controller", false) { startActivity(Intent(this, PadActivity::class.java)) }
        tool("Storage", false) { Downloads.show(this) }
        tool("Settings", false) {
            Settings.show(this, allPlatforms) {
                platforms = Hidden.platforms(this, allPlatforms)
                system = 0
                build()
            }
        }
        tool("Update", false) { Updater.check(this) }
        items.first().nextFocusLeftId = items.first().id
        items.last().nextFocusRightId = items.last().id
        carousel?.nextFocusUpId = items.first().id
        menu = bar
        return bar
    }

    private fun grid(platformId: Int = -1, search: Boolean = false, name: String = "") {
        startActivity(
            Intent(this, GridActivity::class.java).putExtra("pid", platformId).putExtra("search", search).putExtra("name", name)
                .putExtra("slug", allPlatforms.firstOrNull { it.id == platformId }?.slug.orEmpty())
        )
    }

    /** Grote balk bovenaan met het laatst gespeelde spel en een screenshot als achtergrond. */
    private fun hero(col: LinearLayout, g: Game, heading: String): View {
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
        text.addView(label(heading, 13f, Tv.STAR))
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
        /** Gekozen systeem in de draaimolen, zodat je er terugkomt na opnieuw opbouwen. */
        var system = 0
    }
}
