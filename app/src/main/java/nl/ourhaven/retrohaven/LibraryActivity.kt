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
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

class LibraryActivity : AppCompatActivity() {
    private enum class Mode { SYSTEMS, GAMES, FAVORITES, SEARCH, COLLECTIONS }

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
    private lateinit var letterBar: LinearLayout
    private val tabViews = HashMap<Mode, TextView>()

    private var mode = Mode.SYSTEMS
    private val platforms = mutableListOf<Platform>()
    private val shown = mutableListOf<Platform>()
    private var hiddenIds: Set<Int> = emptySet()
    private var fetched = 0
    private val games = mutableListOf<Game>()
    private val recent = mutableListOf<Game>()
    private var favIds = HashSet<Int>()
    private var current: Platform? = null
    private var currentCollection: GameCollection? = null
    private val collections = mutableListOf<GameCollection>()
    private var collectionsLoaded = false
    private var saveIds: Set<Int> = emptySet()
    private var chars: List<Pair<String, Int>> = emptyList()
    private var lastJump = -1
    private var starting = false
    private var total = Int.MAX_VALUE
    private var loading = false
    private var query = ""
    private var generation = 0
    private var muteSearch = false

    private val platformAdapter = PlatformAdapter()
    private val gameAdapter = GameAdapter()
    private val recentAdapter = RecentAdapter()
    private val collectionAdapter = CollectionAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        Themes.bars(this, C.BAR)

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
            setOnClickListener { goBack() }
        }
        logo = ImageView(this).apply {
            setImageResource(R.drawable.logo)
            roundClip(dp(9).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) }
        }
        title = TextView(this).apply {
            text = "Retro Haven"
            heading(22f)
            setTextColor(C.TEXT)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val dice = TextView(this).apply {
            text = T.dice()
            textSize = 22f
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener { surprise() }
        }
        val logout = TextView(this).apply {
            text = "⚙"
            textSize = 22f
            setTextColor(C.MUTED)
            setPadding(dp(10), dp(6), dp(12), dp(6))
            setOnClickListener { showSettings() }
        }
        bar.addView(backBtn)
        bar.addView(logo)
        bar.addView(title)
        bar.addView(dice)
        bar.addView(logout)

        // ---- zoekveld ----
        search = EditText(this).apply {
            hint = "Search for a game"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setTextColor(C.ON_CARD)
            setHintTextColor(C.ON_CARD_MUTED)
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
            text = T.continueLabel()
            heading(15f)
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
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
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

        // ---- letterbalk aan de rechterkant: tik of sleep om snel naar een letter te springen ----
        letterBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            background = roundBg(C.SCRIM, dp(11).toFloat())
            layoutParams = FrameLayout.LayoutParams(dp(24), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END).apply {
                setMargins(0, dp(8), dp(2), dp(8))
            }
            setOnTouchListener { v, e ->
                if (e.action == android.view.MotionEvent.ACTION_DOWN || e.action == android.view.MotionEvent.ACTION_MOVE) {
                    val n = chars.size
                    if (n > 0 && v.height > 0) {
                        val i = (e.y / v.height * n).toInt().coerceIn(0, n - 1)
                        if (i != lastJump) {
                            lastJump = i
                            jumpToPosition(chars[i].second)
                        }
                    }
                } else if (e.action == android.view.MotionEvent.ACTION_UP || e.action == android.view.MotionEvent.ACTION_CANCEL) {
                    lastJump = -1
                }
                true
            }
        }
        val listFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(recycler)
            addView(letterBar)
        }

        // ---- onderbalk met tabbladen ----
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(C.BAR)
        }
        fun tab(m: Mode, label: String, action: () -> Unit) {
            val tv = TextView(this).apply {
                text = label
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(14))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { action() }
            }
            tabViews[m] = tv
            tabs.addView(tv)
        }
        tab(Mode.SYSTEMS, T.tabSystems()) { showSystems() }
        tab(Mode.FAVORITES, T.tabFavorites()) { showFavorites() }
        tab(Mode.COLLECTIONS, T.tabCollections()) { showCollections() }
        tab(Mode.SEARCH, T.tabSearch()) { showSearch() }

        root.addView(bar)
        root.addView(search)
        root.addView(statusRow)
        root.addView(recentLabel)
        root.addView(recentList)
        root.addView(listFrame)
        root.addView(tabs)
        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goBack()
            }
        })

        hiddenIds = Local.hiddenPlatforms(this)
        refreshFavs()
        showSystems()
        loadPlatforms()
    }

    override fun onResume() {
        super.onResume()
        if (!::base.isInitialized) return
        starting = false
        refreshFavs()
        refreshRecent()
        refreshSaves()
        if (mode == Mode.FAVORITES) showFavorites() else gameAdapter.notifyDataSetChanged()
    }

    // ---------- hulpjes ----------

    private fun refreshFavs() {
        favIds = Local.favorites(this).map { it.id }.toHashSet()
        saveIds = Local.saveIds(this)
    }

    /** Vraagt van de laatst gespeelde games na of er een bewaarstand is, en ververst de 💾-icoontjes. */
    private fun refreshSaves() {
        val ids = Local.recent(this).map { it.id }.take(8)
        if (ids.isEmpty()) return
        io.execute {
            var changed = false
            for (id in ids) {
                try {
                    val has = Api.saveInfo(base, token, id).any
                    if (has != Local.hasSave(this, id)) {
                        Local.setHasSave(this, id, has)
                        changed = true
                    }
                } catch (e: Exception) {
                    break
                }
            }
            if (changed) main.post {
                saveIds = Local.saveIds(this)
                recentAdapter.notifyDataSetChanged()
                gameAdapter.notifyDataSetChanged()
            }
        }
    }

    private fun refreshShown() {
        hiddenIds = Local.hiddenPlatforms(this)
        shown.clear()
        shown.addAll(platforms.filter { !hiddenIds.contains(it.id) })
        platformAdapter.notifyDataSetChanged()
    }

    private fun statusForSystems(): String? = when {
        platforms.isEmpty() -> "🎮  No systems found."
        shown.isEmpty() -> "🙈  All systems are hidden. Show them again under ⚙ → Hidden systems."
        else -> null
    }

    private fun confirmHide(p: Platform) {
        AlertDialog.Builder(this)
            .setTitle("Hide ${p.name}?")
            .setMessage("It disappears from your systems list, search and Surprise me on this phone. Show it again under ⚙ → Hidden systems.")
            .setPositiveButton("Hide") { _, _ ->
                Local.setHiddenPlatforms(this, hiddenIds + p.id)
                applyHidden()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showHiddenSystems() {
        if (platforms.isEmpty()) {
            Toast.makeText(this, "Systems are still loading", Toast.LENGTH_SHORT).show()
            return
        }
        val names = platforms.map { it.name }.toTypedArray()
        val checked = BooleanArray(platforms.size) { hiddenIds.contains(platforms[it].id) }
        AlertDialog.Builder(this)
            .setTitle("Hidden systems (checked = hidden)")
            .setMultiChoiceItems(names, checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("Save") { _, _ ->
                val keep = hiddenIds - platforms.map { it.id }.toSet()
                val now = platforms.filterIndexed { i, _ -> checked[i] }.map { it.id }
                Local.setHiddenPlatforms(this, keep + now)
                applyHidden()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applyHidden() {
        refreshShown()
        refreshRecent()
        when (mode) {
            Mode.SYSTEMS -> showStatus(statusForSystems())
            Mode.FAVORITES -> showFavorites()
            else -> {}
        }
    }

    private fun showSettings() {
        AlertDialog.Builder(this)
            .setItems(arrayOf("🎨  Theme: ${Themes.currentName(this)}", "🙈  Hidden systems (${hiddenIds.size})", "Log out")) { _, which ->
                when (which) {
                    0 -> showThemes()
                    1 -> showHiddenSystems()
                    2 -> AlertDialog.Builder(this)
                        .setMessage("Log out and remove the RomM pairing from this phone?")
                        .setPositiveButton("Log out") { _, _ ->
                            Store.clear(this)
                            startActivity(Intent(this, LoginActivity::class.java))
                            finish()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
            .show()
    }

    private fun showThemes() {
        AlertDialog.Builder(this)
            .setTitle("Theme")
            .setSingleChoiceItems(Themes.names.toTypedArray(), Themes.currentIndex(this)) { d, which ->
                Themes.set(this, which)
                d.dismiss()
                recreate()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun goBack() {
        when {
            mode == Mode.GAMES && currentCollection != null -> showCollections()
            mode != Mode.SYSTEMS -> showSystems()
            else -> finish()
        }
    }

    private fun clearLetters() {
        chars = emptyList()
        lastJump = -1
        letterBar.removeAllViews()
        letterBar.visibility = View.GONE
    }

    private fun buildLetterBar() {
        letterBar.removeAllViews()
        if (chars.size < 3 || mode != Mode.GAMES) {
            letterBar.visibility = View.GONE
            return
        }
        for ((l, _) in chars) {
            letterBar.addView(TextView(this).apply {
                text = if (C.FANTASY) l.uppercase() else l
                textSize = 10f
                gravity = Gravity.CENTER
                if (C.FANTASY) setTypeface(Typeface.SERIF, Typeface.BOLD)
                setTextColor(C.ORANGE)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            })
        }
        letterBar.visibility = View.VISIBLE
    }

    /** Springt naar een plek in de lijst; laadt eerst meer games als die plek nog niet geladen is. */
    private fun jumpToPosition(pos: Int) {
        val lm = recycler.layoutManager as? GridLayoutManager ?: return
        if (pos < games.size) {
            lm.scrollToPositionWithOffset(pos, 0)
            return
        }
        if (loading || mode != Mode.GAMES) return
        loading = true
        val gen = generation
        val offset = fetched
        val tot0 = total
        val q = query
        val pid = current?.id
        val cid = currentCollection?.id
        showStatus("Jumping...", true)
        io.execute {
            try {
                val acc = ArrayList<Game>()
                var off = offset
                var tot = tot0
                while (off < pos + 30 && off < tot) {
                    val page = Api.games(base, token, pid, cid, off, 200, q)
                    if (page.items.isEmpty()) break
                    acc.addAll(page.items)
                    off += page.items.size
                    tot = page.total
                }
                main.post {
                    if (gen != generation) return@post
                    val start = games.size
                    games.addAll(acc)
                    fetched = games.size
                    total = if (acc.isEmpty()) games.size else tot
                    loading = false
                    gameAdapter.notifyItemRangeInserted(start, acc.size)
                    showStatus(null)
                    if (pos < games.size) lm.scrollToPositionWithOffset(pos, 0)
                }
            } catch (e: Exception) {
                main.post {
                    if (gen == generation) {
                        loading = false
                        showStatus("Jump failed: ${e.message}")
                    }
                }
            }
        }
    }

    private fun refreshRecent() {
        recent.clear()
        recent.addAll(Local.recent(this).filter { !hiddenIds.contains(it.platformId) })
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
            tv.typeface = Typeface.create(C.BODY, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun setGamesView() {
        recycler.setPadding(dp(8), dp(4), dp(28), dp(12))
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
        currentCollection = null
        clearLetters()
        query = ""
        setSearchText("")
        search.visibility = View.GONE
        header("Retro Haven", false)
        highlightTab(Mode.SYSTEMS)
        recycler.setPadding(dp(8), dp(4), dp(8), dp(12))
        recycler.layoutManager = GridLayoutManager(this, 2)
        recycler.adapter = platformAdapter
        refreshRecent()
        showStatus(if (platforms.isEmpty()) "Loading systems..." else statusForSystems(), platforms.isEmpty())
    }

    private fun loadPlatforms() {
        io.execute {
            try {
                val list = Api.platforms(base, token)
                main.post {
                    platforms.clear()
                    platforms.addAll(list)
                    refreshShown()
                    if (mode == Mode.SYSTEMS) showStatus(statusForSystems())
                }
            } catch (e: ApiException) {
                main.post { handleError(e) }
            } catch (e: Exception) {
                main.post { showStatus("Can't reach the server: ${e.message}") }
            }
        }
    }

    private fun handleError(e: ApiException) {
        if (e.code == 401 || e.code == 403) {
            showStatus("The pairing no longer works (error ${e.code}). Log out and pair again.")
        } else {
            showStatus("Server error (${e.code}): ${e.message}")
        }
    }

    // ---------- favorieten en zoeken ----------

    private fun showFavorites() {
        generation++
        mode = Mode.FAVORITES
        current = null
        currentCollection = null
        clearLetters()
        query = ""
        setSearchText("")
        search.visibility = View.GONE
        header(T.favorites(), false)
        highlightTab(Mode.FAVORITES)
        refreshRecent()
        setGamesView()
        games.clear()
        games.addAll(Local.favorites(this).filter { !hiddenIds.contains(it.platformId) })
        total = games.size
        gameAdapter.notifyDataSetChanged()
        showStatus(if (games.isEmpty()) T.noFavorites() else null)
    }

    private fun showSearch() {
        generation++
        mode = Mode.SEARCH
        current = null
        currentCollection = null
        clearLetters()
        query = ""
        setSearchText("")
        search.visibility = View.VISIBLE
        header(T.search(), false)
        highlightTab(Mode.SEARCH)
        refreshRecent()
        setGamesView()
        games.clear()
        gameAdapter.notifyDataSetChanged()
        showStatus("🔍  Type at least 2 letters to search all systems.")
        search.requestFocus()
    }

    // ---------- games ----------

    private fun showCollections() {
        generation++
        mode = Mode.COLLECTIONS
        current = null
        currentCollection = null
        clearLetters()
        query = ""
        setSearchText("")
        search.visibility = View.GONE
        header(T.collections(), false)
        highlightTab(Mode.COLLECTIONS)
        refreshRecent()
        recycler.setPadding(dp(8), dp(4), dp(8), dp(12))
        recycler.layoutManager = GridLayoutManager(this, 2)
        recycler.adapter = collectionAdapter
        if (collectionsLoaded) {
            collectionAdapter.notifyDataSetChanged()
            showStatus(if (collections.isEmpty()) "📚  No collections yet. Create them in RomM." else null)
            return
        }
        showStatus("Loading collections...", true)
        io.execute {
            try {
                val list = Api.collections(base, token)
                main.post {
                    collections.clear()
                    collections.addAll(list)
                    collectionsLoaded = true
                    collectionAdapter.notifyDataSetChanged()
                    if (mode == Mode.COLLECTIONS) showStatus(if (list.isEmpty()) "📚  No collections yet. Create them in RomM." else null)
                }
            } catch (e: ApiException) {
                main.post { handleError(e) }
            } catch (e: Exception) {
                main.post { showStatus("Can't reach the server: ${e.message}") }
            }
        }
    }

    private fun openCollection(c: GameCollection) {
        mode = Mode.GAMES
        current = null
        currentCollection = c
        query = ""
        setSearchText("")
        search.visibility = View.VISIBLE
        header(c.name, true)
        highlightTab(Mode.COLLECTIONS)
        refreshRecent()
        setGamesView()
        reloadGames()
    }

    private fun openPlatform(p: Platform) {
        mode = Mode.GAMES
        current = p
        currentCollection = null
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
        (mode == Mode.GAMES && (current != null || currentCollection != null)) || (mode == Mode.SEARCH && query.length >= 2)

    private fun reloadGames() {
        generation++
        games.clear()
        clearLetters()
        total = Int.MAX_VALUE
        fetched = 0
        loading = false
        gameAdapter.notifyDataSetChanged()
        if (!canQuery()) {
            showStatus(if (mode == Mode.SEARCH) "🔍  Type at least 2 letters to search all systems." else null)
            return
        }
        showStatus("Loading games...", true)
        loadMoreGames()
    }

    private fun loadMoreGames() {
        if (loading || fetched >= total || !canQuery()) return
        loading = true
        val gen = generation
        val offset = fetched
        val q = query
        val pid = if (mode == Mode.GAMES) current?.id else null
        val cid = if (mode == Mode.GAMES) currentCollection?.id else null
        val withChars = mode == Mode.GAMES && offset == 0 && q.isEmpty()
        val hide = pid == null && hiddenIds.isNotEmpty()
        io.execute {
            try {
                val page = Api.games(base, token, pid, cid, offset, 60, q, withChars)
                val raw = page.items
                val items = if (hide) raw.filter { !hiddenIds.contains(it.platformId) } else raw
                main.post {
                    if (gen != generation) return@post
                    val start = games.size
                    games.addAll(items)
                    fetched += raw.size
                    total = if (raw.isEmpty()) fetched else page.total
                    if (withChars && page.chars.isNotEmpty()) {
                        chars = page.chars.entries.sortedBy { it.value }.map { it.key to it.value }
                        buildLetterBar()
                    }
                    loading = false
                    gameAdapter.notifyItemRangeInserted(start, items.size)
                    if (hide && games.size < 24 && fetched < total) {
                        showStatus("Loading games...", true)
                        loadMoreGames()
                    } else {
                        showStatus(if (games.isEmpty()) "🎮  No games found." else null)
                    }
                }
            } catch (e: ApiException) {
                main.post { if (gen == generation) { loading = false; handleError(e) } }
            } catch (e: Exception) {
                main.post { if (gen == generation) { loading = false; showStatus("Can't reach the server: ${e.message}") } }
            }
        }
    }

    /** Opent de gamepagina (info, Play en Stand laden). */
    private fun play(g: Game) {
        startActivity(
            Intent(this, DetailActivity::class.java)
                .putExtra("romId", g.id)
                .putExtra("name", g.name)
                .putExtra("cover", g.coverUrl)
                .putExtra("pid", g.platformId)
        )
    }

    /** Kiest een willekeurige game uit het systeem, de collectie, de favorieten of de hele bibliotheek. */
    private fun surprise() {
        if (mode == Mode.FAVORITES) {
            val list = Local.favorites(this)
            if (list.isEmpty()) {
                Toast.makeText(this, "No favorites yet", Toast.LENGTH_SHORT).show()
                return
            }
            val ok = list.filter { !hiddenIds.contains(it.platformId) }
            if (ok.isEmpty()) {
                Toast.makeText(this, T.noFavorites(), Toast.LENGTH_SHORT).show()
                return
            }
            showSurprise(ok.random())
            return
        }
        val pid = if (mode == Mode.GAMES) current?.id else null
        val cid = if (mode == Mode.GAMES) currentCollection?.id else null
        Toast.makeText(this, "Picking one...", Toast.LENGTH_SHORT).show()
        io.execute {
            var g: Game? = null
            try {
                for (i in 0 until 10) {
                    val c = Api.randomGame(base, token, pid, cid) ?: break
                    if (!hiddenIds.contains(c.platformId)) { g = c; break }
                }
            } catch (e: Exception) {
                g = null
            }
            val found: Game? = g
            main.post {
                if (found == null) Toast.makeText(this, "No game found", Toast.LENGTH_SHORT).show()
                else showSurprise(found)
            }
        }
    }

    private fun showSurprise(g: Game) {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle(T.surpriseTitle())
            .setMessage(T.surpriseText(g.name))
            .setPositiveButton("Open") { _, _ -> play(g) }
            .setNeutralButton(T.another()) { _, _ -> surprise() }
            .setNegativeButton("Close", null)
            .show()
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
            coverEffects()
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        })
        if (withStar) {
            frame.addView(TextView(this).apply {
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(C.YELLOW)
                background = roundBg(C.SCRIM, dp(16).toFloat())
                layoutParams = FrameLayout.LayoutParams(dp(32), dp(32), Gravity.TOP or Gravity.END).apply {
                    setMargins(0, dp(6), dp(6), 0)
                }
            })
        }
        frame.addView(TextView(this).apply {
            text = "💾"
            textSize = 13f
            gravity = Gravity.CENTER
            visibility = View.GONE
            background = roundBg(C.SCRIM, dp(12).toFloat())
            layoutParams = FrameLayout.LayoutParams(dp(26), dp(26), Gravity.BOTTOM or Gravity.START).apply {
                setMargins(dp(6), 0, 0, dp(6))
            }
        })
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
        (frame.getChildAt(frame.childCount - 1) as TextView).visibility =
            if (saveIds.contains(g.id)) View.VISIBLE else View.GONE
        if (withStar && frame.childCount > 2) {
            val star = frame.getChildAt(1) as TextView
            star.text = if (favIds.contains(g.id)) T.starOn() else T.starOff()
            star.setOnClickListener {
                val now = Local.toggleFavorite(this, g)
                if (now) favIds.add(g.id) else favIds.remove(g.id)
                star.text = if (now) T.starOn() else T.starOff()
                if (mode == Mode.FAVORITES && !now) {
                    val i = games.indexOfFirst { it.id == g.id }
                    if (i >= 0) {
                        games.removeAt(i)
                        gameAdapter.notifyItemRemoved(i)
                        if (games.isEmpty()) showStatus(T.noFavorites())
                    }
                }
            }
        }
        card.setOnClickListener { play(g) }
            }

    // ---------- lijsten ----------

    private inner class PlatformAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = shown.size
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
                heading(17f)
                setTextColor(C.ON_CARD)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            val count = TextView(this@LibraryActivity).apply {
                textSize = 13f
                setTextColor(C.ON_CARD_MUTED)
            }
            card.addView(icon)
            card.addView(name)
            card.addView(count)
            card.tileEffects()
            return object : RecyclerView.ViewHolder(card) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            val p = shown[pos]
            val card = h.itemView as LinearLayout
            val accent = accentFor(p.slug.ifBlank { p.name })
            card.background = tileBg(accent, dp(18).toFloat())
            // RomM bewaart het logo van een systeem als <slug>.ico; ontbreekt het, dan blijft de plek leeg.
            val url = if (p.slug.isNotBlank()) "$base/assets/platforms/${p.slug}.ico" else null
            Img.load(card.getChildAt(0) as ImageView, url, base, token)
            (card.getChildAt(1) as TextView).text = p.name
            (card.getChildAt(2) as TextView).text = "${p.count} ${T.unit()}"
            card.setOnClickListener { openPlatform(p) }
            card.setOnLongClickListener { confirmHide(p); true }
        }
    }

    private inner class CollectionAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = collections.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val card = LinearLayout(this@LibraryActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
            }
            val cover = ImageView(this@LibraryActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = roundBg(C.CARD, dp(10).toFloat())
                roundClip(dp(10).toFloat())
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(56)).apply { bottomMargin = dp(10) }
            }
            val name = TextView(this@LibraryActivity).apply {
                heading(17f)
                setTextColor(C.ON_CARD)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            val count = TextView(this@LibraryActivity).apply {
                textSize = 13f
                setTextColor(C.ON_CARD_MUTED)
            }
            card.addView(cover)
            card.addView(name)
            card.addView(count)
            card.tileEffects()
            return object : RecyclerView.ViewHolder(card) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            val c = collections[pos]
            val card = h.itemView as LinearLayout
            card.background = tileBg(accentFor(c.name), dp(18).toFloat())
            Img.load(card.getChildAt(0) as ImageView, c.coverUrl, base, token)
            (card.getChildAt(1) as TextView).text = c.name
            (card.getChildAt(2) as TextView).text = "${c.count} ${T.unit()}"
            card.setOnClickListener { openCollection(c) }
        }
    }

    private inner class GameAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = games.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val cols = (recycler.layoutManager as? GridLayoutManager)?.spanCount ?: 3
            val cellWidth = (resources.displayMetrics.widthPixels - dp(36)) / cols - dp(8)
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
