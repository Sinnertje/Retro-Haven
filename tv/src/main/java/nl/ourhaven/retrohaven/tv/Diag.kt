package nl.ourhaven.retrohaven.tv

import android.app.ActivityManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.webkit.WebView
import android.widget.TextView
import nl.ourhaven.retrohaven.dp

/** Foutmelding op het scherm: laat zien wat de speler meldt als een game niet op gang komt. */
class Diag(c: Context) : TextView(c) {
    private val lines = ArrayDeque<String>()

    init {
        setBackgroundColor(Color.argb(235, 0, 0, 0))
        setTextColor(Color.WHITE)
        typeface = Typeface.MONOSPACE
        textSize = 9f
        setPadding(c.dp(28), c.dp(18), c.dp(28), c.dp(18))
    }

    /** Mag vanaf elke thread. Sleutels worden nooit getoond. */
    fun add(line: String) {
        val clean = line.replace(Regex("Bearer\\s+\\S+|rmm_[A-Za-z0-9]+"), "***").replace('\n', ' ').take(170)
        synchronized(lines) {
            if (lines.lastOrNull() == clean) return
            lines.addLast(clean)
            while (lines.size > 200) lines.removeFirst()
        }
    }

    fun refresh(step: String, game: Long) {
        val mem = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mem)
        val app = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        val web = if (Build.VERSION.SDK_INT >= 26) WebView.getCurrentWebViewPackage()?.versionName else null
        val head = "THE GAME IS NOT STARTING - take a photo of this screen (Back = cancel)\n" +
            "app $app   webview $web   ${Build.MODEL}\n" +
            "free memory ${mem.availMem / 1048576} of ${mem.totalMem / 1048576} MB   game ${game / 1048576} MB\n" +
            "step: $step\n\n"
        val tail = synchronized(lines) { lines.toList().takeLast(30) }
        text = head + tail.joinToString("\n")
    }
}
