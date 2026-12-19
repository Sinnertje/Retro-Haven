package nl.ourhaven.retrohaven

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

class LibraryActivity : AppCompatActivity() {
    private enum class Mode { SYSTEMS, GAMES, FAVORITES, SEARCH }

    private val io = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    private lateinit var base: String
    private lateinit var token: String

    private lateinit var logo: ImageView
    private lateinit var title: TextView
    private lateinit var backBtn: TextView
    private lateinit var search: EditText
    private lateinit var statusRow: LinearLayout
    private lateinit var spinner: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var recentLabel: TextView
    private lateinit var recentList: RecyclerView
    private lateinit var recycler: RecyclerView
    private val tabViews = HashMap<Mode, TextView>()

    private var mode = Mode.SYSTEMS
    private val platforms = mutableListOf<Platform>()
    private val games = mutableListOf<Game>()
    private val recent = mutableListOf<Game>()
    private var favIds = HashSet<Int>()
    private var current: Platform? = null
    private var total = Int.MAX_VALUE
    private var loading = false
    private var query = ""
    private var generation = 0
    private var muteSearch = false

    private val platformAdapter = PlatformAdapter()
    private val gameAdapter = GameAdapter()
    private val recentAdapter = RecentAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val t = Store.token(this)
        if (t == null) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        token = t
        base = Store.base(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.BG)
        }

        // ---- bovenbalk ----
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(8), dp(6))
        }
        backBtn = TextView(this).apply {
            text = "‹"
            textSize = 32f
            setTextColor(C.TEXT)
            setPadding(dp(8), 0, dp(12), dp(4))
            visibility = View.GONE
            setOnClickListener { showSystems() }
        }
        logo = ImageView(this).apply {
            setImageResource(R.drawable.logo)
            roundClip(dp(9).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) }
        }
        title = TextView(this).apply {
            text = "Retro Haven"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(C.TEXT)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val logout = TextView(this).apply {
            text = "Uitloggen"
            textSize = 14f
            setTextColor(C.MUTED)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener {
                AlertDialog.Builder(this@LibraryActivity)
                    .setMessage("Uitloggen en de koppeling met RomM verwijderen van deze telefoon?")
                    .setPositiveButton("Uitloggen") { _, _ ->
                        Store.clear(this@LibraryActivity)
                        startActivity(Intent(this@LibraryActivity, LoginActivity::class.java))
                        finish()
                    }
                    .setNegativeButton("Annuleren", null)
                    .show()
            }
        }
        bar.addView(backBtn)
        bar.addView(logo)
        bar.addView(title)
        bar.addView(logout)

        // ---- zoekveld ----
        search = EditText(this).apply {
            hint = "Zoek een spel"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setTextColor(C.TEXT)
            setHintTextColor(Color.parseColor("#6B7076"))
            background = roundBg(C.CARD, dp(14).toFloat())
            setPadding(dp(16), dp(10), dp(16), dp(10))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(12), dp(4), dp(12), dp(8))
            }
        }
        search.addTextChangedListener(object : TextWatcher {
            private var pending: Runnable? = null
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (muteSearch) return
                pending?.let { main.removeCallbacks(it) }
                val r = Runnable {
                    val q = s?.toString()?.trim() ?: ""
                    if (q != query) {
                        query = q
                        if (mode == Mode.GAMES || mode == Mode.SEARCH) reloadGames()
                    }
                }
                pending = r
                main.postDelayed(r, 400)
            }
        })

        // ---- statusregel (laden, leeg, fout) ----
        spinner = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(C.ORANGE)
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(10) }
        }
        statusText = TextView(this).apply {
            textSize = 15f
            setTextColor(C.MUTED)
            gravity = Gravity.CENTER
        }
        statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(14), dp(16), dp(14))
            visibility = View.GONE
            addView(spinner)
            addView(statusText)
        }

        // ---- laatst gespeeld ----
        recentLabel = TextView(this).apply {
            text = "Verder spelen"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(C.TEXT)
            setPadding(dp(16), dp(6), dp(16), dp(6))
            visibility = View.GONE
        }
        recentList = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@LibraryActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = recentAdapter
            setPadding(dp(10), 0, dp(10), dp(4))
            clipToPadding = false
            visibility = View.GONE
        }

        // ---- hoofdlijst ----
        recycler = RecyclerView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            clipToPadding = false
            setPadding(dp(8), dp(4), dp(8), dp(12))
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    if (dy <= 0 || (mode != Mode.GAMES && mode != Mode.SEARCH)) return
                    val lm = rv.layoutManager as? GridLayoutManager ?: return
                    if (lm.findLastVisibleItemPosition() >= games.size - 12) loadMoreGames()
                }
            })
        }

        // ---- onderbalk met tabbladen ----
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0C0A18"))
        }
        fun tab(m: Mode, label: String, action: () -> Unit) {
            val tv = TextView(this).apply {
                text = label
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(14))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { action() }
            }
            tabViews[m] = tv
            tabs.addView(tv)
        }
        tab(Mode.SYSTEMS, "🎮  Systemen") { showSystems() }
        tab(Mode.FAVORITES, "★  Favorieten") { showFavorites() }
        tab(Mode.SEARCH, "🔍  Zoeken") { showSearch() }

        root.addView(bar)
        root.addView(search)
        root.addView(statusRow)
        root.addView(recentLabel)
        root.addView(recentList)
        root.addView(recycler)
        root.addView(tabs)
        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (mode != Mode.SYSTEMS) showSystems() else finish()
            }
        })

        refreshFavs()
        showSystems()
        loadPlatforms()
    }

    override fun onResume() {
        super.onResume()
        if (!::base.isInitialized) return
        refreshFavs()
        refreshRecent()
        if (mode == Mode.FAVORITES) showFavorites() else gameAdapter.notifyDataSetChanged()
    }

    // ---------- hulpjes ----------

    private fun refreshFavs() {
        favIds = Local.favorites(this).map { it.id }.toHashSet()
    }

    private fun refreshRecent() {
        recent.clear()
        recent.addAll(Local.recent(this))
        recentAdapter.notifyDataSetChanged()
        val show = mode == Mode.SYSTEMS && recent.isNotEmpty()
        recentLabel.visibility = if (show) View.VISIBLE else View.GONE
        recentList.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun showStatus(text: String?, spin: Boolean = false) {
        if (text == null) {
            statusRow.visibility = View.GONE
        } else {
            statusText.text = text
            spinner.visibility = if (spin) View.VISIBLE else View.GONE
            statusRow.visibility = View.VISIBLE
        }
    }

    private fun setSearchText(text: String) {
        muteSearch = true
        search.setText(text)
        muteSearch = false
    }

    private fun highlightTab(active: Mode) {
        for ((m, tv) in tabViews) {
            val on = m == active
            tv.setTextColor(if (on) C.ORANGE else C.MUTED)
            tv.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun setGamesView() {
        val cols = if (resources.displayMetrics.widthPixels > dp(700)) 5 else 3
        recycler.layoutManager = GridLayoutManager(this, cols)
        recycler.adapter = gameAdapter
    }

    private fun header(titleText: String, back: Boolean) {
        title.text = titleText
        backBtn.visibility = if (back) View.VISIBLE else View.GONE
        logo.visibility = if (back) View.GONE else View.VISIBLE
    }

    // ---------- systemen ----------

    private fun showSystems() {
        generation++
        mode = Mode.SYSTEMS
        current = null
        query = ""
        setSearchText("")
        search.visibility = View.GONE
        header("Retro Haven", false)
        highlightTab(Mode.SYSTEMS)
        recycler.layoutManager = GridLayoutManager(this, 2)
        recycler.adapter = platformAdapter
        refreshRecent()
        showStatus(if (platforms.isEmpty()) "Systemen laden..." else null, platforms.isEmpty())
    }

    private fun loadPlatforms() {
        io.execute {
            try {
                val list = Api.platforms(base, token)
                main.post {
                    platforms.clear()
                    platforms.addAll(list)
                    platformAdapter.notifyDataSetChanged()
                    if (mode == Mode.SYSTEMS) showStatus(if (list.isEmpty()) "🎮  Geen systemen gevonden." else null)
                }
            } catch (e: ApiException) {
                main.post { handleError(e) }
            } catch (e: Exception) {
                main.post { showStatus("Geen verbinding met de server: ${e.message}") }
            }
        }
    }

    private fun handleError(e: ApiException) {
        if (e.code == 401 || e.code == 403) {
            showStatus("De koppeling werkt niet meer (fout ${e.code}). Log uit en koppel opnieuw.")
        } else {
            showStatus("Fout van de server (${e.code}): ${e.message}")
        }
    }

    // ---------- favorieten en zoeken ----------

    private fun showFavorites() {
        generation++
        mode = Mode.FAVORITES
        current = null
        query = ""
        setSearchText("")
        search.visibility = View.GONE
        header("Favorieten", false)
        highlightTab(Mode.FAVORITES)
        refreshRecent()
        setGamesView()
        games.clear()
        games.addAll(Local.favorites(this))
        total = games.size
        gameAdapter.notifyDataSetChanged()
        showStatus(if (games.isEmpty()) "☆  Nog geen favorieten. Tik op de ster bij een game." else null)
    }

    private fun showSearch() {
        generation++
        mode = Mode.SEARCH
        current = null
        query = ""
        setSearchText("")
        search.visibility = View.VISIBLE
        header("Zoeken", false)
        highlightTab(Mode.SEARCH)
        refreshRecent()
        setGamesView()
        games.clear()
        gameAdapter.notifyDataSetChanged()
        showStatus("🔍  Typ minstens 2 letters om in alle systemen te zoeken.")
        search.requestFocus()
    }

    // ---------- games ----------

    private fun openPlatform(p: Platform) {
        mode = Mode.GAMES
        current = p
        query = ""
        setSearchText("")
        search.visibility = View.VISIBLE
        header(p.name, true)
        highlightTab(Mode.SYSTEMS)
        refreshRecent()
        setGamesView()
        reloadGames()
    }

    private fun canQuery(): Boolean =
        (mode == Mode.GAMES && current != null) || (mode == Mode.SEARCH && query.length >= 2)

    private fun reloadGames() {
        generation++
        games.clear()
        total = Int.MAX_VALUE
        loading = false
        gameAdapter.notifyDataSetChanged()
        if (!canQuery()) {
            showStatus(if (mode == Mode.SEARCH) "🔍  Typ minstens 2 letters om in alle systemen te zoeken." else null)
            return
        }
        showStatus("Games laden...", true)
        loadMoreGames()
    }

    private fun loadMoreGames() {
        if (loading || games.size >= total || !canQuery()) return
        loading = true
        val gen = generation
        val offset = games.size
        val q = query
        val pid = if (mode == Mode.GAMES) current?.id else null
        io.execute {
            try {
                val (items, tot) = Api.games(base, token, pid, offset, 60, q)
                main.post {
                    if (gen != generation) return@post
                    val start = games.size
                    games.addAll(items)
                    total = if (items.isEmpty()) games.size else tot
                    loading = false
                    gameAdapter.notifyItemRangeInserted(start, items.size)
                    showStatus(if (games.isEmpty()) "🎮  Geen games gevonden." else null)
                }
            } catch (e: ApiException) {
                main.post { if (gen == generation) { loading = false; handleError(e) } }
            } catch (e: Exception) {
                main.post { if (gen == generation) { loading = false; showStatus("Geen verbinding met de server: ${e.message}") } }
            }
        }
    }

    private fun play(g: Game) {
        Local.addRecent(this, g)
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("romId", g.id)
                .putExtra("name", g.name)
                .putExtra("cover", g.coverUrl)
        )
    }

    // ---------- gamekaartjes ----------

    private fun buildGameCard(cellWidth: Int, withStar: Boolean): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = RecyclerView.LayoutParams(cellWidth + dp(8), ViewGroup.LayoutParams.WRAP_CONTENT)
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        val frame = FrameLayout(this).apply {
            background = roundBg(C.CARD, dp(12).toFloat())
            roundClip(dp(12).toFloat())
            layoutParams = LinearLayout.LayoutParams(cellWidth, (cellWidth * 1.35f).toInt())
        }
        frame.addView(ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        })
        if (withStar) {
            frame.addView(TextView(this).apply {
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(C.YELLOW)
                background = roundBg(Color.argb(150, 0, 0, 0), dp(16).toFloat())
                layoutParams = FrameLayout.LayoutParams(dp(32), dp(32), Gravity.TOP or Gravity.END).apply {
                    setMargins(0, dp(6), dp(6), 0)
                }
            })
        }
        val name = TextView(this).apply {
            textSize = 12f
            setTextColor(C.TEXT)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(cellWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
            setPadding(dp(2), dp(6), 0, 0)
        }
        card.addView(frame)
        card.addView(name)
        return card
    }

    private fun bindGame(card: LinearLayout, g: Game, withStar: Boolean) {
        val frame = card.getChildAt(0) as FrameLayout
        val img = frame.getChildAt(0) as ImageView
        (card.getChildAt(1) as TextView).text = g.name
        Img.load(img, g.coverUrl, base, token)
        if (withStar && frame.childCount > 1) {
            val star = frame.getChildAt(1) as TextView
            star.text = if (favIds.contains(g.id)) "★" else "☆"
            star.setOnClickListener {
                val now = Local.toggleFavorite(this, g)
                if (now) favIds.add(g.id) else favIds.remove(g.id)
                star.text = if (now) "★" else "☆"
                if (mode == Mode.FAVORITES && !now) {
                    val i = games.indexOfFirst { it.id == g.id }
                    if (i >= 0) {
                        games.removeAt(i)
                        gameAdapter.notifyItemRemoved(i)
                        if (games.isEmpty()) showStatus("☆  Nog geen favorieten. Tik op de ster bij een game.")
                    }
                }
            }
        }
        card.setOnClickListener { play(g) }
    }

    // ---------- lijsten ----------

    private inner class PlatformAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = platforms.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val card = LinearLayout(this@LibraryActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
            }
            val icon = ImageView(this@LibraryActivity).apply {
                scaleType = ImageView.ScaleType.FIT_START
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(56)).apply { bottomMargin = dp(10) }
            }
            val name = TextView(this@LibraryActivity).apply {
                textSize = 17f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(C.TEXT)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            val count = TextView(this@LibraryActivity).apply {
                textSize = 13f
                setTextColor(C.MUTED)
            }
            card.addView(icon)
            card.addView(name)
            card.addView(count)
            return object : RecyclerView.ViewHolder(card) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            val p = platforms[pos]
            val card = h.itemView as LinearLayout
            val accent = accentFor(p.slug.ifBlank { p.name })
            card.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(blend(accent, C.CARD, 0.42f), C.CARD)
            ).apply { cornerRadius = dp(18).toFloat() }
            // RomM bewaart het logo van een systeem als <slug>.ico; ontbreekt het, dan blijft de plek leeg.
            val url = if (p.slug.isNotBlank()) "$base/assets/platforms/${p.slug}.ico" else null
            Img.load(card.getChildAt(0) as ImageView, url, base, token)
            (card.getChildAt(1) as TextView).text = p.name
            (card.getChildAt(2) as TextView).text = "${p.count} games"
            card.setOnClickListener { openPlatform(p) }
        }
    }

    private inner class GameAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = games.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val cols = (recycler.layoutManager as? GridLayoutManager)?.spanCount ?: 3
            val cellWidth = (resources.displayMetrics.widthPixels - dp(16)) / cols - dp(8)
            return object : RecyclerView.ViewHolder(buildGameCard(cellWidth, true)) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            bindGame(h.itemView as LinearLayout, games[pos], true)
        }
    }

    private inner class RecentAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = recent.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(buildGameCard(dp(92), false)) {}

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            bindGame(h.itemView as LinearLayout, recent[pos], false)
        }
    }
}
