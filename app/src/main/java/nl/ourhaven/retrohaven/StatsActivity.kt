package nl.ourhaven.retrohaven

import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

/** Mijn statistieken: speeltijd, meest gespeelde games en systemen, status van je games. Alles komt van deze telefoon. */
class StatsActivity : AppCompatActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var col: LinearLayout
    private lateinit var systemsBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        Themes.bars(this)
        val token = Store.token(this)
        if (token == null) {
            finish()
            return
        }
        val base = Store.base(this)

        col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(32))
        }
        col.addView(TextView(this).apply {
            text = "‹"
            textSize = 34f
            setTextColor(C.TEXT)
            setPadding(dp(4), 0, dp(16), dp(4))
            setOnClickListener { finish() }
        })
        col.addView(TextView(this).apply {
            text = "My stats"
            heading(26f)
            setTextColor(C.TEXT)
            setPadding(0, 0, 0, dp(14))
        })

        val played = Local.playTimes(this)
        val total = played.sumOf { it.second }
        val year = Local.playTimeThisYear(this)
        val status = Local.statusMap(this)
        val finished = status.values.count { it == 3 }
        val playing = status.values.count { it == 2 }
        val backlog = status.values.count { it == 1 }

        // grote tegels
        col.addView(tileRow(tile("Total play time", if (total > 0) Local.formatTime(total) else "0 min"), tile("This year", if (year > 0) Local.formatTime(year) else "0 min")))
        col.addView(tileRow(tile("Games played", played.size.toString()), tile("Finished", finished.toString())))
        col.addView(tileRow(tile("Playing", playing.toString()), tile("Backlog", backlog.toString())))
        col.addView(tileRow(tile("Favorites", Local.favorites(this).size.toString()), tile("With saved state", Local.saveIds(this).size.toString())))

        col.addView(tileRow(tile("Days in a row", Local.currentStreak(this).toString()), tile("Best streak", Local.bestStreak(this).toString())))

        if (played.isEmpty()) {
            col.addView(TextView(this).apply {
                text = "Play a game for a while and your stats show up here. Play time is counted on this phone from the moment the game runs."
                textSize = 14f
                setTextColor(C.MUTED)
                setPadding(0, dp(18), 0, 0)
            })
        } else {
            col.addView(section("Most played"))
            val max = played.first().second.toFloat()
            for ((g, ms) in played.take(5)) col.addView(gameRow(g, ms, max, base, token))

            col.addView(section("By system"))
            systemsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            systemsBox.addView(TextView(this).apply {
                text = "Loading..."
                textSize = 14f
                setTextColor(C.MUTED)
            })
            col.addView(systemsBox)
            val perPid = played.filter { it.first.platformId >= 0 }.groupBy { it.first.platformId }.mapValues { e -> e.value.sumOf { it.second } }
            io.execute {
                val names: Map<Int, String> = try {
                    Api.platforms(base, token).associate { it.id to it.name }
                } catch (e: Exception) {
                    emptyMap()
                }
                main.post {
                    if (isFinishing) return@post
                    systemsBox.removeAllViews()
                    val rows = perPid.entries.sortedByDescending { it.value }.take(6)
                    if (rows.isEmpty()) {
                        systemsBox.addView(TextView(this).apply {
                            text = "No system information yet."
                            textSize = 14f
                            setTextColor(C.MUTED)
                        })
                    } else {
                        val m = rows.first().value.toFloat()
                        for (r in rows) systemsBox.addView(barRow(names[r.key] ?: "System ${r.key}", r.value, m))
                    }
                }
            }
        }

        // prestaties
        Achievements.check(this)
        val got = Local.unlocked(this)
        col.addView(section("Achievements  ${Achievements.all.count { got.contains(it.id) }}/${Achievements.all.size}"))
        for (a in Achievements.all) {
            val on = got.contains(a.id)
            col.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                alpha = if (on) 1f else 0.4f
                background = roundBg(C.CARD, dp(14).toFloat())
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) }
                addView(TextView(this@StatsActivity).apply {
                    text = if (on) a.icon else "🔒"
                    textSize = 24f
                    setPadding(0, 0, dp(12), 0)
                })
                addView(LinearLayout(this@StatsActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(this@StatsActivity).apply {
                        text = a.title
                        textSize = 15f
                        setTypeface(C.BODY, Typeface.BOLD)
                        setTextColor(C.ON_CARD)
                    })
                    addView(TextView(this@StatsActivity).apply {
                        text = a.text
                        textSize = 12f
                        setTextColor(C.ON_CARD_MUTED)
                    })
                })
            })
        }

        setContentView(FrameLayout(this).apply {
            setBackgroundColor(C.BG)
            addView(ScrollView(this@StatsActivity).apply { addView(col) },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        })
    }

    private fun tile(label: String, value: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundBg(C.CARD, dp(16).toFloat())
        setPadding(dp(14), dp(12), dp(14), dp(12))
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
        addView(TextView(this@StatsActivity).apply {
            text = value
            heading(20f)
            setTextColor(C.ON_CARD)
            maxLines = 1
        })
        addView(TextView(this@StatsActivity).apply {
            text = label
            textSize = 12f
            setTextColor(C.ON_CARD_MUTED)
            setPadding(0, dp(2), 0, 0)
        })
    }

    private fun tileRow(a: View, b: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(a)
        addView(b)
    }

    private fun section(label: String) = TextView(this).apply {
        text = label
        heading(17f)
        setTextColor(C.TEXT)
        setPadding(0, dp(22), 0, dp(8))
    }

    private fun bar(frac: Float): View {
        val track = FrameLayout(this).apply {
            background = roundBg(C.CHIP, dp(4).toFloat())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)).apply { topMargin = dp(6) }
        }
        track.post {
            val w = (track.width * frac.coerceIn(0.03f, 1f)).toInt()
            track.addView(View(this).apply { background = roundBg(C.ORANGE, dp(4).toFloat()) }, FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        return track
    }

    private fun gameRow(g: Game, ms: Long, max: Float, base: String, token: String): LinearLayout {
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            roundClip(dp(8).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(56)).apply { marginEnd = dp(12) }
        }
        Img.load(cover, g.coverUrl, base, token)
        val text = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(this@StatsActivity).apply {
                this.text = g.name
                textSize = 14f
                setTextColor(C.TEXT)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            addView(TextView(this@StatsActivity).apply {
                this.text = Local.formatTime(ms)
                textSize = 12f
                setTextColor(C.MUTED)
            })
            addView(bar(ms / max))
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
            addView(cover)
            addView(text)
        }
    }

    private fun barRow(label: String, ms: Long, max: Float): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(6), 0, dp(6))
        addView(LinearLayout(this@StatsActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(TextView(this@StatsActivity).apply {
                text = label
                textSize = 14f
                setTextColor(C.TEXT)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(this@StatsActivity).apply {
                text = Local.formatTime(ms)
                textSize = 13f
                setTypeface(C.BODY, Typeface.BOLD)
                setTextColor(C.MUTED)
            })
        })
        addView(bar(ms / max))
    }
}
