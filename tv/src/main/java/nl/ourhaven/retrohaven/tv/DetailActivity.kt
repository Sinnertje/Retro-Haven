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
import nl.ourhaven.retrohaven.SaveItem
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.dp
import java.util.concurrent.Executors

/** Gamepagina: hoes, info, spelen, stand laden en favoriet. */
class DetailActivity : AppCompatActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var game: Game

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
            setBackgroundColor(Tv.BG)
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
        val meta = label("", 14f, Tv.PINK)
        col.addView(meta.margins(t = 6))
        val summary = label("", 14f, Tv.MUTED).apply { maxLines = 6 }
        col.addView(summary.margins(t = 10, b = 18))

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val play = button("Play", true) { play(null) }.margins(r = 12)
        buttons.addView(play)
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
        root.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        setContentView(root)
        play.requestFocus()

        io.execute {
            val info = try { Api.gameInfo(base, token, game.id) } catch (e: Exception) { null } ?: return@execute
            main.post {
                meta.text = listOf(info.platform, info.year, info.genres, info.players).filter { it.isNotBlank() }.joinToString("  ·  ")
                summary.text = info.summary
            }
        }
    }

    private fun play(state: SaveItem?) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("romId", game.id).putExtra("name", game.name).putExtra("pid", game.platformId).putExtra("cover", game.coverUrl)
                .putExtra("stateUrl", state?.url).putExtra("stateCore", state?.emulator)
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
