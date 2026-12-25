package nl.ourhaven.retrohaven

import android.content.Intent
import android.widget.HorizontalScrollView
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.animation.OvershootInterpolator
import androidx.core.app.ActivityOptionsCompat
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
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

class LibraryActivity : AppCompatActivity() {
    private enum class Mode { SYSTEMS, GAMES, FAVORITES, SEARCH, COLLECTIONS }

    private val io = Executors.newFixedThreadPool(2)
    private val exportLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            Toast.makeText(this, "Making back-up...", Toast.LENGTH_SHORT).show()
            io.execute {
                val ok = Backup.export(this, uri)
                main.post { Toast.makeText(this, if (ok) "Back-up saved" else "Back-up failed", Toast.LENGTH_LONG).show() }
            }
        }
    }
    private val importLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            AlertDialog.Builder(this)
                .setMessage("Replace everything on this phone (favorites, status, play time, layouts, slots) with this back-up?")
                .setPositiveButton("Restore") { _, _ ->
                    Toast.makeText(this, "Restoring...", Toast.LENGTH_SHORT).show()
                    io.execute {
                        val ok = Backup.import(this, uri)
                        main.post {
                            if (ok) {
                                Toast.makeText(this, "Back-up restored", Toast.LENGTH_LONG).show()
                                Shortcuts.update(this)
                                ContinueWidget.refresh(this)
                                recreate()
                            } else {
                                Toast.makeText(this, "That isn't a Retro Haven back-up", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }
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
    private lateinit var topBar: LinearLayout
    private lateinit var rootBox: LinearLayout
    private lateinit var listFrame: FrameLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var gearBtn: TextView
    /** Het systemenscherm van Console Pictures: de plaat vult het hele scherm. */
    private var pictureHome = false
    private lateinit var headerBox: LinearLayout
    private lateinit var heroCard: FrameLayout
    private lateinit var heroList: RecyclerView
    private val heroItems = mutableListOf<Game>()
    private val heroAdapter = HeroAdapter()
    private var heroSig = ""
    private var heroGame: Game? = null
    private var headerCompact = false
    private var lastTab: Mode? = null
    private var lastShared: View? = null
    private lateinit var railRow: LinearLayout
    private lateinit var railHint: TextView
    private val railChips = ArrayList<TextView>()
    private lateinit var optionsRow: LinearLayout
    private lateinit var optionsScroll: android.widget.HorizontalScrollView
    private lateinit var sortChip: TextView
    private lateinit var filterChip: TextView
    private lateinit var viewChip: TextView
    private lateinit var recentList: RecyclerView
    private lateinit var recycler: RecyclerView
    private lateinit var letterBar: LinearLayout
    private val tabViews = HashMap<Mode, TextView>()
    private val tabIcons = HashMap<Mode, NavIcon>()
    private val tabPills = HashMap<Mode, View>()

    private val sortNames = arrayOf("Name A–Z", "Name Z–A", "Newest release", "Oldest release", "Recently added")
    private val sortKeys = arrayOf("name", "name", "first_release_date", "first_release_date", "created_at")
    private val sortDirs = arrayOf("asc", "desc", "desc", "asc", "desc")
    private val filterNames = arrayOf("All games", "Favorites only", "With saved state", "Playing", "Backlog", "Finished")
    private val viewNames = arrayOf("Grid (3)", "Grid (2)", "List")
    private val sortShort = arrayOf("A–Z", "Z–A", "Newest", "Oldest", "Added")
    private val filterShort = arrayOf("All", "Favorites", "Saved", "Playing", "Backlog", "Finished")
    private val viewShort = arrayOf("Grid 3", "Grid 2", "List")
    private var sortIdx = 0
    private var filterIdx = 0
    private var genre: String? = null
    private var years: IntRange? = null
    private lateinit var genreChip: TextView
    private lateinit var yearChip: TextView
    private var viewMode = 0
    private var railTab = 0
    private val newGames = mutableListOf<Game>()
    private var newLoadedAt = 0L
    private var newLoading = false
    private val suggestions = mutableListOf<Game>()
    private var suggestLoading = false
    private var suggestAt = 0L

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
    private val pageAdapter = PageAdapter()
    private val picturesAdapter = PicturesAdapter()
    private val windowStrip = EdgeStrip()
    /** Kleur van het laatst bekeken systeem; Favorites, Collections en Search nemen die over. */
    private var systemColor: Int? = null
    private var continueSystem: Int? = null
    private val systemNew = HashMap<Int, List<Game>>()
    private val systemPicks = HashMap<Int, List<Game>>()
    private val systemLoading = HashSet<Int>()
    private val contentStrip = EdgeStrip()
    /** Continue playing onder de plaat; de stijl (A of C) kies je bij Settings. */
    private val continuePage: ContinuePage by lazy {
        ContinuePage(
            this, base, token,
            sub = { g ->
                val t = Local.playTimeOf(this, g.id)
                listOfNotNull(platforms.firstOrNull { it.id == g.platformId }?.name, if (t > 0) Local.formatTime(t) + " played" else null).joinToString("  \u00B7  ")
            },
            open = { g, v -> play(g, v) },
            play = { g ->
                startActivity(
                    Intent(this, PlayerActivity::class.java)
                        .putExtra("romId", g.id).putExtra("name", g.name).putExtra("cover", g.coverUrl).putExtra("pid", g.platformId)
                )
            },
            menu = { g ->
                if (homeStyle() == 0) railTab = 0
                showRailMenu(g)
            },
            pickTab = { i ->
                railTab = i
                refreshRecent()
            }
        )
    }

    private fun homeStyle() = Local.getInt(this, "home_style", 0)

    /** Continue playing hoort bij het systeem van de plaat erboven. */
    private fun refreshContinue() {
        if (!C.PICTURES || mode != Mode.SYSTEMS) return
        val pid = continueSystem ?: shown.firstOrNull()?.id ?: return
        val style = homeStyle()
        val tab = if (style == 0) 0 else railTab
        var heading = "Continue playing"
        var hint = "Nothing here yet."
        val items: List<Game> = when (tab) {
            1 -> systemNew[pid] ?: emptyList<Game>().also { hint = "Loading..."; loadSystemGames(pid, true) }
            2 -> Local.playTimes(this).filter { it.first.platformId == pid }.sortedByDescending { it.second }
                .map { it.first }.take(14).also { hint = "Play a few games first." }
            3 -> systemPicks[pid] ?: emptyList<Game>().also { hint = "Loading..."; loadSystemGames(pid, false) }
            else -> Local.recentFor(this, pid).ifEmpty {
                // Nog niets gespeeld op dit systeem: een paar willekeurige games om te proberen.
                heading = "Try one of these"
                systemPicks[pid] ?: emptyList<Game>().also { hint = "Loading..."; loadSystemGames(pid, false) }
            }
        }
        continuePage.show(style, tab, items, hint, heading)
    }

    /** Haalt voor een systeem de nieuwste games op, of een willekeurig greepje. */
    private fun loadSystemGames(pid: Int, newest: Boolean) {
        val target = if (newest) systemNew else systemPicks
        val key = if (newest) -pid - 1 else pid
        if (!systemLoading.add(key)) return
        io.execute {
            var result: List<Game>? = null
            try {
                result = if (newest) {
                    Api.games(base, token, pid, null, 0, 14, "", false, "created_at", "desc").items
                } else {
                    val total = Api.games(base, token, pid, null, 0, 1, "").total
                    val off = if (total > 12) (0..(total - 12)).random() else 0
                    Api.games(base, token, pid, null, off, 12, "").items.shuffled()
                }
            } catch (e: Exception) {
                // bij de volgende veeg opnieuw
            }
            main.post {
                systemLoading.remove(key)
                val list = result ?: return@post
                target[pid] = list
                refreshContinue()
            }
        }
    }
    /** Zo vaak staat de rij systemen achter elkaar in de draaimolen. */
    private val LOOPS = 1000
    /** Laat het startscherm van Console Pictures per heel scherm verspringen: plaat of Continue playing. */
    private val homeSnap = PagerSnapHelper()
    /** De draaimolen met systemen in het thema Console Pictures. */
    private val pager by lazy {
        RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@LibraryActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = pageAdapter
            overScrollMode = View.OVER_SCROLL_NEVER
            PagerSnapHelper().attachToRecyclerView(this)
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) = updateHomeColor()
            })
        }
    }
    private val gameAdapter = GameAdapter()
    private val recentAdapter = RecentAdapter()
    private val collectionAdapter = CollectionAdapter()

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN && Splash.skip()) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        Updater.look = { Updater.Look(C.CARD, C.ORANGE, C.ON_CARD, C.ON_CARD_MUTED) }
        Themes.bars(this, C.BAR)

        val t = Store.token(this)
        if (t == null) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        token = t
        base = Store.base(this)
        sortIdx = Local.getInt(this, "sort", 0).coerceIn(0, sortNames.size - 1)
        viewMode = Local.getInt(this, "view", 0).coerceIn(0, 2)
        railTab = if (C.PICTURES || Local.recent(this).isNotEmpty()) 0 else 1

        val root = LinearLayout(this).apply {
            rootBox = this
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.BG)
        }

        // ---- bovenbalk ----
        topBar = LinearLayout(this).apply {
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
        topBar.addView(backBtn)
        topBar.addView(logo)
        topBar.addView(title)
        topBar.addView(dice)
        topBar.addView(logout)
        gearBtn = logout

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

        // ---- opties voor de lijst met games (sorteren, filteren, weergave) ----
        fun optChip(action: () -> Unit) = TextView(this).apply {
            textSize = 12.5f
            maxLines = 1
            setTextColor(C.TEXT)
            background = roundBg(C.CHIP, dp(16).toFloat())
            setPadding(dp(12), dp(6), dp(12), dp(6))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) }
            setOnClickListener { action() }
        }
        sortChip = optChip { showSortMenu() }
        filterChip = optChip { showFilterMenu() }
        viewChip = optChip { cycleView() }
        genreChip = optChip { showGenreMenu() }
        yearChip = optChip { showDecadeMenu() }
        optionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(2), dp(12), dp(8))
            addView(sortChip)
            addView(filterChip)
            addView(genreChip)
            addView(yearChip)
            addView(viewChip)
        }
        optionsScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            addView(optionsRow)
        }

        // ---- balk boven het systemenscherm: Continue / New / Most played ----
        railRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(6), dp(12), dp(6))
            visibility = View.GONE
        }
        for ((i, n) in listOf("Continue", "New", "Most played", "For you").withIndex()) {
            val chip = TextView(this).apply {
                text = n
                textSize = 13f
                setPadding(dp(14), dp(7), dp(14), dp(7))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) }
                setOnClickListener {
                    railTab = i
                    refreshRecent()
                }
            }
            railChips.add(chip)
            railRow.addView(chip)
        }
        railHint = TextView(this).apply {
            textSize = 13f
            setTextColor(C.MUTED)
            setPadding(dp(16), dp(2), dp(16), dp(10))
            visibility = View.GONE
        }
        recentList = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@LibraryActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = recentAdapter
            setPadding(dp(10), 0, dp(10), dp(4))
            clipToPadding = false
            visibility = View.GONE
        }

        // ---- Continue-carrousel (veeg zijwaarts door je laatste games) en de rij daaronder: samen de kop van het systemenscherm ----
        heroList = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@LibraryActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = heroAdapter
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            LinearSnapHelper().attachToRecyclerView(this)
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    scaleHeroCards()
                }
            })
            addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) {
                    scaleHeroCards()
                }

                override fun onChildViewDetachedFromWindow(view: View) {}
            })
        }
        heroCard = FrameLayout(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(4), 0, dp(10))
            }
            addView(heroList, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        headerBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(heroCard)
            addView(HorizontalScrollView(this@LibraryActivity).apply {
                isHorizontalScrollBarEnabled = false
                addView(railRow)
            })
            addView(railHint)
            addView(recentList)
        }

        // ---- hoofdlijst ----
        recycler = RecyclerView(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            clipToPadding = false
            setPadding(dp(8), dp(4), dp(8), dp(96))
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    updateHomeColor()
                    val off = rv.computeVerticalScrollOffset()
                    if (pictureHome) {
                        val a = (1f - off / dp(120).toFloat()).coerceIn(0f, 1f)
                        topBar.alpha = a
                        topBar.visibility = if (a == 0f) View.INVISIBLE else View.VISIBLE
                        return
                    }
                    if (!headerCompact && off > dp(140)) setHeaderCompact(true)
                    else if (headerCompact && off < dp(24)) setHeaderCompact(false)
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
                setMargins(0, dp(8), dp(2), dp(96))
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
        listFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(recycler)
            addView(letterBar)
        }

        // ---- onderbalk met tabbladen: getekend icoon boven het label, de actieve tab heeft een pil ----
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = roundBg(C.BAR, dp(30).toFloat()).apply { setStroke(dp(1), blend(C.TEXT, C.BAR, 0.14f)) }
            elevation = dp(12).toFloat()
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        tabBar = tabs
        fun tab(m: Mode, kind: Int, label: String, action: () -> Unit) {
            val icon = NavIcon(this, kind)
            tabIcons[m] = icon
            val pill = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(62), dp(32))
                addView(icon, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            }
            tabPills[m] = pill
            val tv = TextView(this).apply {
                text = label
                textSize = 11.5f
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, 0)
            }
            tabViews[m] = tv
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(0, dp(4), 0, dp(2))
                if (C.PICTURES) {
                    // Alleen tekst, net als het menu in de tv-app.
                    tv.textSize = 14f
                    tv.setShadowLayer(dp(4).toFloat(), 0f, 1f, Color.argb(150, 0, 0, 0))
                    tv.setPadding(0, dp(8), 0, dp(10))
                    addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                } else {
                    addView(pill)
                    addView(tv)
                }
                setOnClickListener { action() }
                pressScale(0.9f)
            }
            tabs.addView(col)
        }
        tab(Mode.SYSTEMS, 0, T.tabSystems()) { showSystems() }
        tab(Mode.FAVORITES, 1, T.tabFavorites()) { showFavorites() }
        tab(Mode.COLLECTIONS, 2, T.tabCollections()) { showCollections() }
        tab(Mode.SEARCH, 3, T.tabSearch()) { showSearch() }
        listFrame.addView(
            tabs,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                setMargins(dp(14), 0, dp(14), dp(10))
            }
        )

        root.addView(topBar)
        root.addView(search)
        root.addView(optionsScroll)
        root.addView(statusRow)
        root.addView(listFrame)
        // Hoogte van de titelbalk pas na het tekenen bekend: dan de plaat er achter schuiven.
        topBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> topBar.post { placeHome() } }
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
        if (savedInstanceState == null) {
            Splash.show(this)
            Updater.checkOnStart(this)
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::base.isInitialized) return
        starting = false
        lastShared?.transitionName = null
        lastShared = null
        refreshFavs()
        refreshRecent()
        refreshSaves()
        Achievements.check(this)
        if (mode == Mode.FAVORITES) showFavorites() else gameAdapter.notifyDataSetChanged()
        FavSync.sync(this) {
            if (!isFinishing) {
                refreshFavs()
                refreshRecent()
                refreshSaves()
                ContinueWidget.refresh(this)
                Shortcuts.update(this)
                if (mode == Mode.FAVORITES) showFavorites() else gameAdapter.notifyDataSetChanged()
            }
        }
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
        // Welk systeem staat er nu in beeld? Dat blijft staan nadat de lijst ververst is.
        val lm = pager.layoutManager as LinearLayoutManager
        val current = (lm.findViewByPosition(lm.findFirstVisibleItemPosition()) as? SystemPage)?.systemId
        pageAdapter.notifyDataSetChanged()
        // De draaimolen gaat rond: begin halverwege de lange rij, dan kun je beide kanten op.
        if (shown.size > 1) {
            val at = shown.indexOfFirst { it.id == current }.coerceAtLeast(0)
            lm.scrollToPositionWithOffset(shown.size * (LOOPS / 2) + at, 0)
        }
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
        val hidden = HashSet(hiddenIds)
        Sheet(this, "Hidden systems") {
            header("Switch on to hide a system")
            for (p in platforms) {
                toggle(null, p.name, hidden.contains(p.id)) { on ->
                    if (on) hidden.add(p.id) else hidden.remove(p.id)
                }
            }
        }.onClose {
            if (hidden != hiddenIds) {
                Local.setHiddenPlatforms(this, hidden)
                applyHidden()
            }
        }.show()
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
        Sheet(this, "Settings") {
            add(settingsCard())
            header("Look")
            item("🎨", "Theme", Themes.currentName(this@LibraryActivity), arrow = true) { showThemes() }
            item("🖼", "Game view", viewNames[viewMode], keepOpen = true) {
                viewMode = (viewMode + 1) % 3
                Local.setInt(this@LibraryActivity, "view", viewMode)
                updateOptions()
                if (mode == Mode.GAMES || mode == Mode.FAVORITES || mode == Mode.SEARCH) {
                    setGamesView()
                    gameAdapter.notifyDataSetChanged()
                }
            }
            if (C.PICTURES) {
                item("\uD83C\uDFAE", "Continue playing", if (homeStyle() == 0) "One big game" else "Carousel", keepOpen = true) {
                    Local.setInt(this@LibraryActivity, "home_style", 1 - homeStyle())
                    if (homeStyle() == 0) railTab = 0
                    refreshRecent()
                }
            }
            header("Library")
            item("🙈", "Hidden systems", if (hiddenIds.isEmpty()) "None hidden" else "${hiddenIds.size} hidden", arrow = true) { showHiddenSystems() }
            item("📊", "My stats", arrow = true) { startActivity(Intent(this@LibraryActivity, StatsActivity::class.java)) }
            header("Back-up")
            item("📤", "Export back-up", "Favorites, status, play time, layouts, slots") {
                val d = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                exportLauncher.launch("RetroHaven-backup-$d.zip")
            }
            item("📥", "Restore back-up") { importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
            header("App")
            item("⬇", "Check for updates", "Installed: build ${Updater.installedBuild(this@LibraryActivity)}") { Updater.check(this@LibraryActivity) }
            item("⎋", "Log out", danger = true) {
                AlertDialog.Builder(this@LibraryActivity)
                    .setMessage("Log out and remove the RomM pairing from this phone?")
                    .setPositiveButton("Log out") { _, _ ->
                        Store.clear(this@LibraryActivity)
                        startActivity(Intent(this@LibraryActivity, LoginActivity::class.java))
                        finish()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }.show()
    }

    /** Bovenaan de instellingen: logo, buildnummer en maker. */
    private fun settingsCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFF3A1F55.toInt(), 0xFF16324A.toInt()))
            .apply { cornerRadius = dp(18).toFloat() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }
        addView(android.widget.ImageView(context).apply { setImageResource(R.drawable.logo) },
            LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(12) })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = "Retro Haven"
                heading(17f)
                setTextColor(Color.WHITE)
            })
            addView(TextView(context).apply {
                text = "Build ${Updater.installedBuild(context)} \u00B7 Made by Chris Hermans"
                textSize = 12f
                setTextColor(0xFFDDD8EE.toInt())
            })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun showThemes() {
        Sheet(this, "Theme") {
            val names = Themes.names(this@LibraryActivity)
            val cur = Themes.currentIndex(this@LibraryActivity)
            for ((i, n) in names.withIndex()) {
                choice(n, i == cur) {
                    Themes.set(this@LibraryActivity, i)
                    recreate()
                }
            }
        }.show()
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
        val src: List<Game> = when (railTab) {
            0 -> Local.recent(this)
            1 -> newGames
            3 -> suggestions
            else -> Local.playTimes(this).map { it.first }.take(12)
        }
        recent.addAll(src.filter { !hiddenIds.contains(it.platformId) })
        recentAdapter.notifyDataSetChanged()
        val sys = mode == Mode.SYSTEMS
        railRow.visibility = if (sys) View.VISIBLE else View.GONE
        recentList.visibility = if (sys && recent.isNotEmpty()) View.VISIBLE else View.GONE
        for ((i, chip) in railChips.withIndex()) {
            val on = i == railTab
            chip.setTextColor(if (on) C.PLAY_TEXT else C.TEXT)
            chip.background = roundBg(if (on) C.PLAY_BG else C.CHIP, dp(16).toFloat())
        }
        val hint = when {
            !sys || recent.isNotEmpty() -> null
            railTab == 0 -> "Games you play show up here."
            railTab == 1 -> if (newLoading) "Loading..." else "Nothing new found."
            railTab == 3 -> if (suggestLoading) "Looking for games you might like..." else "Play a few games first, then suggestions show up here."
            else -> "Play a game for a while and it shows up here."
        }
        refreshHero()
        railHint.text = hint ?: ""
        railHint.visibility = if (hint != null) View.VISIBLE else View.GONE
        refreshContinue()
        if (sys && railTab == 1) ensureNew()
        if (sys && railTab == 3) ensureSuggestions()
    }

    /** Menu na lang drukken op een game in de rij Continue / New / Most played. */
    private fun showRailMenu(g: Game) {
        val fav = favIds.contains(g.id)
        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        when (railTab) {
            0 -> {
                labels.add("Remove from Continue")
                actions.add {
                    Local.removeRecent(this, g.id)
                    ContinueWidget.refresh(this)
                    Shortcuts.update(this)
                    refreshRecent()
                }
            }
            2 -> {
                labels.add("Reset play time")
                actions.add {
                    Local.resetPlayTime(this, g.id)
                    refreshRecent()
                }
            }
        }
        labels.add("Open game page")
        actions.add { play(g) }
        labels.add(if (fav) "Remove from favorites" else "Add to favorites")
        actions.add {
            val now = Local.toggleFavorite(this, g)
            if (now) favIds.add(g.id) else favIds.remove(g.id)
            Toast.makeText(this, if (now) "Added to favorites" else "Removed from favorites", Toast.LENGTH_SHORT).show()
        }
        Sheet(this, g.name) {
            for ((i, l) in labels.withIndex()) {
                val icon = when {
                    l.startsWith("Remove from Continue") -> "🗑"
                    l.startsWith("Reset") -> "↺"
                    l.startsWith("Open") -> "🎮"
                    l.startsWith("Remove from fav") -> "💔"
                    else -> "⭐"
                }
                item(icon, l) { actions[i]() }
            }
        }.show()
    }

    private fun refreshHero() {
        val items = Local.recent(this).filter { !hiddenIds.contains(it.platformId) }.take(6)
        heroGame = items.firstOrNull()
        if (items.isEmpty()) {
            heroCard.visibility = View.GONE
            heroItems.clear()
            heroSig = ""
            return
        }
        heroCard.visibility = View.VISIBLE
        val sig = items.joinToString(",") { "${it.id}:${Local.playTimeOf(this, it.id) / 60000}:${platforms.size}" }
        if (sig == heroSig) return
        heroSig = sig
        heroItems.clear()
        heroItems.addAll(items)
        heroAdapter.notifyDataSetChanged()
        heroList.scrollToPosition(0)
        heroList.post { scaleHeroCards() }
    }

    private fun heroItemWidth(): Int =
        minOf(resources.displayMetrics.widthPixels - dp(76), dp(420))

    /** Kaart in het midden groot en helder, de andere kleiner en vager. */
    private fun scaleHeroCards() {
        if (!::heroList.isInitialized) return
        val mid = heroList.width / 2f
        if (heroList.width == 0) return
        for (i in 0 until heroList.childCount) {
            val v = heroList.getChildAt(i)
            val dist = Math.abs((v.left + v.right) / 2f - mid) / (heroList.width / 2f)
            val t = dist.coerceIn(0f, 1f)
            v.scaleX = 1f - 0.1f * t
            v.scaleY = 1f - 0.1f * t
            v.alpha = 1f - 0.45f * t
        }
    }

    private inner class HeroHolder(
        view: View, val bg: ImageView, val cover: ImageView, val title: TextView, val sub: TextView, val play: TextView
    ) : RecyclerView.ViewHolder(view)

    private inner class HeroAdapter : RecyclerView.Adapter<HeroHolder>() {
        override fun getItemCount() = heroItems.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HeroHolder {
            val bgv = ImageView(this@LibraryActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                alpha = if (C.LIGHT) 0.35f else 0.55f
                if (Build.VERSION.SDK_INT >= 31) setRenderEffect(RenderEffect.createBlurEffect(40f, 40f, Shader.TileMode.CLAMP))
            }
            val scrim = View(this@LibraryActivity).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(
                        Color.argb(235, Color.red(C.BG), Color.green(C.BG), Color.blue(C.BG)),
                        Color.argb(90, Color.red(C.BG), Color.green(C.BG), Color.blue(C.BG))
                    )
                )
            }
            val cover = ImageView(this@LibraryActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                roundClip(dp(12).toFloat())
                coverEffects()
                layoutParams = LinearLayout.LayoutParams(dp(96), dp(130)).apply { marginEnd = dp(14) }
            }
            val title = TextView(this@LibraryActivity).apply {
                heading(19f)
                setTextColor(C.TEXT)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            }
            val sub = TextView(this@LibraryActivity).apply {
                textSize = 13f
                setTextColor(C.MUTED)
                setPadding(0, dp(4), 0, dp(10))
            }
            val label = TextView(this@LibraryActivity).apply {
                text = T.continueLabel()
                textSize = 12f
                setTypeface(C.BODY, Typeface.BOLD)
                setTextColor(C.ORANGE)
                letterSpacing = 0.06f
            }
            val play = TextView(this@LibraryActivity).apply {
                text = T.play()
                textSize = 15f
                setTypeface(C.BODY, Typeface.BOLD)
                setTextColor(C.PLAY_TEXT)
                gravity = Gravity.CENTER
                background = roundBg(C.PLAY_BG, dp(22).toFloat())
                setPadding(dp(22), 0, dp(22), 0)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42))
            }
            val text = LinearLayout(this@LibraryActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(label)
                addView(title)
                addView(sub)
                addView(play)
            }
            val row = LinearLayout(this@LibraryActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                addView(cover)
                addView(text)
            }
            val card = FrameLayout(this@LibraryActivity).apply {
                roundClip(dp(20).toFloat())
                background = roundBg(C.CARD, dp(20).toFloat())
                layoutParams = RecyclerView.LayoutParams(heroItemWidth(), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(6), dp(4), dp(6), dp(4))
                }
                addView(bgv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                addView(scrim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                pressScale(0.97f)
            }
            return HeroHolder(card, bgv, cover, title, sub, play)
        }

        override fun onBindViewHolder(h: HeroHolder, pos: Int) {
            val g = heroItems[pos]
            h.title.text = g.name
            val plat = platforms.firstOrNull { it.id == g.platformId }?.name
            val t = Local.playTimeOf(this@LibraryActivity, g.id)
            h.sub.text = listOfNotNull(plat, if (t > 0) Local.formatTime(t) + " played" else null).joinToString("  ·  ")
            h.sub.visibility = if (h.sub.text.isBlank()) View.GONE else View.VISIBLE
            Img.load(h.cover, g.coverUrl, base, token)
            Img.load(h.bg, g.coverUrl, base, token)
            h.itemView.setOnClickListener { play(g, h.cover) }
            h.play.setOnClickListener {
                startActivity(
                    Intent(this@LibraryActivity, PlayerActivity::class.java)
                        .putExtra("romId", g.id)
                        .putExtra("name", g.name)
                        .putExtra("cover", g.coverUrl)
                        .putExtra("pid", g.platformId)
                )
            }
        }
    }

    /** "For you": willekeurige games die je nog niet speelde, uit de systemen waar je het meest op speelt. */
    private fun ensureSuggestions() {
        if (suggestLoading) return
        if (suggestions.isNotEmpty() && System.currentTimeMillis() - suggestAt < 10 * 60 * 1000) return
        val played = Local.playTimes(this)
        val pids = (played.filter { it.first.platformId >= 0 }.groupBy { it.first.platformId }
            .mapValues { e -> e.value.sumOf { it.second } }.entries.sortedByDescending { it.value }.map { it.key } +
            (Local.recent(this) + Local.favorites(this)).map { it.platformId }.filter { it >= 0 })
            .distinct().filter { !hiddenIds.contains(it) }.take(2)
        if (pids.isEmpty()) return
        val playedIds = played.map { it.first.id }.toSet()
        suggestLoading = true
        io.execute {
            val out = ArrayList<Game>()
            try {
                for (pid in pids) {
                    val total = Api.games(base, token, pid, null, 0, 1, "").total
                    val off = if (total > 12) (0..(total - 12)).random() else 0
                    out.addAll(Api.games(base, token, pid, null, off, 12, "").items)
                }
            } catch (e: Exception) {
                // dan blijft de lijst leeg
            }
            main.post {
                suggestions.clear()
                suggestions.addAll(out.filter { !playedIds.contains(it.id) }.shuffled().take(14))
                suggestAt = System.currentTimeMillis()
                suggestLoading = false
                if (mode == Mode.SYSTEMS) refreshRecent()
            }
        }
    }

    /** Haalt de nieuwst toegevoegde games op (hoogstens elke 10 minuten opnieuw). */
    private fun ensureNew() {
        if (newLoading) return
        if (newGames.isNotEmpty() && System.currentTimeMillis() - newLoadedAt < 10 * 60 * 1000) return
        newLoading = true
        io.execute {
            try {
                val page = Api.games(base, token, null, null, 0, 30, "", false, "created_at", "desc")
                main.post {
                    newGames.clear()
                    newGames.addAll(page.items)
                    newLoadedAt = System.currentTimeMillis()
                    newLoading = false
                    if (mode == Mode.SYSTEMS) refreshRecent()
                }
            } catch (e: Exception) {
                main.post {
                    newLoading = false
                    if (mode == Mode.SYSTEMS) refreshRecent()
                }
            }
        }
    }

    // ---------- sorteren, filteren, weergave ----------

    private fun updateOptions() {
        sortChip.text = "Sort: ${sortShort[sortIdx]}"
        filterChip.text = "Show: ${filterShort[filterIdx]}"
        viewChip.text = "View: ${viewShort[viewMode]}"
        filterChip.visibility = if (currentCollection == null) View.VISIBLE else View.GONE
        genreChip.text = "Genre: ${genre ?: "All"}"
        yearChip.text = "Year: ${yearText()}"
        // genre en jaar vraagt de app aan de server, dus niet bij de filters die van de telefoon zelf komen
        val server = currentCollection == null && filterIdx == 0
        genreChip.visibility = if (server) View.VISIBLE else View.GONE
        yearChip.visibility = genreChip.visibility
        optionsScroll.visibility = if (mode == Mode.GAMES) View.VISIBLE else View.GONE
    }

    private fun showSortMenu() {
        Sheet(this, "Sort by") {
            for ((i, n) in sortNames.withIndex()) {
                choice(n, i == sortIdx) {
                    sortIdx = i
                    Local.setInt(this@LibraryActivity, "sort", i)
                    updateOptions()
                    reloadGames()
                }
            }
        }.show()
    }

    private fun showFilterMenu() {
        Sheet(this, "Show") {
            for ((i, n) in filterNames.withIndex()) {
                choice(n, i == filterIdx) {
                    filterIdx = i
                    updateOptions()
                    reloadGames()
                }
            }
        }.show()
    }

    private fun yearText(): String {
        val y = years ?: return "All"
        return if (y.first == y.last) "${y.first}" else if (y.first < 1980) "Before 1980" else "${y.first}s"
    }

    private fun showGenreMenu() {
        val p = current ?: return
        io.execute {
            val list = try { Api.genres(base, token, p.id) } catch (e: Exception) { null }
            main.post {
                if (current?.id != p.id || mode != Mode.GAMES) return@post
                if (list.isNullOrEmpty()) {
                    Toast.makeText(this, if (list == null) "Couldn't load the genres" else "No genres known for this system", Toast.LENGTH_SHORT).show()
                    return@post
                }
                Sheet(this, "Genre") {
                    choice("All", genre == null) { pickGenre(null) }
                    for (g in list) choice(g, g == genre) { pickGenre(g) }
                }.show()
            }
        }
    }

    private fun pickGenre(g: String?) {
        genre = g
        updateOptions()
        reloadGames()
    }

    /** Eerst een periode, dan eventueel één jaar. */
    private fun showDecadeMenu() {
        val now = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val periods = listOf(1950..1979) + (1980..now step 10).map { it..(it + 9) }
        Sheet(this, "Year") {
            choice("All", years == null) { pickYears(null) }
            for (r in periods) {
                val name = if (r.first < 1980) "Before 1980" else "${r.first}s"
                choice(name, years?.let { it.first >= r.first && it.last <= r.last } == true) {
                    if (r.first < 1980) pickYears(r) else main.postDelayed({ showYearMenu(r.first..minOf(r.last, now)) }, 250)
                }
            }
        }.show()
    }

    private fun showYearMenu(r: IntRange) {
        Sheet(this, "${r.first}s") {
            choice("All of the ${r.first}s", years == (r.first..(r.first + 9))) { pickYears(r.first..(r.first + 9)) }
            for (y in r) choice("$y", years == (y..y)) { pickYears(y..y) }
        }.show()
    }

    private fun pickYears(r: IntRange?) {
        years = r
        updateOptions()
        reloadGames()
    }

    private fun cycleView() {
        viewMode = (viewMode + 1) % 3
        Local.setInt(this, "view", viewMode)
        updateOptions()
        setGamesView()
        gameAdapter.notifyDataSetChanged()
    }

    /** Games voor het filter "Favorites only" of "With saved state". Dit komt van de telefoon zelf, niet van de server. */
    private fun localList(): List<Game> {
        val pool: List<Game> = if (filterIdx == 1) {
            Local.favorites(this)
        } else if (filterIdx >= 3) {
            Local.statusGames(this, filterIdx - 2)
        } else {
            val m = LinkedHashMap<Int, Game>()
            for (g in Local.playTimes(this).map { it.first } + Local.recent(this) + Local.favorites(this)) m.putIfAbsent(g.id, g)
            m.values.filter { saveIds.contains(it.id) }
        }
        val cur = current
        var l = pool.filter { cur == null || it.platformId == cur.id }
        if (query.isNotBlank()) l = l.filter { it.name.contains(query, true) }
        l = l.filter { !hiddenIds.contains(it.platformId) }
        return when (sortIdx) {
            0 -> l.sortedBy { it.name.lowercase() }
            1 -> l.sortedByDescending { it.name.lowercase() }
            else -> l
        }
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
        val pillColor = Color.argb(52, Color.red(C.ORANGE), Color.green(C.ORANGE), Color.blue(C.ORANGE))
        for ((m, tv) in tabViews) {
            val on = m == active
            tv.setTextColor(if (on) C.ORANGE else C.MUTED)
            tv.typeface = Typeface.create(C.BODY, if (on) Typeface.BOLD else Typeface.NORMAL)
            tabIcons[m]?.tint = if (on) C.ORANGE else C.MUTED
            tabPills[m]?.background = if (on) roundBg(pillColor, dp(16).toFloat()) else null
        }
        if (lastTab != active) {
            tabIcons[active]?.let {
                it.scaleX = 0.7f
                it.scaleY = 0.7f
                it.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(2.2f)).start()
            }
            lastTab = active
        }
        if (C.PICTURES) {
            for ((m, tv) in tabViews) {
                tv.setTextColor(Color.WHITE)
                tv.typeface = Typeface.DEFAULT_BOLD
                tv.background = if (m == active) underline() else null
            }
        }
        recycler.alpha = 0f
        recycler.animate().alpha(1f).setDuration(200).start()
    }

    private fun underline() = LayerDrawable(arrayOf(GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(2).toFloat() })).apply {
        setLayerGravity(0, Gravity.BOTTOM)
        setLayerHeight(0, dp(3))
    }

    /** In Console Pictures loopt de plaat van boven tot onder door; op de andere schermen is alles weer gewoon. */
    private fun setPictureHome(on: Boolean) {
        if (!C.PICTURES) return
        pictureHome = on
        topBar.alpha = 1f
        topBar.visibility = View.VISIBLE
        topBar.translationZ = if (on) dp(2).toFloat() else 0f
        gearBtn.setTextColor(if (on) Color.WHITE else C.MUTED)
        tabBar.elevation = 0f
        tabBar.background = if (on) null else GradientDrawable().apply { setColor(C.BG); cornerRadius = dp(20).toFloat() }
        search.background = roundBg(C.CARD, dp(14).toFloat())
        for (chip in listOf(sortChip, filterChip, genreChip, yearChip, viewChip)) chip.background = roundBg(C.CHIP, dp(16).toFloat())
        homeSnap.attachToRecyclerView(if (on) recycler else null)
        placeHome()
        if (on) updateHomeColor() else {
            rootBox.setBackgroundColor(C.BG)
            paintEdge(C.BG)
            window.navigationBarColor = C.BAR
        }
    }

    /**
     * Legt de titelbalk over de plaat heen. De negatieve marge staat bewust op de balk zelf: op de lijst
     * eronder schuift LinearLayout hem wel omhoog maar maakt hem niet hoger, en dan blijft onderaan een strook over.
     */
    private fun placeHome() {
        val lp = topBar.layoutParams as LinearLayout.LayoutParams
        val bottom = if (pictureHome) -topBar.height else 0
        if (lp.bottomMargin != bottom) {
            lp.bottomMargin = bottom
            topBar.layoutParams = lp
        }
    }

    /** Kleurt de rand onderaan (en Continue playing) mee met de plaat, ook halverwege een veeg. */
    private fun updateHomeColor() {
        if (!pictureHome) return
        val lm = pager.layoutManager as? LinearLayoutManager ?: return
        val first = lm.findFirstVisibleItemPosition()
        val a = lm.findViewByPosition(first) as? SystemPage ?: return
        val b = lm.findViewByPosition(first + 1) as? SystemPage
        val t = if (b == null || a.width == 0) 0f else (-a.left / a.width.toFloat()).coerceIn(0f, 1f)
        fun mix(from: Int, to: Int?) = if (to == null) from else blend(to, from, t)
        rootBox.setBackgroundColor(mix(a.color, b?.color))
        systemColor = blend((if (b != null && t > 0.5f) b else a).color, Color.BLACK, 0.7f)
        val dominant = if (b != null && t > 0.5f) b else a
        continuePage.edge = dominant.bottomSlice()
        val id = dominant.systemId
        if (id != null && id != continueSystem) {
            continueSystem = id
            // Niet meteen: dit kan tijdens het opbouwen van het scherm lopen.
            main.post { refreshContinue() }
        }
        // De strook bij de camera zit boven de inhoud en kleurt apart mee.
        // Elke plaat tekent zijn eigen stuk van de strook, op de plek waar hij nu staat.
        val parts = listOfNotNull(a, b).map { EdgeStrip.Part(it.topSlice(), it.topColor, it.left, it.width) }
        val content = findViewById<View>(android.R.id.content)
        window.setBackgroundDrawable(windowStrip)
        if (content.background !== contentStrip) content.background = contentStrip
        // Veeg je omhoog naar Continue playing, dan wordt de strook effen in de kleur van die pagina.
        val up = (recycler.computeVerticalScrollOffset() / dp(80).toFloat()).coerceIn(0f, 1f)
        val below = mix(a.color, b?.color)
        // Helemaal boven (Continue playing vult het scherm) is de overgang weg.
        val covered = if (recycler.height == 0) 0f else (recycler.computeVerticalScrollOffset() / recycler.height.toFloat()).coerceIn(0f, 1f)
        continuePage.edgeStrength = ((1f - covered) * 255).toInt()
        val flat = Color.argb((up * 255).toInt(), Color.red(below), Color.green(below), Color.blue(below))
        windowStrip.show(parts, flat)
        contentStrip.show(parts, flat)
        window.statusBarColor = blend(below, mix(a.topColor, b?.topColor), up)
        window.navigationBarColor = mix(a.bottomColor, b?.bottomColor)
    }

    /** Titelbalk kleiner maken als je omlaag scrolt, zodat er meer games in beeld zijn. */
    private fun setHeaderCompact(on: Boolean) {
        if (on == headerCompact) return
        headerCompact = on
        title.heading(if (on) 17f else 22f)
        topBar.setPadding(dp(12), dp(if (on) 4 else 10), dp(8), dp(if (on) 2 else 6))
        val sz = dp(if (on) 26 else 34)
        val lp = logo.layoutParams as LinearLayout.LayoutParams
        lp.width = sz
        lp.height = sz
        logo.layoutParams = lp
    }

    /** Aantal kolommen op basis van de breedte van het scherm (rechtop, liggend en uitgeklapt). */
    private fun colsFor(targetDp: Int, min: Int, max: Int): Int {
        val wDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        return (wDp / targetDp).toInt().coerceIn(min, max)
    }

    private fun systemsLayout(): GridLayoutManager {
        val cols = colsFor(170, 2, 6)
        return GridLayoutManager(this, cols).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int) = if (position == 0) cols else 1
            }
        }
    }

    private fun setGamesView() {
        recycler.setPadding(dp(8), dp(4), dp(28), dp(96))
        val cols = when (viewMode) {
            0 -> colsFor(118, 3, 8)
            1 -> colsFor(170, 2, 5)
            else -> colsFor(340, 1, 3)
        }
        recycler.layoutManager = GridLayoutManager(this, cols)
        recycler.adapter = gameAdapter
    }

    /** Bij draaien of uitklappen: kolommen opnieuw uitrekenen. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::recycler.isInitialized) return
        when (mode) {
            Mode.SYSTEMS -> recycler.layoutManager =
                if (C.PICTURES) LinearLayoutManager(this) else systemsLayout()
            Mode.COLLECTIONS -> recycler.layoutManager = GridLayoutManager(this, colsFor(170, 2, 6))
            else -> setGamesView()
        }
        val a = recycler.adapter
        recycler.adapter = null
        recycler.adapter = a
        heroSig = ""
        heroList.adapter = null
        heroList.adapter = heroAdapter
        refreshHero()
    }

    private fun header(titleText: String, back: Boolean) {
        setPictureHome(false)
        if (C.PICTURES) systemColor?.let { listColors(it) }
        title.text = titleText
        backBtn.visibility = if (back) View.VISIBLE else View.GONE
        logo.visibility = if (back) View.GONE else View.VISIBLE
        setHeaderCompact(false)
        updateOptions()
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
        applySystemsView()
        refreshRecent()
        showStatus(if (platforms.isEmpty()) "Loading systems..." else statusForSystems(), platforms.isEmpty())
    }

    /** Tegels, of in het thema Console Pictures de platen met daaronder Continue playing. */
    private fun applySystemsView() {
        if (C.PICTURES) {
            recycler.setPadding(0, 0, 0, 0)
            recycler.layoutManager = LinearLayoutManager(this)
            recycler.adapter = picturesAdapter
            setPictureHome(true)
        } else {
            recycler.setPadding(dp(8), dp(4), dp(8), dp(96))
            recycler.layoutManager = systemsLayout()
            recycler.adapter = platformAdapter
        }
    }

    private fun loadPlatforms() {
        io.execute {
            try {
                val list = Api.platforms(base, token, handheldsFirst = true)
                main.post {
                    platforms.clear()
                    platforms.addAll(list)
                    refreshShown()
                    refreshHero()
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
        recycler.setPadding(dp(8), dp(4), dp(8), dp(96))
        recycler.layoutManager = GridLayoutManager(this, colsFor(170, 2, 6))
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
        filterIdx = 0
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
        filterIdx = 0
        genre = null
        years = null
        query = ""
        setSearchText("")
        search.visibility = View.VISIBLE
        header(p.name, true)
        paintList(p)
        highlightTab(Mode.SYSTEMS)
        refreshRecent()
        setGamesView()
        reloadGames()
    }

    /** In Console Pictures krijgt de gamelijst de kleur van de plaat van dat systeem, net als op de tv. */
    private fun paintList(p: Platform) {
        if (!C.PICTURES || p.slug.isBlank()) return
        listColors(blend(accentFor(p.slug), Color.BLACK, 0.6f))
        Img.bitmap("$base/assets/romm/resources/system-art/phone/${p.slug}.jpg", base, token) { bmp ->
            if (bmp != null && !isFinishing && mode == Mode.GAMES && current?.id == p.id) {
                listColors(blend(bmp.getPixel(2, bmp.height / 2), Color.BLACK, 0.7f))
            }
        }
    }

    private fun listColors(color: Int) {
        rootBox.setBackgroundColor(color)
        paintEdge(color)
        window.navigationBarColor = color
        tabBar.background = GradientDrawable().apply { setColor(blend(color, Color.BLACK, 0.75f)); cornerRadius = dp(20).toFloat() }
        val soft = Color.argb(70, 0, 0, 0)
        search.background = roundBg(soft, dp(14).toFloat())
        for (chip in listOf(sortChip, filterChip, genreChip, yearChip, viewChip)) chip.background = roundBg(soft, dp(16).toFloat())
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
        if (mode == Mode.GAMES && filterIdx != 0 && currentCollection == null) {
            games.addAll(localList())
            total = games.size
            fetched = total
            gameAdapter.notifyDataSetChanged()
            showStatus(
                if (games.isNotEmpty()) null
                else if (filterIdx == 1) "☆  No favorites in this system yet."
                else if (filterIdx >= 3) "Nothing marked as ${filterShort[filterIdx].lowercase()} in this system yet. Set a status on a game page."
                else "💾  No games with a saved state here yet. Games you play with this app show up here."
            )
            return
        }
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
        val withChars = mode == Mode.GAMES && offset == 0 && q.isEmpty() && sortIdx == 0
        val hide = pid == null && hiddenIds.isNotEmpty()
        val gr = if (pid != null) genre else null
        val yr = if (pid != null) years else null
        io.execute {
            try {
                val page = Api.games(base, token, pid, cid, offset, 60, q, withChars, sortKeys[sortIdx], sortDirs[sortIdx], gr, yr?.first, yr?.last)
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
    private fun play(g: Game, from: View? = null) {
        val i = Intent(this, DetailActivity::class.java)
            .putExtra("romId", g.id)
            .putExtra("name", g.name)
            .putExtra("cover", g.coverUrl)
            .putExtra("pid", g.platformId)
        if (from != null && g.coverUrl != null) {
            from.transitionName = "cover"
            lastShared = from
            startActivity(i, ActivityOptionsCompat.makeSceneTransitionAnimation(this, from, "cover").toBundle())
        } else {
            startActivity(i)
        }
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
        card.pressScale(0.96f)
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
            star.setOnClickListener { toggleFav(g, star) }
        }
        card.setOnClickListener { play(g, img) }
    }

    private fun toggleFav(g: Game, star: TextView) {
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

    /** Eén rij voor de weergave "List": klein hoesje, naam, 💾-icoontje en ster. */
    private fun buildGameRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(C.CARD, dp(14).toFloat())
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
        }
        val frame = FrameLayout(this).apply {
            roundClip(dp(8).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(64)).apply { marginEnd = dp(12) }
        }
        frame.addView(ImageView(this).apply {
            coverEffects(false)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        })
        val name = TextView(this).apply {
            textSize = 15f
            setTextColor(C.ON_CARD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val badge = TextView(this).apply {
            text = "💾"
            textSize = 15f
            setPadding(dp(6), 0, dp(6), 0)
            visibility = View.GONE
        }
        val star = TextView(this).apply {
            textSize = 22f
            setTextColor(C.YELLOW)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(8), dp(4))
        }
        row.addView(frame)
        row.addView(name)
        row.addView(badge)
        row.addView(star)
        row.pressScale(0.98f)
        return row
    }

    private fun bindGameRow(row: LinearLayout, g: Game) {
        val img = (row.getChildAt(0) as FrameLayout).getChildAt(0) as ImageView
        Img.load(img, g.coverUrl, base, token)
        (row.getChildAt(1) as TextView).text = g.name
        (row.getChildAt(2) as TextView).visibility = if (saveIds.contains(g.id)) View.VISIBLE else View.GONE
        val star = row.getChildAt(3) as TextView
        star.text = if (favIds.contains(g.id)) T.starOn() else T.starOff()
        star.setOnClickListener { toggleFav(g, star) }
        row.setOnClickListener { play(g, img) }
    }

    // ---------- lijsten ----------

    private inner class PlatformAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = shown.size + 1
        override fun getItemViewType(position: Int) = if (position == 0) 1 else 0
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            if (viewType == 1) {
                (headerBox.parent as? ViewGroup)?.removeView(headerBox)
                headerBox.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                return object : RecyclerView.ViewHolder(headerBox) {}
            }
            val card = LinearLayout(this@LibraryActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(14))
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
            }
            val glow = View(this@LibraryActivity).apply {
                layoutParams = FrameLayout.LayoutParams(dp(110), dp(110), Gravity.CENTER)
            }
            val icon = ImageView(this@LibraryActivity).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
                layoutParams = FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER)
            }
            val badge = TextView(this@LibraryActivity).apply {
                textSize = 11f
                setTypeface(C.BODY, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = roundBg(Color.argb(120, 0, 0, 0), dp(10).toFloat())
                setPadding(dp(8), dp(2), dp(8), dp(2))
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
            }
            val top = FrameLayout(this@LibraryActivity).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96))
                addView(glow)
                addView(icon)
                addView(badge)
            }
            val name = TextView(this@LibraryActivity).apply {
                heading(16f)
                setTextColor(C.ON_CARD)
                minLines = 2
                maxLines = 2
                gravity = Gravity.CENTER
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(6), 0, 0)
            }
            card.addView(top)
            card.addView(name)
            card.tileEffects()
            card.pressScale(0.96f)
            return object : RecyclerView.ViewHolder(card) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            if (pos == 0) return
            val p = shown[pos - 1]
            val card = h.itemView as LinearLayout
            val accent = accentFor(p.slug.ifBlank { p.name })
            card.background = LayerDrawable(arrayOf<android.graphics.drawable.Drawable>(tileBg(accent, dp(18).toFloat()), DotsDrawable(resources.displayMetrics.density)))
            val top = card.getChildAt(0) as FrameLayout
            top.getChildAt(0).background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(55).toFloat()
                colors = intArrayOf(
                    Color.argb(150, Color.red(accent), Color.green(accent), Color.blue(accent)),
                    Color.argb(0, Color.red(accent), Color.green(accent), Color.blue(accent))
                )
            }
            // RomM bewaart het logo van een systeem als <slug>.ico; ontbreekt het, dan blijft de plek leeg.
            val url = if (p.slug.isNotBlank()) "$base/assets/platforms/${p.slug}.ico" else null
            Img.load(top.getChildAt(1) as ImageView, url, base, token)
            (top.getChildAt(2) as TextView).text = "${p.count}"
            (card.getChildAt(1) as TextView).text = p.name
            card.setOnClickListener { openPlatform(p) }
            card.setOnLongClickListener { confirmHide(p); true }
        }
    }

    /** Twee blokken onder elkaar: de platen (een scherm hoog) en de kop met Continue playing. */
    private inner class PicturesAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = 2
        override fun getItemViewType(position: Int) = position + 10
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val view: View = if (viewType == 10) pager else continuePage
            (view.parent as? ViewGroup)?.removeView(view)
            view.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            return object : RecyclerView.ViewHolder(view) {}
        }
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {}
    }

    private inner class PageAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        // Dezelfde systemen heel vaak achter elkaar: zo lijkt de draaimolen geen begin of eind te hebben.
        override fun getItemCount() = if (shown.size > 1) shown.size * LOOPS else shown.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(SystemPage(this@LibraryActivity)) {}
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            val at = pos % shown.size
            val p = shown[at]
            val page = h.itemView as SystemPage
            page.bind(p, at, shown.size, Local.recentFor(this@LibraryActivity, p.id).isNotEmpty(), base, token)
            page.onColor = { updateHomeColor() }
            page.setOnClickListener { openPlatform(p) }
            page.setOnLongClickListener { confirmHide(p); true }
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
        override fun getItemViewType(position: Int) = if (viewMode == 2) 1 else 0
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            if (viewType == 1) return object : RecyclerView.ViewHolder(buildGameRow()) {}
            val cols = (recycler.layoutManager as? GridLayoutManager)?.spanCount ?: 3
            val cellWidth = (resources.displayMetrics.widthPixels - dp(36)) / cols - dp(8)
            return object : RecyclerView.ViewHolder(buildGameCard(cellWidth, true)) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            if (h.itemViewType == 1) bindGameRow(h.itemView as LinearLayout, games[pos])
            else bindGame(h.itemView as LinearLayout, games[pos], true)
        }
    }

    private inner class RecentAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = recent.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(buildGameCard(dp(92), false)) {}

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            val g = recent[pos]
            bindGame(h.itemView as LinearLayout, g, false)
            h.itemView.setOnLongClickListener { showRailMenu(g); true }
        }
    }
}
