package nl.ourhaven.retrohaven

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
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
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

class LibraryActivity : AppCompatActivity() {
    private val io = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    private lateinit var base: String
    private lateinit var token: String

    private lateinit var title: TextView
    private lateinit var backBtn: TextView
    private lateinit var search: EditText
    private lateinit var status: TextView
    private lateinit var recycler: RecyclerView

    private val platforms = mutableListOf<Platform>()
    private val games = mutableListOf<Game>()
    private var current: Platform? = null
    private var total = Int.MAX_VALUE
    private var loading = false
    private var query = ""
    private var generation = 0

    private val platformAdapter = PlatformAdapter()
    private val gameAdapter = GameAdapter()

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
            setBackgroundColor(Color.BLACK)
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(4))
        }
        backBtn = TextView(this).apply {
            text = "‹"
            textSize = 32f
            setTextColor(Color.WHITE)
            setPadding(dp(12), 0, dp(12), dp(4))
            visibility = View.GONE
            setOnClickListener { showPlatforms() }
        }
        title = TextView(this).apply {
            text = "Retro Haven"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(8), 0, 0, 0)
        }
        val logout = TextView(this).apply {
            text = "Uitloggen"
            textSize = 14f
            setTextColor(Color.parseColor("#9AA0A6"))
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
        bar.addView(title)
        bar.addView(logout)

        search = EditText(this).apply {
            hint = "Zoek een spel"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#6B7076"))
            setBackgroundColor(Color.parseColor("#14161A"))
            setPadding(dp(14), dp(10), dp(14), dp(10))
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
                pending?.let { main.removeCallbacks(it) }
                val r = Runnable {
                    val q = s?.toString()?.trim() ?: ""
                    if (q != query && current != null) {
                        query = q
                        reloadGames()
                    }
                }
                pending = r
                main.postDelayed(r, 400)
            }
        })

        status = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#9AA0A6"))
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
            visibility = View.GONE
        }

        recycler = RecyclerView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            clipToPadding = false
            setPadding(dp(8), dp(4), dp(8), dp(16))
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    if (current == null || dy <= 0) return
                    val lm = rv.layoutManager as GridLayoutManager
                    if (lm.findLastVisibleItemPosition() >= games.size - 12) loadMoreGames()
                }
            })
        }

        root.addView(bar)
        root.addView(search)
        root.addView(status)
        root.addView(recycler)
        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (current != null) showPlatforms() else finish()
            }
        })

        showPlatforms()
        loadPlatforms()
    }

    private fun showStatus(text: String?) {
        if (text == null) {
            status.visibility = View.GONE
        } else {
            status.text = text
            status.visibility = View.VISIBLE
        }
    }

    // ---------- systemen ----------

    private fun showPlatforms() {
        generation++
        current = null
        query = ""
        search.setText("")
        search.visibility = View.GONE
        backBtn.visibility = View.GONE
        title.text = "Retro Haven"
        recycler.layoutManager = GridLayoutManager(this, 2)
        recycler.adapter = platformAdapter
        showStatus(if (platforms.isEmpty()) "Systemen laden..." else null)
    }

    private fun loadPlatforms() {
        io.execute {
            try {
                val list = Api.platforms(base, token)
                main.post {
                    platforms.clear()
                    platforms.addAll(list)
                    platformAdapter.notifyDataSetChanged()
                    if (current == null) showStatus(if (list.isEmpty()) "Geen systemen gevonden." else null)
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

    // ---------- games ----------

    private fun openPlatform(p: Platform) {
        current = p
        query = ""
        search.setText("")
        search.visibility = View.VISIBLE
        backBtn.visibility = View.VISIBLE
        title.text = p.name
        val cols = if (resources.displayMetrics.widthPixels > dp(700)) 5 else 3
        recycler.layoutManager = GridLayoutManager(this, cols)
        recycler.adapter = gameAdapter
        reloadGames()
    }

    private fun reloadGames() {
        generation++
        games.clear()
        total = Int.MAX_VALUE
        loading = false
        gameAdapter.notifyDataSetChanged()
        showStatus("Games laden...")
        loadMoreGames()
    }

    private fun loadMoreGames() {
        val p = current ?: return
        if (loading || games.size >= total) return
        loading = true
        val gen = generation
        val offset = games.size
        val q = query
        io.execute {
            try {
                val (items, tot) = Api.games(base, token, p.id, offset, 60, q)
                main.post {
                    if (gen != generation) return@post
                    val start = games.size
                    games.addAll(items)
                    total = if (items.isEmpty()) games.size else tot
                    loading = false
                    gameAdapter.notifyItemRangeInserted(start, items.size)
                    showStatus(if (games.isEmpty()) "Geen games gevonden." else null)
                }
            } catch (e: ApiException) {
                main.post { if (gen == generation) { loading = false; handleError(e) } }
            } catch (e: Exception) {
                main.post { if (gen == generation) { loading = false; showStatus("Geen verbinding met de server: ${e.message}") } }
            }
        }
    }

    private fun play(g: Game) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("romId", g.id)
                .putExtra("name", g.name)
        )
    }

    // ---------- lijsten ----------

    private inner class PlatformAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = platforms.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val card = LinearLayout(this@LibraryActivity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#14161A"))
                setPadding(dp(16), dp(18), dp(16), dp(18))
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
                setTextColor(Color.WHITE)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            val count = TextView(this@LibraryActivity).apply {
                textSize = 13f
                setTextColor(Color.parseColor("#9AA0A6"))
            }
            card.addView(icon)
            card.addView(name)
            card.addView(count)
            return object : RecyclerView.ViewHolder(card) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            val p = platforms[pos]
            val card = h.itemView as LinearLayout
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
            val cols = (recycler.layoutManager as GridLayoutManager).spanCount
            val cellWidth = (resources.displayMetrics.widthPixels - dp(16)) / cols - dp(8)

            val card = LinearLayout(this@LibraryActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = RecyclerView.LayoutParams(cellWidth + dp(8), ViewGroup.LayoutParams.WRAP_CONTENT)
                setPadding(dp(4), dp(4), dp(4), dp(8))
            }
            val frame = FrameLayout(this@LibraryActivity).apply {
                setBackgroundColor(Color.parseColor("#14161A"))
                layoutParams = LinearLayout.LayoutParams(cellWidth, (cellWidth * 1.35f).toInt())
            }
            val img = ImageView(this@LibraryActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            frame.addView(img)
            val name = TextView(this@LibraryActivity).apply {
                textSize = 12f
                setTextColor(Color.WHITE)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(cellWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
                setPadding(0, dp(4), 0, 0)
            }
            card.addView(frame)
            card.addView(name)
            return object : RecyclerView.ViewHolder(card) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            val g = games[pos]
            val card = h.itemView as LinearLayout
            val img = (card.getChildAt(0) as FrameLayout).getChildAt(0) as ImageView
            (card.getChildAt(1) as TextView).text = g.name
            Img.load(img, g.coverUrl, base, token)
            card.setOnClickListener { play(g) }
        }
    }
}
