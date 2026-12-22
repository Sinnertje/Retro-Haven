package nl.ourhaven.retrohaven.tv

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import nl.ourhaven.retrohaven.Api
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Platform
import nl.ourhaven.retrohaven.Preview
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.dp
import java.util.concurrent.Executors

/** Start de screensaver als er een tijdje niets gebeurt op het scherm. */
class Idle(private val activity: Activity) {
    private val main = Handler(Looper.getMainLooper())
    private val start: Runnable = object : Runnable {
        override fun run() {
            // Staat er een venster open, dan later nog eens.
            if (!activity.hasWindowFocus()) reset()
            else activity.startActivity(Intent(activity, ScreensaverActivity::class.java))
        }
    }

    fun reset() {
        stop()
        val minutes = Settings.screensaver(activity)
        if (minutes > 0) main.postDelayed(start, minutes * 60_000L)
    }

    fun stop() {
        main.removeCallbacks(start)
    }
}

/**
 * Speelt om de beurt filmpjes van willekeurige games. A op de controller (of OK op de afstandsbediening)
 * opent de game die je ziet; elke andere knop sluit.
 */
class ScreensaverActivity : AppCompatActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var root: FrameLayout
    private var preview: Preview? = null
    private var current: Game? = null
    private var platforms: List<Platform> = emptyList()
    /** Systemen waarin we filmpjes vonden of nog niet zochten. */
    private val candidates = ArrayList<Platform>()
    private val queue = ArrayList<Pair<Game, String>>()
    private var active = false
    private var searching = false
    private var opening = false
    private val next: Runnable = object : Runnable {
        override fun run() { show() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        active = true
        show()
    }

    override fun onPause() {
        active = false
        main.removeCallbacks(next)
        preview?.release()
        preview = null
        super.onPause()
    }

    private fun show() {
        if (!active) return
        main.removeCallbacks(next)
        val entry = queue.removeFirstOrNull()
        if (entry == null) {
            search()
            return
        }
        val base = Store.base(this)
        val token = Store.token(this) ?: return finish()
        val (game, video) = entry
        current = game
        preview?.release()
        root.removeAllViews()

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val player = Preview(this, video, base, token, null)
        preview = player
        val high = (resources.displayMetrics.heightPixels * 0.74f).toInt()
        col.addView(player, LinearLayout.LayoutParams(high * 4 / 3, high))
        col.addView(label(game.name, 26f, Tv.TEXT, true).apply { maxLines = 1 }.margins(t = 14))
        val system = platforms.firstOrNull { it.id == game.platformId }?.name.orEmpty()
        col.addView(label("$system  \u00B7  Press A to open", 14f, Color.argb(180, 255, 255, 255)).margins(t = 4))
        root.addView(col, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        player.start()
        main.postDelayed(next, 30_000L)
    }

    /** Zoekt in willekeurige systemen tot er een paar filmpjes klaarstaan. */
    private fun search() {
        if (searching) return
        searching = true
        val base = Store.base(this)
        val token = Store.token(this) ?: return finish()
        io.execute {
            val found = ArrayList<Pair<Game, String>>()
            try {
                if (platforms.isEmpty()) {
                    platforms = Hidden.platforms(this, Api.platforms(base, token))
                    candidates.addAll(platforms)
                }
                for (p in candidates.shuffled()) {
                    val offset = if (p.count > 100) (0..(p.count - 100)).random() else 0
                    val (games, total) = Api.videoGames(base, token, p.id, offset, 100)
                    // Heel het systeem gezien en niets gevonden: niet nog eens proberen.
                    if (games.isEmpty() && total <= 100) candidates.remove(p)
                    found.addAll(games.shuffled().take(5))
                    if (found.isNotEmpty()) break
                }
            } catch (e: Exception) {
                // geen verbinding: gewoon sluiten
            }
            main.post {
                searching = false
                if (!active) return@post
                if (found.isEmpty()) finish() else {
                    queue.addAll(found)
                    show()
                }
            }
        }
    }

    /** Pas bij het loslaten reageren, anders drukt dezelfde knop ook op het scherm eronder. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val open = event.keyCode == KeyEvent.KEYCODE_BUTTON_A || event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
        if (event.action == KeyEvent.ACTION_DOWN) opening = true
        else if (opening) {
            val game = current
            if (open && game != null) openGame(game)
            finish()
        }
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val moved = listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y)
            .any { Math.abs(event.getAxisValue(it)) > 0.6f }
        if (moved) finish()
        return true
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }
}
