package nl.ourhaven.retrohaven.tv

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import nl.ourhaven.retrohaven.Api
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Img
import nl.ourhaven.retrohaven.Local
import nl.ourhaven.retrohaven.Play
import nl.ourhaven.retrohaven.PlayOptions
import nl.ourhaven.retrohaven.SaveItem
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.dp
import java.util.concurrent.Executors

/** Gamepagina: hoes, info, spelen, stand laden en favoriet. */
class DetailActivity : AppCompatActivity() {
    private val SOFT = Color.argb(200, 255, 255, 255)
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var game: Game
    private lateinit var optionRow: LinearLayout
    private var options: PlayOptions? = null
    private var preview: Preview? = null
    private var resumed = false

    override fun onResume() {
        super.onResume()
        resumed = true
        preview?.start()
    }

    /** Tijdens het spelen mag het filmpje geen geheugen kosten. */
    override fun onPause() {
        resumed = false
        preview?.stop()
        super.onPause()
    }

    private fun pill(v: android.widget.TextView) = v.apply {
        background = box(if (currentTextColor == Color.BLACK) Color.WHITE else Tv.BUTTON, 24)
        tvFocus(radius = 24)
    }

    private fun shade(c: Int, f: Float) = Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    private fun tint(color: Int) = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(shade(color, 0.75f), shade(color, 0.25f))
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = Game(
            intent.getIntExtra("romId", -1), intent.getStringExtra("name") ?: "",
            intent.getStringExtra("cover"), intent.getIntExtra("pid", -1)
        )
        val base = Store.base(this)
        val token = Store.token(this) ?: return finish()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(48), dp(48), dp(40), dp(24))
            background = tint(Color.rgb(60, 56, 90))
            clipToPadding = false
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = box(Tv.CARD, 10)
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            clipToOutline = true
            elevation = dp(10).toFloat()
        }
        Img.load(cover, game.coverUrl, base, token)
        left.addView(cover, LinearLayout.LayoutParams(dp(248), dp(350)))
        val details = label("", 12f, SOFT)
        left.addView(details.margins(t = 16))
        root.addView(left, LinearLayout.LayoutParams(dp(248), -1).apply { marginEnd = dp(42) })

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        col.addView(label(game.name, 32f, Tv.TEXT, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(chips.margins(t = 10))
        val summary = label("", 14f, Tv.TEXT).apply {
            maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        col.addView(summary.margins(t = 14, b = 16))

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
        }
        val play = pill(button("▶  Play", true) { play(null) }).apply {
            textSize = 17f
            setPadding(dp(46), dp(11), dp(46), dp(11))
        }
        buttons.addView(play.margins(r = 14))
        buttons.addView(pill(button("Start fresh") { play(null, fresh = true) }).margins(r = 10))
        buttons.addView(pill(button("Load state") { states() }).margins(r = 10))
        val fav = pill(button("") {})
        fun favText() { fav.text = if (Local.isFavorite(this, game.id)) "★ Favorite" else "☆ Favorite" }
        fav.setOnClickListener {
            Local.toggleFavorite(this, game)
            favText()
        }
        favText()
        buttons.addView(fav)
        col.addView(buttons)
        optionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
        }
        col.addView(optionRow.margins(t = 10))
        val shots = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(shots.margins(t = 16, w = -1))
        root.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        setContentView(root)
        play.requestFocus()

        io.execute {
            val info = try { Api.gameInfo(base, token, game.id) } catch (e: Exception) { null } ?: return@execute
            main.post {
                if (isFinishing) return@post
                for (text in listOf(info.platform, info.year, info.genres.substringBefore(","), info.players, info.rating.removeSuffix(" / 5"))) {
                    if (text.isBlank()) continue
                    val chip = label(text, 12f, Tv.TEXT, true).apply {
                        maxLines = 1
                        maxWidth = dp(190)
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        background = box(Color.argb(70, 0, 0, 0), 14)
                        setPadding(dp(11), dp(4), dp(11), dp(4))
                    }
                    chips.addView(chip.margins(r = 7))
                }
                summary.text = info.summary.replace(Regex("\\s+"), " ")
                details.text = listOf(info.developers, info.size).filter { it.isNotBlank() }.joinToString("  ·  ")
                if (info.coverLarge.isNotBlank()) Img.bitmap(info.coverLarge, base, token) { if (it != null) cover.setImageBitmap(it) }
                if (info.slug.isNotBlank()) {
                    root.background = tint(Tv.accentFor(info.slug))
                    Img.bitmap("$base/assets/romm/resources/system-art/${info.slug}.jpg", base, token) { bmp ->
                        if (bmp != null && !isFinishing) root.background = tint(bmp.getPixel(2, bmp.height / 2))
                    }
                }
                val slots = if (info.video.isNotBlank()) 2 else 3
                if (info.video.isNotBlank()) {
                    val frame = Preview(this@DetailActivity, info.video, base, token, info.screenshots.firstOrNull())
                    preview = frame
                    shots.addView(frame, LinearLayout.LayoutParams(0, dp(132), 1f).apply { marginEnd = dp(10) })
                    if (resumed) frame.start()
                }
                for (url in info.screenshots.drop(3 - slots).take(slots)) {
                    val shot = ImageView(this@DetailActivity).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        background = box(Tv.CARD)
                        outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                        clipToOutline = true
                    }
                    Img.load(shot, url, base, token)
                    shots.addView(shot, LinearLayout.LayoutParams(0, dp(132), 1f).apply { marginEnd = dp(10) })
                }
                // Lege vakken zodat een enkel plaatje niet over de hele breedte wordt uitgerekt.
                while (shots.childCount in 1..2) shots.addView(android.view.View(this@DetailActivity), LinearLayout.LayoutParams(0, 1, 1f).apply { marginEnd = dp(10) })
            }
        }
        io.execute {
            val o = Play.load(base, token, game.id)
            main.post {
                if (isFinishing) return@post
                options = o
                showOptions()
            }
        }
    }

    /** Knoppen voor emulator en BIOS, net als op de telefoon. */
    private fun showOptions(focus: Int = -1) {
        optionRow.removeAllViews()
        val o = options ?: return
        fun chip(text: String, action: () -> Unit) {
            val v = pill(button("$text  ▾", false, action))
            v.textSize = 13f
            v.maxLines = 1
            v.maxWidth = dp(260)
            v.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            optionRow.addView(v.margins(r = 10))
        }
        if (o.cores.size > 1) {
            val own = Play.core(this, game.id)?.takeIf { it in o.cores }
            val def = Play.systemCore(this, o.slug)?.takeIf { it in o.cores }
            chip("Emulator: ${own ?: def ?: "Auto"}") { pickCore(o) }
        }
        if (o.bios.isNotEmpty()) {
            val own = o.bios.firstOrNull { it.id == Play.bios(this, game.id) }
            val auto = Play.regionBios(o)
            chip("BIOS: ${own?.name ?: auto?.name?.let { "Auto ($it)" } ?: "Auto"}") { pickBios(o) }
        }
        if (focus >= 0) optionRow.getChildAt(focus)?.requestFocus()
    }

    private fun pickCore(o: PlayOptions) {
        val own = Play.core(this, game.id)?.takeIf { it in o.cores }
        val def = Play.systemCore(this, o.slug)?.takeIf { it in o.cores }
        val items = ArrayList<Pair<String, () -> Unit>>()
        items.add("This game: Auto" to { Play.setCore(this, game.id, null) })
        for (core in o.cores) items.add("This game: $core" to { Play.setCore(this, game.id, core) })
        for (core in o.cores) items.add("All ${o.slug} games: $core" to { Play.setSystemCore(this, o.slug, core) })
        items.add("All ${o.slug} games: no fixed emulator" to { Play.setSystemCore(this, o.slug, null) })
        val checked = if (own != null) 1 + o.cores.indexOf(own) else 0
        AlertDialog.Builder(this)
            .setTitle(if (def == null) "Emulator" else "Emulator (system: $def)")
            .setSingleChoiceItems(items.map { it.first }.toTypedArray(), checked) { d, i ->
                items[i].second()
                d.dismiss()
                showOptions(0)
            }
            .show()
    }

    private fun pickBios(o: PlayOptions) {
        val own = Play.bios(this, game.id)
        val names = listOf("Auto") + o.bios.map { it.name }
        AlertDialog.Builder(this)
            .setTitle("BIOS")
            .setSingleChoiceItems(names.toTypedArray(), o.bios.indexOfFirst { it.id == own } + 1) { d, i ->
                Play.setBios(this, game.id, if (i == 0) 0 else o.bios[i - 1].id)
                d.dismiss()
                showOptions(if (o.cores.size > 1) 1 else 0)
            }
            .show()
    }

    private fun play(state: SaveItem?, fresh: Boolean = false) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("romId", game.id).putExtra("name", game.name).putExtra("pid", game.platformId).putExtra("cover", game.coverUrl)
                .putExtra("stateUrl", state?.url).putExtra("stateCore", state?.emulator).putExtra("fresh", fresh)
        )
    }

    private fun states() {
        val base = Store.base(this)
        val token = Store.token(this) ?: return
        io.execute {
            val list = try {
                Api.saveItems(base, token, game.id).filter { it.kind == "state" && it.url != null }
            } catch (e: Exception) { null }
            main.post {
                if (isFinishing) return@post
                if (list.isNullOrEmpty()) {
                    Toast.makeText(this, if (list == null) "Can't reach the server" else "No saved states yet", Toast.LENGTH_SHORT).show()
                    return@post
                }
                AlertDialog.Builder(this)
                    .setTitle("Load state")
                    .setItems(list.map { "${it.date}   ${it.name}" }.toTypedArray()) { _, i -> play(list[i]) }
                    .show()
            }
        }
    }
}
