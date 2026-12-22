package nl.ourhaven.retrohaven.tv

import android.content.Intent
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
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var game: Game
    private lateinit var optionRow: LinearLayout
    private var options: PlayOptions? = null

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
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(56), dp(40), dp(56), dp(40))
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = box(Tv.CARD)
        }
        Img.load(cover, game.coverUrl, base, token)
        root.addView(cover, LinearLayout.LayoutParams(dp(220), dp(296)).apply { marginEnd = dp(32) })

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label(game.name, 28f, Tv.TEXT, true).apply { maxLines = 2 })
        val meta = label("", 14f, Tv.STAR)
        col.addView(meta.margins(t = 6))
        val details = label("", 13f, Tv.ACCENT)
        col.addView(details.margins(t = 4))
        val summary = label("", 14f, Tv.MUTED).apply { maxLines = 4 }
        col.addView(summary.margins(t = 10, b = 18))

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val play = button("Play", true) { play(null) }.margins(r = 12)
        buttons.addView(play)
        buttons.addView(button("Start fresh") { play(null, fresh = true) }.margins(r = 12))
        buttons.addView(button("Load state") { states() }.margins(r = 12))
        val fav = button("") {}
        fun favText() { fav.text = if (Local.isFavorite(this, game.id)) "★ Favorite" else "☆ Favorite" }
        fav.setOnClickListener {
            Local.toggleFavorite(this, game)
            favText()
        }
        favText()
        buttons.addView(fav)
        col.addView(buttons)
        optionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(optionRow.margins(t = 12))
        val shots = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(shots.margins(t = 18))
        root.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        val back = Backdrop(this, sharp = true)
        back.addView(root, android.widget.FrameLayout.LayoutParams(-1, -1))
        setContentView(back)
        back.show(game)
        play.requestFocus()

        io.execute {
            val info = try { Api.gameInfo(base, token, game.id) } catch (e: Exception) { null } ?: return@execute
            main.post {
                meta.text = listOf(info.platform, info.year, info.genres, info.players).filter { it.isNotBlank() }.joinToString("  ·  ")
                summary.text = info.summary
                details.text = listOf(info.rating, info.developers, info.size).filter { it.isNotBlank() }.joinToString("  ·  ")
                for (url in info.screenshots.take(3)) {
                    val shot = ImageView(this).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        background = box(Tv.CARD)
                        outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                        clipToOutline = true
                    }
                    Img.load(shot, url, base, token)
                    shots.addView(shot, LinearLayout.LayoutParams(dp(144), dp(92)).apply { marginEnd = dp(10) })
                }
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
            val v = button("$text  ▾", false, action)
            v.textSize = 13f
            v.maxLines = 1
            v.maxWidth = dp(260)
            v.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            optionRow.addView(v.margins(r = 12))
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
