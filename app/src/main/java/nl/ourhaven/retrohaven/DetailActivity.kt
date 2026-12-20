package nl.ourhaven.retrohaven

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

/** Gamepagina: hoes, titel, Play / Stand laden, favoriet en de info uit RomM. */
class DetailActivity : AppCompatActivity() {
    private val io = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var base: String
    private lateinit var token: String
    private lateinit var game: Game

    private lateinit var metaLine: TextView
    private lateinit var ratingLine: TextView
    private lateinit var playBtn: TextView
    private lateinit var titleView: TextView
    private lateinit var loadBtn: TextView
    private lateinit var heart: TextView
    private lateinit var details: LinearLayout
    private lateinit var loading: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        Themes.bars(this)
        val t = Store.token(this)
        val id = intent.getIntExtra("romId", -1)
        if (t == null || id < 0) {
            finish()
            return
        }
        token = t
        base = Store.base(this)
        game = Game(id, intent.getStringExtra("name") ?: "", intent.getStringExtra("cover"), intent.getIntExtra("pid", -1))

        val root = FrameLayout(this).apply { setBackgroundColor(C.BG) }

        // vaag, vergroot hoesje als achtergrond (vervaagd op Android 12 en hoger)
        val bg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = if (C.LIGHT) 0.22f else 0.35f
            if (Build.VERSION.SDK_INT >= 31) setRenderEffect(RenderEffect.createBlurEffect(60f, 60f, Shader.TileMode.CLAMP))
        }
        bg.coverEffects(false)
        Img.load(bg, game.coverUrl, base, token)
        root.addView(bg, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(28))
        }

        col.addView(TextView(this).apply {
            text = "‹"
            textSize = 34f
            setTextColor(C.TEXT)
            setPadding(dp(4), 0, dp(16), dp(4))
            setOnClickListener { finish() }
        })

        // ---- hoes + titel ----
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = roundBg(C.CARD, dp(14).toFloat())
            roundClip(dp(14).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(120), dp(162)).apply { marginEnd = dp(16) }
            transitionName = "cover"
        }
        cover.coverEffects()
        Img.load(cover, game.coverUrl, base, token)
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleView = TextView(this).apply {
            text = game.name
            heading(26f)
            setTextColor(C.TEXT)
        }
        titleCol.addView(titleView)
        metaLine = TextView(this).apply {
            textSize = 14f
            setTextColor(C.MUTED)
            setPadding(0, dp(6), 0, 0)
        }
        titleCol.addView(metaLine)
        ratingLine = TextView(this).apply {
            textSize = 15f
            setTextColor(C.YELLOW)
            setPadding(0, dp(6), 0, 0)
            visibility = View.GONE
        }
        titleCol.addView(ratingLine)
        head.addView(cover)
        head.addView(titleCol)
        col.addView(head)

        // ---- knoppen ----
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(18), 0, dp(14))
        }
        playBtn = TextView(this).apply {
            text = T.play()
            textSize = 16f
            setTypeface(C.BODY, Typeface.BOLD)
            setTextColor(C.PLAY_TEXT)
            gravity = Gravity.CENTER
            background = roundBg(C.PLAY_BG, dp(24).toFloat())
            setPadding(dp(20), 0, dp(20), 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply { marginEnd = dp(10) }
            setOnClickListener { start(false) }
        }
        loadBtn = TextView(this).apply {
            text = T.load()
            textSize = 14f
            setTypeface(C.BODY, Typeface.BOLD)
            setTextColor(C.TEXT)
            gravity = Gravity.CENTER
            background = roundBg(C.CHIP, dp(24).toFloat()).apply { setStroke(dp(1), C.OUTLINE) }
            setPadding(dp(16), 0, dp(16), 0)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply { marginEnd = dp(10) }
            setOnClickListener { start(true) }
        }
        heart = TextView(this).apply {
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(C.YELLOW)
            background = roundBg(C.CHIP, dp(24).toFloat()).apply { setStroke(dp(1), C.OUTLINE) }
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            setOnClickListener {
                Local.toggleFavorite(this@DetailActivity, game)
                updateHeart()
            }
        }
        buttons.addView(playBtn)
        buttons.addView(loadBtn)
        buttons.addView(heart)
        col.addView(buttons)
        updateHeart()

        // ---- info ----
        loading = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(C.ORANGE)
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { topMargin = dp(10) }
        }
        details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(loading)
        col.addView(details)

        root.addView(ScrollView(this).apply { addView(col) },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        // kleur uit het hoesje voor knoppen en titel (niet in de retro-thema's, die houden hun eigen kleuren)
        if (!C.PIXEL && !C.GB && !C.FANTASY) {
            Img.bitmap(game.coverUrl, base, token) { b ->
                if (b != null && !isFinishing) applyAccent(Img.accentOf(b, C.ORANGE))
            }
        }

        load()
    }

    override fun onResume() {
        super.onResume()
        if (::game.isInitialized && ::heart.isInitialized) updateHeart()
    }

    private fun applyAccent(acc: Int) {
        val lum = (0.299 * Color.red(acc) + 0.587 * Color.green(acc) + 0.114 * Color.blue(acc)) / 255.0
        playBtn.background = roundBg(acc, dp(24).toFloat())
        playBtn.setTextColor(if (lum > 0.6) Color.BLACK else Color.WHITE)
        loadBtn.background = roundBg(C.CHIP, dp(24).toFloat()).apply { setStroke(dp(2), acc) }
        heart.background = roundBg(C.CHIP, dp(24).toFloat()).apply { setStroke(dp(2), acc) }
        titleView.setTextColor(if (C.LIGHT) blend(acc, C.TEXT, 0.5f) else blend(acc, C.TEXT, 0.35f))
    }

    private fun updateHeart() {
        heart.text = if (Local.isFavorite(this, game.id)) T.starOn() else T.starOff()
    }

    private fun start(withSave: Boolean) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("romId", game.id)
                .putExtra("name", game.name)
                .putExtra("cover", game.coverUrl)
                .putExtra("pid", game.platformId)
                .putExtra("hasSave", withSave)
        )
    }

    private fun load() {
        io.execute {
            val info = try { Api.gameInfo(base, token, game.id) } catch (e: Exception) { null }
            val saves = try { Api.saveInfo(base, token, game.id) } catch (e: Exception) { null }
            if (saves != null) Local.setHasSave(this, game.id, saves.any)
            main.post {
                if (isFinishing) return@post
                loading.visibility = View.GONE
                if (saves != null && saves.any) loadBtn.visibility = View.VISIBLE
                if (info == null) {
                    details.addView(note("No extra information found in RomM."))
                    return@post
                }
                metaLine.text = listOf(info.platform, info.date.ifBlank { info.year }).filter { it.isNotBlank() }.joinToString("  ·  ")
                if (info.rating.isNotBlank()) {
                    ratingLine.text = info.rating
                    ratingLine.visibility = View.VISIBLE
                }
                if (info.screenshots.isNotEmpty()) {
                    val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    for (u in info.screenshots) {
                        strip.addView(ImageView(this).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            roundClip(dp(10).toFloat())
                            layoutParams = LinearLayout.LayoutParams(dp(220), dp(124)).apply { marginEnd = dp(8) }
                            Img.load(this, u, base, token)
                        })
                    }
                    details.addView(android.widget.HorizontalScrollView(this).apply {
                        isHorizontalScrollBarEnabled = false
                        setPadding(0, dp(4), 0, dp(14))
                        addView(strip)
                    })
                }
                if (info.summary.isNotBlank()) {
                    details.addView(TextView(this).apply {
                        text = info.summary
                        textSize = 14f
                        setTextColor(C.TEXT)
                        setLineSpacing(0f, 1.15f)
                        setPadding(0, dp(4), 0, dp(14))
                    })
                }
                addRow("PLAYERS", info.players)
                addRow("AGE RATING", info.ageRating)
                addRow("GENRES", info.genres)
                if (info.developers.isNotBlank() || info.publishers.isNotBlank()) {
                    addRow("DEVELOPER", info.developers)
                    addRow("PUBLISHER", info.publishers)
                } else {
                    addRow("COMPANIES", info.companies)
                }
                addRow("SIZE", info.size.takeIf { it != "0,0 MB" && it != "0.0 MB" } ?: "")
                addRow("PLAY TIME", Local.playTimeOf(this, game.id).let { if (it > 0) Local.formatTime(it) else "" })
                if (saves != null && saves.any) {
                    addRow("SAVED STATES", "${saves.saves} saves, ${saves.states} states")
                }
                if (details.childCount == 0) details.addView(note("No extra information found in RomM."))
            }
        }
    }

    private fun note(text: String) = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(C.MUTED)
    }

    private fun addRow(label: String, value: String) {
        if (value.isBlank()) return
        details.addView(TextView(this).apply {
            text = label
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(C.MUTED)
            letterSpacing = 0.08f
            setPadding(0, dp(10), 0, dp(6))
        })
        details.addView(TextView(this).apply {
            text = value
            textSize = 14f
            setTextColor(C.TEXT)
            background = roundBg(C.CHIP, dp(10).toFloat())
            setPadding(dp(12), dp(7), dp(12), dp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        })
    }
}
