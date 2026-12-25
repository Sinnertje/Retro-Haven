package nl.ourhaven.retrohaven

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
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

    private class Release(val build: Long, val url: String, val size: Long)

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
                    best = Release(n, a.getString("browser_download_url"), a.optLong("size", 0L))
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
            if (a.optString("name") == "RetroHavenTV.apk") return Release(n, a.getString("browser_download_url"), a.optLong("size", 0L))
        }
        throw Exception("No TV APK found")
    }

    private fun mb(bytes: Long) = String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)

    private fun show(a: AppCompatActivity, r: Release) {
        val mine = installedBuild(a)
        if (r.build <= mine) {
            AlertDialog.Builder(a)
                .setTitle("You're up to date")
                .setMessage("Installed: version ${installedName(a)} (build $mine).\nLatest on GitHub: build ${r.build}.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        AlertDialog.Builder(a)
            .setTitle("Update available")
            .setMessage("Latest: build ${r.build}" + (if (r.size > 0) " (${mb(r.size)})" else "") + "\nInstalled: build $mine (version ${installedName(a)})")
            .setPositiveButton("Download & install") { _, _ -> download(a, r) }
            .setNegativeButton("Later", null)
            .show()
    }

    private fun download(a: AppCompatActivity, r: Release) {
        if (!a.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(a)
                .setTitle("One-time permission")
                .setMessage("To install updates, Android needs your OK for Retro Haven to install apps. Tap Settings, switch it on, then come back and check for updates again.")
                .setPositiveButton("Settings") { _, _ ->
                    try {
                        a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}")))
                    } catch (e: Exception) {
                        // Sommige TV-boxen hebben dat scherm niet: dan de beveiligingsinstellingen.
                        a.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        val bar = ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val text = TextView(a).apply {
            this.text = "Starting..."
            setPadding(0, 0, 0, a.dp(10))
        }
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(24), a.dp(16), a.dp(24), a.dp(8))
            addView(text, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            addView(bar, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val dlg = AlertDialog.Builder(a).setTitle("Downloading update").setView(box).setCancelable(false).create()
        dlg.show()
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
                    dlg.dismiss()
                    if (!a.isFinishing) install(a, f)
                }
            } catch (e: Exception) {
                main.post {
                    dlg.dismiss()
                    if (!a.isFinishing) Toast.makeText(a, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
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
