package nl.ourhaven.retrohaven

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Een prestatie: een kleine beloning als je iets bereikt. Alles wordt lokaal op de telefoon berekend. */
class Ach(val id: String, val icon: String, val title: String, val text: String, val done: (Context) -> Boolean)

object Achievements {
    private fun hours(c: Context) = Local.playTimes(c).sumOf { it.second } / 3_600_000.0
    private fun gamesPlayed(c: Context) = Local.playTimes(c).size
    private fun systemsPlayed(c: Context) = Local.playTimes(c).map { it.first.platformId }.filter { it >= 0 }.toSet().size
    private fun finished(c: Context) = Local.statusMap(c).values.count { it == 3 }

    val all: List<Ach> = listOf(
        Ach("first", "🎮", "First steps", "Play your first game") { gamesPlayed(it) >= 1 },
        Ach("h1", "⏱", "Warming up", "Play for 1 hour in total") { hours(it) >= 1 },
        Ach("h10", "🔥", "On a roll", "Play for 10 hours in total") { hours(it) >= 10 },
        Ach("h50", "👾", "Retro addict", "Play for 50 hours in total") { hours(it) >= 50 },
        Ach("g5", "🧭", "Explorer", "Play 5 different games") { gamesPlayed(it) >= 5 },
        Ach("g25", "📚", "Collector", "Play 25 different games") { gamesPlayed(it) >= 25 },
        Ach("s3", "🕹", "System hopper", "Play games on 3 different systems") { systemsPlayed(it) >= 3 },
        Ach("s8", "🌍", "Console tourist", "Play games on 8 different systems") { systemsPlayed(it) >= 8 },
        Ach("f1", "🏁", "Credits rolled", "Mark 1 game as Finished") { finished(it) >= 1 },
        Ach("f5", "🏆", "Completionist", "Mark 5 games as Finished") { finished(it) >= 5 },
        Ach("fav5", "⭐", "Fan", "Have 5 favorites") { Local.favorites(it).size >= 5 },
        Ach("save1", "💾", "Safe save", "Keep a saved state of a game") { Local.saveIds(it).isNotEmpty() },
        Ach("st3", "📅", "Three in a row", "Play 3 days in a row") { Local.bestStreak(it) >= 3 },
        Ach("st7", "🌟", "Week warrior", "Play 7 days in a row") { Local.bestStreak(it) >= 7 }
    )

    /** Kijkt welke prestaties nieuw zijn, bewaart ze en toont een melding bovenin. */
    fun check(activity: Activity) {
        val have = Local.unlocked(activity)
        val fresh = all.filter { !have.contains(it.id) && try { it.done(activity) } catch (e: Exception) { false } }
        if (fresh.isEmpty()) return
        // de eerste keer na de update: stil bijschrijven wat je al had, behalve het eerste spel
        for (a in fresh) Local.unlock(activity, a.id)
        if (have.isEmpty() && fresh.size > 3) return
        showBanner(activity, fresh)
    }

    private fun showBanner(activity: Activity, list: List<Ach>) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        var delay = 0L
        for (a in list.take(3)) {
            content.postDelayed({ if (!activity.isFinishing) banner(activity, content, a) }, delay)
            delay += 3200
        }
    }

    private fun banner(activity: Activity, content: ViewGroup, a: Ach) {
        val d = activity.resources.displayMetrics.density
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(C.CARD, 20 * d).apply { setStroke((1.5f * d).toInt(), C.ORANGE) }
            setPadding((16 * d).toInt(), (10 * d).toInt(), (18 * d).toInt(), (10 * d).toInt())
            elevation = 12 * d
        }
        card.addView(TextView(activity).apply {
            text = a.icon
            textSize = 28f
            setPadding(0, 0, (12 * d).toInt(), 0)
        })
        val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(activity).apply {
            text = "Achievement unlocked"
            textSize = 11f
            setTextColor(C.ORANGE)
            setTypeface(C.BODY, Typeface.BOLD)
            letterSpacing = 0.05f
        })
        texts.addView(TextView(activity).apply {
            text = a.title
            textSize = 16f
            setTextColor(C.ON_CARD)
            setTypeface(C.BODY, Typeface.BOLD)
        })
        texts.addView(TextView(activity).apply {
            text = a.text
            textSize = 12f
            setTextColor(C.ON_CARD_MUTED)
        })
        card.addView(texts)
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        lp.topMargin = (40 * d).toInt()
        content.addView(card, lp)
        card.alpha = 0f
        card.translationY = -80 * d
        card.scaleX = 0.9f
        card.scaleY = 0.9f
        card.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(380)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.2f)).withEndAction {
                card.postDelayed({
                    card.animate().alpha(0f).translationY(-60 * d).setDuration(300).withEndAction { content.removeView(card) }.start()
                }, 2400)
            }.start()
    }
}
