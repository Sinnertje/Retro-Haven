package nl.ourhaven.retrohaven

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Kijkt op GitHub of er een nieuwere build van Retro Haven is, downloadt die en opent het installatiescherm van Android. */
object Updater {
    private const val REPO = "Sinnertje/Retro-Haven"
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private class Release(val build: Long, val url: String, val size: Long, val notes: List<String>)

    /** De kleuren van het updatescherm. De telefoon-app geeft hier de kleuren van het gekozen thema door. */
    class Look(val card: Int, val accent: Int, val text: Int, val muted: Int)
    var look: () -> Look = { Look(Color.rgb(21, 18, 42), Color.rgb(240, 138, 60), Color.WHITE, Color.rgb(160, 157, 184)) }

    /** De regels van "What's new": de tekst van de release, een regel per nieuwtje. */
    private fun notesOf(o: JSONObject): List<String> =
        if (o.isNull("body")) emptyList()
        else o.optString("body").lines().map { it.trim().removePrefix("-").removePrefix("•").trim() }.filter { it.isNotEmpty() }.take(8)

    /** De TV-app heeft een eigen vaste release (tag "tv"), de telefoon-app de genummerde releases. */
    private fun isTv(c: Context) = c.packageName.endsWith(".tv")

    fun installedBuild(c: Context): Long {
        val pi = c.packageManager.getPackageInfo(c.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) {
            pi.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            val v = pi.versionCode
            v.toLong()
        }
    }

    fun installedName(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?"

    fun check(a: AppCompatActivity) {
        Toast.makeText(a, "Checking for updates...", Toast.LENGTH_SHORT).show()
        io.execute {
            try {
                val r = if (isTv(a)) latestTv() else latest()
                main.post { if (!a.isFinishing) show(a, r) }
            } catch (e: Exception) {
                main.post { if (!a.isFinishing) Toast.makeText(a, "Couldn't check for updates: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    /**
     * Stil kijken bij het starten van de app. Alleen als er iets nieuws is komt de vraag in beeld;
     * geen nieuwe versie of geen verbinding merk je niet. Even wachten, zodat het opstartscherm eerst uitspeelt.
     */
    fun checkOnStart(a: AppCompatActivity) {
        main.postDelayed({
            io.execute {
                val r = try { if (isTv(a)) latestTv() else latest() } catch (e: Exception) { return@execute }
                main.post { if (!a.isFinishing && !a.isDestroyed && r.build > installedBuild(a)) show(a, r) }
            }
        }, 3000)
    }

    private fun latest(): Release {
        val c = URL("https://api.github.com/repos/$REPO/releases?per_page=30").openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "RetroHaven")
        if (c.responseCode != 200) throw Exception("GitHub answered ${c.responseCode}")
        // Niet op GitHubs "latest" vertrouwen: neem uit de lijst de release met het hoogste buildnummer en een APK.
        val list = org.json.JSONArray(c.inputStream.bufferedReader().use { it.readText() })
        var best: Release? = null
        for (j in 0 until list.length()) {
            val o = list.getJSONObject(j)
            if (o.optBoolean("draft") || o.optBoolean("prerelease")) continue
            val n = o.optString("tag_name").substringAfterLast('-').toLongOrNull() ?: continue
            if (n <= (best?.build ?: -1L)) continue
            val assets = o.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name") == "RetroHaven.apk") {
                    best = Release(n, a.getString("browser_download_url"), a.optLong("size", 0L), notesOf(o))
                    break
                }
            }
        }
        return best ?: throw Exception("No release with an APK found")
    }

    private fun latestTv(): Release {
        val c = URL("https://api.github.com/repos/$REPO/releases/tags/tv").openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "RetroHaven")
        if (c.responseCode != 200) throw Exception("GitHub answered ${c.responseCode}")
        val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        val n = o.optString("name").substringAfterLast(' ').toLongOrNull() ?: throw Exception("No build number found")
        val assets = o.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name") == "RetroHavenTV.apk") return Release(n, a.getString("browser_download_url"), a.optLong("size", 0L), notesOf(o))
        }
        throw Exception("No TV APK found")
    }

    private fun mb(bytes: Long) = String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)

    private fun show(a: AppCompatActivity, r: Release) {
        val mine = installedBuild(a)
        if (r.build <= mine) {
            Panel(a, "✅", "You're up to date", "Version ${installedName(a)} · build $mine").apply {
                primary("OK") { close() }
            }.show()
            return
        }
        val size = if (r.size > 0) "${mb(r.size)} · " else ""
        Panel(a, "✨", "Build ${r.build}", "${size}you have build $mine").apply {
            if (r.notes.isNotEmpty()) news(r.notes)
            primary("Install") {
                close()
                download(a, r)
            }
            secondary("Later") { close() }
        }.show()
    }

    private fun download(a: AppCompatActivity, r: Release) {
        if (!a.packageManager.canRequestPackageInstalls()) {
            Panel(a, "🔒", "One-time permission", "To install updates, Android needs your OK for Retro Haven to install apps. Tap Settings, switch it on, then come back and check for updates again.").apply {
                primary("Settings") {
                    close()
                    try {
                        a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}")))
                    } catch (e: Exception) {
                        // Sommige TV-boxen hebben dat scherm niet: dan de beveiligingsinstellingen.
                        a.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                    }
                }
                secondary("Cancel") { close() }
            }.show()
            return
        }
        val panel = Panel(a, "⬇️", "Downloading build ${r.build}", "Starting...")
        val bar = panel.progress()
        val text = panel.subtitle
        panel.show(cancelable = false)
        io.execute {
            try {
                val dir = File(a.cacheDir, "updates")
                dir.mkdirs()
                dir.listFiles()?.forEach { it.delete() }
                val f = File(dir, "RetroHaven.apk")
                val c = URL(r.url).openConnection() as HttpURLConnection
                c.connectTimeout = 15000
                c.readTimeout = 30000
                c.setRequestProperty("User-Agent", "RetroHaven")
                if (c.responseCode != 200) throw Exception("Download answered ${c.responseCode}")
                val total = if (c.contentLengthLong > 0) c.contentLengthLong else r.size
                var done = 0L
                var lastUi = 0L
                c.inputStream.use { inp ->
                    f.outputStream().use { out ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val now = System.currentTimeMillis()
                            if (now - lastUi > 150) {
                                lastUi = now
                                val d = done
                                main.post {
                                    if (total > 0) bar.progress = (d * 100 / total).toInt()
                                    text.text = if (total > 0) "${mb(d)} of ${mb(total)}" else mb(d)
                                }
                            }
                        }
                    }
                }
                if (f.length() < 100_000) throw Exception("The download looks incomplete")
                main.post {
                    panel.close()
                    if (!a.isFinishing) install(a, f)
                }
            } catch (e: Exception) {
                main.post {
                    panel.close()
                    if (!a.isFinishing) Toast.makeText(a, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /** Paneel in de stijl van de app: onderin op de telefoon, in het midden op de TV. Ook met de controller te bedienen. */
    private class Panel(private val a: AppCompatActivity, icon: String, title: String, sub: String) {
        private val colors = look()
        private val tv = isTv(a)
        private val dialog = Dialog(a)
        private var first: View? = null
        private val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(20), a.dp(20), a.dp(20), a.dp(16))
        }
        val subtitle = TextView(a).apply {
            text = sub
            textSize = 13f
            setTextColor(colors.muted)
            setPadding(0, a.dp(2), 0, 0)
        }

        init {
            val head = LinearLayout(a).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(TextView(a).apply {
                text = icon
                textSize = 22f
                gravity = Gravity.CENTER
                background = shape(tint(colors.accent, 45), 14)
            }, LinearLayout.LayoutParams(a.dp(48), a.dp(48)).apply { marginEnd = a.dp(14) })
            val texts = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(a).apply {
                text = title
                textSize = 19f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(colors.text)
            })
            texts.addView(subtitle)
            head.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            box.addView(head, full())
        }

        private fun tint(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        private fun shape(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = a.dp(radius).toFloat() }
        private fun full(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = a.dp(top) }

        fun news(lines: List<String>) {
            val card = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                background = shape(tint(colors.text, 18), 16)
                setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12))
            }
            card.addView(TextView(a).apply {
                text = "WHAT'S NEW"
                textSize = 11f
                letterSpacing = 0.12f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(colors.accent)
            })
            for (l in lines) card.addView(TextView(a).apply {
                text = "•  $l"
                textSize = 14f
                setTextColor(colors.text)
                setPadding(0, a.dp(6), 0, 0)
            })
            box.addView(card, full(16))
        }

        fun progress(): ProgressBar {
            val bar = ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progressTintList = ColorStateList.valueOf(colors.accent)
            }
            box.addView(bar, full(16))
            return bar
        }

        private fun button(label: String, fill: Int, textColor: Int, action: () -> Unit): TextView = TextView(a).apply {
            text = label
            textSize = 16f
            gravity = Gravity.CENTER
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(textColor)
            setPadding(a.dp(16), a.dp(13), a.dp(16), a.dp(13))
            // met de controller zie je welke knop gekozen is aan de rand
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), shape(fill, 28).apply { setStroke(a.dp(3), colors.text) })
                addState(intArrayOf(), shape(fill, 28))
            }
            isFocusable = true
            isClickable = true
            setOnClickListener { action() }
        }

        fun primary(label: String, action: () -> Unit) {
            val b = button(label, colors.accent, Color.rgb(26, 13, 0), action)
            first = b
            box.addView(b, full(16))
        }

        fun secondary(label: String, action: () -> Unit) {
            box.addView(button(label, Color.TRANSPARENT, colors.muted, action), full(4))
        }

        fun show(cancelable: Boolean = true) {
            val r = a.dp(26).toFloat()
            val scroll = ScrollView(a).apply {
                isVerticalScrollBarEnabled = false
                background = GradientDrawable().apply {
                    setColor(colors.card or (0xFF shl 24))
                    cornerRadii = if (tv) FloatArray(8) { r } else floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                    setStroke(a.dp(1), tint(colors.text, 40))
                }
                addView(box)
            }
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            dialog.setContentView(scroll)
            dialog.setCancelable(cancelable)
            val w = dialog.window!!
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setGravity(if (tv) Gravity.CENTER else Gravity.BOTTOM)
            w.setLayout(minOf(a.resources.displayMetrics.widthPixels, a.dp(460)), WindowManager.LayoutParams.WRAP_CONTENT)
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0.6f)
            // de statusbalk niet laten terugkomen
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            dialog.show()
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility = a.window.decorView.systemUiVisibility
            WindowInsetsControllerCompat(w, w.decorView).hide(WindowInsetsCompat.Type.statusBars())
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            first?.requestFocus()
        }

        fun close() {
            try { dialog.dismiss() } catch (e: Exception) { }
        }
    }

    private fun install(a: AppCompatActivity, f: File) {
        try {
            val uri = FileProvider.getUriForFile(a, "${a.packageName}.files", f)
            val i = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            a.startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(a, "Couldn't open the installer: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
