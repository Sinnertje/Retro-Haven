package nl.ourhaven.retrohaven.tv

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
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
    private var added: List<Game> = emptyList()
    private var platforms: List<Platform> = emptyList()
    private var shown = ""
    private var error = ""
    private var backdrop: Backdrop? = null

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
        }
        build()
        load()
    }

    override fun onResume() {
        super.onResume()
        if (Store.token(this) != null && shown != signature()) build()
    }

    private fun signature() = Local.recent(this).joinToString { "${it.id}" } + "|" +
        Local.favorites(this).joinToString { "${it.id}" } + "|" + added.size + "|" + platforms.size + "|" + error

    private fun load() {
        val base = Store.base(this)
        val token = Store.token(this) ?: return
        error = ""
        io.execute {
            try {
                val p = Api.platforms(base, token)
                val a = Api.games(base, token, null, null, 0, 20, "", false, "created_at", "desc").items
                main.post { platforms = p; added = a; build() }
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

    private fun build() {
        shown = signature()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(40), dp(24), dp(40), dp(32))
            clipChildren = false
            clipToPadding = false
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(ImageView(this).apply { setImageResource(R.drawable.logo) }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) })
        top.addView(label("RETRO HAVEN TV", 20f, Tv.CYAN, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        fun tool(text: String, icon: Int, action: () -> Unit) {
            val v = button(text, false, action)
            v.margins(l = 8)
            v.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
            v.compoundDrawablePadding = dp(6)
            top.addView(v)
        }
        tool("Search", R.drawable.ic_search) { grid(search = true) }
        tool("Systems", R.drawable.ic_systems) { grid() }
        tool("Controller", R.drawable.ic_pad) { startActivity(Intent(this, PadActivity::class.java)) }
        tool("Update", R.drawable.ic_update) { Updater.check(this) }
        col.addView(top)
        if (error.isNotEmpty()) {
            col.addView(label(error, 14f, Tv.PINK).margins(t = 12))
            col.addView(button("Try again") { load() }.margins(t = 8))
        }

        var first: View? = null
        val recent = Local.recent(this)
        recent.firstOrNull()?.let { g -> first = hero(col, g) }
        row(col, "Continue playing", recent.drop(1))?.let { if (first == null) first = it }
        row(col, "Favorites", Local.favorites(this))?.let { if (first == null) first = it }
        row(col, "Recently added", added)?.let { if (first == null) first = it }

        if (platforms.isNotEmpty()) {
            col.addView(label("Systems", 16f, Tv.TEXT, true).margins(t = 16, b = 8))
            val line = line()
            for (p in platforms) {
                val tile = systemTile(p)
                line.addView(tile)
                if (first == null) first = tile
            }
            col.addView(scroller(line))
        }

        val back = Backdrop(this)
        backdrop = back
        back.addView(ScrollView(this).apply {
            isFocusable = false
            addView(col)
        }, FrameLayout.LayoutParams(-1, -1))
        setContentView(back)
        (recent.firstOrNull() ?: added.firstOrNull())?.let { back.show(it) }
        first?.requestFocus()
    }

    private fun grid(platformId: Int = -1, search: Boolean = false) {
        startActivity(Intent(this, GridActivity::class.java).putExtra("pid", platformId).putExtra("search", search))
    }

    /** Logo, naam en aantal games van een systeem. */
    private fun systemTile(p: Platform): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = box(Tv.CARD, 10)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            tvFocus(1.08f, 10)
            setOnClickListener { grid(p.id) }
        }
        val logo = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        // RomM bewaart het logo van een systeem als <slug>.ico.
        val base = Store.base(this)
        Img.load(logo, if (p.slug.isNotBlank()) "$base/assets/platforms/${p.slug}.ico" else null, base, Store.token(this))
        tile.addView(logo, LinearLayout.LayoutParams(dp(48), dp(48)))
        tile.addView(label(p.name, 12f, Tv.TEXT, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }.margins(t = 4))
        tile.addView(label("${p.count} games", 10f, Tv.MUTED))
        tile.layoutParams = LinearLayout.LayoutParams(dp(140), dp(108)).apply { marginEnd = dp(12) }
        return tile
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
        text.addView(label("Continue playing", 13f, Tv.PINK))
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
}
