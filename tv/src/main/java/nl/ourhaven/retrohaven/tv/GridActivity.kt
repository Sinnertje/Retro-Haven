package nl.ourhaven.retrohaven.tv

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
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

/** Menu links, games in een raster rechts. */
class GridActivity : AppCompatActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val games = ArrayList<Game>()
    private var total = 0
    private var platformId: Int? = null
    private var search = ""
    private var local: (() -> List<Game>)? = null
    private var loading = false
    private var generation = 0
    private lateinit var heading: android.widget.TextView
    private lateinit var grid: RecyclerView
    private lateinit var menu: LinearLayout
    private val adapter = Games()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(16), dp(24))
        }
        root.addView(ScrollView(this).apply {
            setBackgroundColor((Tv.PANEL and 0x00FFFFFF) or (0xD8 shl 24))
            isFocusable = false
            addView(menu)
        }, LinearLayout.LayoutParams(dp(220), -1))
        val right = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), 0)
        }
        heading = label("", 22f, Tv.TEXT, true)
        right.addView(heading)
        right.addView(label("A = open    B = back    Y = favorite", 12f, Tv.MUTED).margins(t = 2, b = 8))
        grid = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@GridActivity, 5)
            adapter = this@GridActivity.adapter
            clipToPadding = false
            clipChildren = false
            setPadding(dp(8), dp(8), dp(8), dp(24))
        }
        right.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(right, LinearLayout.LayoutParams(0, -1, 1f))
        val back = Backdrop(this)
        back.addView(root, android.widget.FrameLayout.LayoutParams(-1, -1))
        setContentView(back)
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener { _, v ->
            (v as? Tile)?.game?.let { back.show(it) }
        }

        item("Continue playing") { showLocal("Continue playing") { Local.recent(this) } }
        item("Favorites") { showLocal("Favorites") { Local.favorites(this) } }
        val searchItem = item("Search") { askSearch() }

        val wanted = intent.getIntExtra("pid", -1)
        val base = Store.base(this)
        val token = Store.token(this) ?: return finish()
        io.execute {
            val list = try { Api.platforms(base, token) } catch (e: Exception) { emptyList() }
            main.post {
                if (isFinishing) return@post
                for (p in list) {
                    val v = item(p.name) { show(p.name, p.id, "") }
                    if (p.id == wanted) {
                        v.requestFocus()
                        show(p.name, p.id, "")
                    }
                }
            }
        }
        if (intent.getBooleanExtra("search", false)) {
            searchItem.requestFocus()
            askSearch()
        } else if (wanted < 0) {
            show("All games", null, "")
        }
    }

    private fun item(text: String, action: () -> Unit): android.view.View {
        val v = label(text, 15f).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            tvFocus(1.03f)
            setOnClickListener { action() }
        }.margins(b = 2, w = ViewGroup.LayoutParams.MATCH_PARENT)
        menu.addView(v)
        return v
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
            .setNegativeButton("Cancel", null)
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
        if (q.isNotEmpty()) show("Search: $q", null, q)
    }

    private fun show(name: String, pid: Int?, query: String) {
        generation++
        local = null
        platformId = pid
        search = query
        heading.text = name
        games.clear()
        total = 0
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
        adapter.notifyDataSetChanged()
    }

    /** Haalt het volgende stuk games op. */
    private fun more() {
        if (loading || local != null || (games.isNotEmpty() && games.size >= total)) return
        val base = Store.base(this)
        val token = Store.token(this) ?: return
        loading = true
        val g = generation
        val offset = games.size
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
                games.addAll(page.items)
                adapter.notifyItemRangeInserted(offset, page.items.size)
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
            holder.tile.bind(g)
            holder.tile.setOnClickListener { openGame(g) }
            holder.tile.favoriteOnY({ g }) { local?.let { showLocal(heading.text.toString(), it) } }
            if (position > games.size - 15) grid.post { more() }
        }
    }
}
