package nl.ourhaven.retrohaven.tv

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import nl.ourhaven.retrohaven.Api
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Img
import nl.ourhaven.retrohaven.Local
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.dp
import java.util.concurrent.Executors

/** De gamelijst van een systeem, de favorieten of het zoekresultaat, over het hele scherm. */
class GridActivity : AppCompatActivity() {
    private val idle = Idle(this)

    override fun onResume() {
        super.onResume()
        idle.reset()
    }

    override fun onPause() {
        idle.stop()
        super.onPause()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        idle.reset()
    }

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val games = ArrayList<Game>()
    private var total = 0
    /** Hoeveel er al van de server is gehaald; verborgen systemen tellen daarin wel mee. */
    private var fetched = 0
    private var platformId: Int? = null
    private var search = ""
    private var local: (() -> List<Game>)? = null
    private var loading = false
    private var generation = 0
    private lateinit var heading: android.widget.TextView
    private lateinit var grid: RecyclerView
    private lateinit var empty: android.widget.TextView
    private lateinit var sub: android.widget.TextView
    private lateinit var big: ImageView
    private lateinit var bigName: android.widget.TextView
    private lateinit var bigConsole: android.widget.TextView
    private val SOFT = Color.argb(200, 255, 255, 255)
    private val adapter = Games()
    /** Consolenamen per systeem, alleen nodig in zoekresultaten en favorieten. */
    private var consoles: Map<Int, String> = emptyMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(32), dp(22), dp(32), 0)
            clipChildren = false
        }
        // Bovenin de naam, rechts de zoekknop.
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        heading = label("", 24f, Tv.TEXT, true)
        heading.maxLines = 1
        titles.addView(heading)
        sub = label("", 12f, SOFT)
        titles.addView(sub)
        top.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(button("Search") { askSearch() })
        page.addView(top, LinearLayout.LayoutParams(-1, -2))
        empty = label("", 14f, SOFT)
        page.addView(empty)

        // Links de gekozen game groot, rechts het rooster.
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
        }
        val side = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), dp(14), dp(14))
        }
        big = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = box(Color.argb(60, 0, 0, 0), 12)
            clipToOutline = true
            elevation = dp(8).toFloat()
        }
        side.addView(big, LinearLayout.LayoutParams(dp(200), dp(268)))
        bigName = label("", 18f, Tv.TEXT, true)
        bigName.maxLines = 2
        bigName.ellipsize = TextUtils.TruncateAt.END
        side.addView(bigName, LinearLayout.LayoutParams(dp(200), -2).apply { topMargin = dp(10) })
        bigConsole = label("", 12f, SOFT)
        side.addView(bigConsole)
        side.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        side.addView(label("A = open    B = back\nY = favorite    X = search", 12f, SOFT))
        body.addView(side, LinearLayout.LayoutParams(dp(226), -1))
        grid = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@GridActivity, 5)
            adapter = this@GridActivity.adapter
            clipToPadding = false
            clipChildren = false
            setPadding(dp(14), dp(12), 0, dp(24))
            // Weggescrolde hoesjes mogen niet over de titel en de zoekknop heen tekenen.
            outlineProvider = android.view.ViewOutlineProvider.BOUNDS
            clipToOutline = true
        }
        body.addView(grid, LinearLayout.LayoutParams(0, -1, 1f))
        page.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        page.background = tint(Color.parseColor("#2A2745"))
        setContentView(page)
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener { _, v ->
            (v as? Tile)?.game?.let { preview(it) }
        }
        // Na zoeken binnen een lijst brengt Terug je eerst naar de hele lijst.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (search.isNotEmpty() && !intent.getBooleanExtra("search", false)) start() else finish()
            }
        })
        colorFor(intent.getStringExtra("slug").orEmpty(), page)

        if (intent.getIntExtra("pid", -1) < 0) loadConsoles()
        if (intent.getBooleanExtra("search", false)) askSearch() else start()
    }

    /** De lijst zoals die geopend is, zonder zoekwoord. */
    private fun start() {
        search = ""
        val pid = intent.getIntExtra("pid", -1)
        val name = intent.getStringExtra("name").orEmpty()
        when {
            intent.getBooleanExtra("favorites", false) -> showLocal("Favorites") { Hidden.games(this, Local.favorites(this)) }
            pid >= 0 -> show(name, pid, "")
            else -> show("All games", null, "")
        }
    }

    private fun tint(color: Int) = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(shade(color, 0.85f), shade(color, 0.3f))
    )

    private fun shade(c: Int, f: Float) = Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    /** Dezelfde kleur als de plaat van dit systeem. */
    private fun colorFor(slug: String, page: View) {
        if (slug.isBlank()) return
        val base = Store.base(this)
        Img.bitmap("$base/assets/romm/resources/system-art/$slug.jpg", base, Store.token(this)) { bmp ->
            if (bmp != null && !isFinishing) page.background = tint(bmp.getPixel(2, bmp.height / 2))
        }
    }

    private fun preview(g: Game) {
        bigName.text = g.name
        bigConsole.text = consoles[g.platformId].orEmpty()
        Img.load(big, g.coverUrl, Store.base(this), Store.token(this))
    }

    private fun clearPreview() {
        big.setImageDrawable(null)
        bigName.text = ""
        bigConsole.text = ""
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_BUTTON_X) {
            if (e.action == KeyEvent.ACTION_UP) askSearch()
            return true
        }
        return super.dispatchKeyEvent(e)
    }

    private fun loadConsoles() {
        val base = Store.base(this)
        val token = Store.token(this) ?: return
        io.execute {
            val list = try { Api.platforms(base, token) } catch (e: Exception) { return@execute }
            main.post {
                if (isFinishing) return@post
                consoles = list.associate { it.id to it.name }
                adapter.notifyDataSetChanged()
            }
        }
    }

    private fun askSearch() {
        val field = EditText(this).apply {
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (searchPid() == null) "Search all systems" else "Search ${intent.getStringExtra("name").orEmpty()}")
            .setView(field)
            .setPositiveButton("Search") { _, _ -> run(field.text.toString().trim()) }
            .setNegativeButton("Cancel") { _, _ -> if (heading.text.isEmpty()) finish() }
            .setOnCancelListener { if (heading.text.isEmpty()) finish() }
            .create()
        field.setOnEditorActionListener { _, _, _ ->
            run(field.text.toString().trim())
            dialog.dismiss()
            true
        }
        dialog.show()
        field.requestFocus()
    }

    private fun run(q: String) {
        if (q.isNotEmpty()) show("Search: $q", searchPid(), q) else if (heading.text.isEmpty()) finish()
    }

    /** Zoeken blijft binnen het systeem dat open staat; anders in alles. */
    private fun searchPid(): Int? = intent.getIntExtra("pid", -1).takeIf { it >= 0 }

    private fun show(name: String, pid: Int?, query: String) {
        clearPreview()
        sub.text = ""
        generation++
        local = null
        platformId = pid
        search = query
        heading.text = name
        empty.text = ""
        games.clear()
        total = 0
        fetched = 0
        loading = false
        adapter.notifyDataSetChanged()
        more()
    }

    private fun showLocal(name: String, list: () -> List<Game>) {
        generation++
        local = list
        clearPreview()
        heading.text = name
        games.clear()
        games.addAll(list())
        total = games.size
        empty.text = if (games.isEmpty()) "No favorites yet. Press Y on a game." else ""
        sub.text = "$total games"
        adapter.notifyDataSetChanged()
        focusFirst()
    }

    /** Haalt het volgende stuk games op. */
    private fun more() {
        if (loading || local != null || (fetched > 0 && fetched >= total)) return
        val base = Store.base(this)
        val token = Store.token(this) ?: return
        loading = true
        val g = generation
        val offset = fetched
        val pid = platformId
        val q = search
        io.execute {
            val page = try { Api.games(base, token, pid, null, offset, 60, q) } catch (e: Exception) { null }
            main.post {
                if (g != generation || isFinishing) return@post
                loading = false
                if (page == null) {
                    heading.text = "Can't reach the server"
                    return@post
                }
                total = page.total
                sub.text = "$total games"
                if (total == 0) empty.text = "No games found."
                fetched += page.items.size
                val shown = Hidden.games(this, page.items)
                val start = games.size
                games.addAll(shown)
                adapter.notifyItemRangeInserted(start, shown.size)
                if (start == 0) focusFirst()
                // Alles op deze bladzijde verborgen: meteen de volgende halen.
                if (shown.isEmpty() && page.items.isNotEmpty()) more()
            }
        }
    }

    private fun focusFirst() {
        grid.post { grid.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
    }

    private inner class Holder(val tile: Tile) : RecyclerView.ViewHolder(tile)

    private inner class Games : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = games.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val tile = Tile(parent.context, dp(104), dp(139), names = false)
            tile.layoutParams = RecyclerView.LayoutParams(dp(104), -2).apply { bottomMargin = dp(16) }
            return Holder(tile)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val g = games[position]
            holder.tile.bind(g)
            holder.tile.setOnClickListener { openGame(g) }
            holder.tile.favoriteOnY({ g }) { local?.let { showLocal(heading.text.toString(), it) } }
            if (position > games.size - 15) grid.post { more() }
        }
    }
}
