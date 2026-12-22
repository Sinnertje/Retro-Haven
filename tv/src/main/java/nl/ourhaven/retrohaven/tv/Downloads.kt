package nl.ourhaven.retrohaven.tv

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import nl.ourhaven.retrohaven.Store
import org.json.JSONObject

/**
 * De gedownloade games. De speler bewaart ze in de opslag van de webpagina van RomM (IndexedDB);
 * hier houden we die onder de grens en kun je ze wissen.
 */
object Downloads {
    private const val MAX = 2L * 1024 * 1024 * 1024

    /** Draait in de speler zodra het spel loopt: onthoudt dit spel en gooit de oudste weg boven de grens. */
    fun trimScript(size: Long) = """
        (async function(max, size) {
          var e = window.EJS_emulator, s = e && e.storage && e.storage.rom;
          if (!s || typeof e.config.gameUrl !== 'string') return;
          var now = e.config.gameUrl.split('/').pop();
          var reg = {};
          try { reg = JSON.parse(localStorage.getItem('retroStore')) || {}; } catch (x) {}
          var keys = (await s.get('?EJS_KEYS!')) || [];
          var list = {}, used = 0;
          for (var i = 0; i < keys.length; i++) {
            var k = keys[i], it = reg[k] || {t: 0, s: 0};
            if (k === now) { it.t = Date.now(); if (size > 0) it.s = size; }
            if (!it.s) { var r = await s.get(k); it.s = (r && r.data && r.data.byteLength) || 0; }
            list[k] = it;
            used += it.s;
          }
          var old = Object.keys(list).sort(function(a, b) { return list[a].t - list[b].t; });
          var removed = false;
          for (var j = 0; j < old.length && used > max; j++) {
            if (old[j] === now) continue;
            await s.remove(old[j]);
            used -= list[old[j]].s;
            delete list[old[j]];
            removed = true;
          }
          localStorage.setItem('retroStore', JSON.stringify(list));
          if (removed) setTimeout(function() { s.put('?EJS_KEYS!', Object.keys(list)); }, 1500);
        })($MAX, $size);
    """.trimIndent()

    private const val READ = """(function(){
  var reg = {};
  try { reg = JSON.parse(localStorage.getItem('retroStore')) || {}; } catch (x) {}
  var n = 0, used = 0;
  for (var k in reg) { n++; used += reg[k].s || 0; }
  return {n: n, used: used};
})()"""

    private const val CLEAR = "indexedDB.deleteDatabase('EmulatorJS-roms');localStorage.removeItem('retroStore');"

    /** Venster met wat er in gebruik is. */
    @SuppressLint("SetJavaScriptEnabled")
    fun show(a: Activity) {
        // Een onzichtbare pagina op het adres van RomM, om bij dezelfde opslag te kunnen.
        val web = WebView(a)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                view.evaluateJavascript(READ) { r ->
                    if (a.isFinishing) return@evaluateJavascript
                    val o = try { JSONObject(r ?: "") } catch (e: Exception) { JSONObject() }
                    val mb = o.optLong("used") / 1048576
                    AlertDialog.Builder(a)
                        .setTitle("Downloaded games")
                        .setMessage(
                            "${o.optInt("n")} files, $mb MB of ${MAX / 1048576} MB.\n\n" +
                                "When it's full, the game you haven't played for the longest time is removed. Save states stay on the server."
                        )
                        .setPositiveButton("Close", null)
                        .setNegativeButton("Delete all") { _, _ ->
                            view.evaluateJavascript(CLEAR, null)
                            Toast.makeText(a, "Downloads deleted", Toast.LENGTH_SHORT).show()
                        }
                        // De pagina pas opruimen als het wissen de kans heeft gehad.
                        .setOnDismissListener { Handler(Looper.getMainLooper()).postDelayed({ view.destroy() }, 2000) }
                        .show()
                }
            }
        }
        web.loadDataWithBaseURL(Store.base(a).trimEnd('/') + "/", "<html><body></body></html>", "text/html", "utf-8", null)
    }
}
