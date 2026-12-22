package nl.ourhaven.retrohaven.tv

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import nl.ourhaven.retrohaven.Api
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Local
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.dp
import java.util.concurrent.Executors

/** De gamelijst van een systeem, de favorieten of het zoekresultaat, over het hele scherm. */
class GridActivity : AppCompatActivity() {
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
    private val adapter = Games()
    /** Consolenamen per systeem, alleen nodig in zoekresultaten en favorieten. */
    private var consoles: Map<Int, String> = emptyMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(32), dp(24), dp(32), 0)
        }
        heading = label("", 22f, Tv.TEXT, true)
        page.addView(heading)
        page.addView(label("A = open    B = back    Y = favorite", 12f, Tv.MUTED).margins(t = 2, b = 8))
        empty = label("", 14f, Tv.MUTED)
        page.addView(empty)
        grid = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@GridActivity, 7)
            adapter = this@GridActivity.adapter
            clipToPadding = false
            clipChildren = false
            setPadding(dp(8), dp(8), dp(8), dp(24))
        }
        page.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        val back = Backdrop(this)
        back.addView(page, android.widget.FrameLayout.LayoutParams(-1, -1))
        setContentView(back)
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener { _, v ->
            (v as? Tile)?.game?.let { back.show(it) }
        }

        val pid = intent.getIntExtra("pid", -1)
        val name = intent.getStringExtra("name").orEmpty()
        if (pid < 0) loadConsoles()
        when {
            intent.getBooleanExtra("search", false) -> askSearch()
            intent.getBooleanExtra("favorites", false) -> showLocal("Favorites") { Hidden.games(this, Local.favorites(this)) }
            pid >= 0 -> show(name, pid, "")
            else -> show("All games", null, "")
        }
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
            .setTitle("Search all systems")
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
        if (q.isNotEmpty()) show("Search: $q", null, q) else if (heading.text.isEmpty()) finish()
    }

    private fun show(name: String, pid: Int?, query: String) {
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
        heading.text = name
        games.clear()
        games.addAll(list())
        total = games.size
        empty.text = if (games.isEmpty()) "No favorites yet. Press Y on a game." else ""
        adapter.notifyDataSetChanged()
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
                fetched += page.items.size
                val shown = Hidden.games(this, page.items)
                val start = games.size
                games.addAll(shown)
                adapter.notifyItemRangeInserted(start, shown.size)
                // Alles op deze bladzijde verborgen: meteen de volgende halen.
                if (shown.isEmpty() && page.items.isNotEmpty()) more()
            }
        }
    }

    private inner class Holder(val tile: Tile) : RecyclerView.ViewHolder(tile)

    private inner class Games : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = games.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val tile = Tile(parent.context, dp(108), dp(144))
            tile.layoutParams = RecyclerView.LayoutParams(dp(108), -2).apply { bottomMargin = dp(14) }
            return Holder(tile)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val g = games[position]
            holder.tile.bind(g, consoles[g.platformId].orEmpty())
            holder.tile.setOnClickListener { openGame(g) }
            holder.tile.favoriteOnY({ g }) { local?.let { showLocal(heading.text.toString(), it) } }
            if (position > games.size - 15) grid.post { more() }
        }
    }
}
