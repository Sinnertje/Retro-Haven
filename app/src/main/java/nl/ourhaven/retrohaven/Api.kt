package nl.ourhaven.retrohaven

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class Platform(val id: Int, val name: String, val count: Int, val slug: String)
data class Game(val id: Int, val name: String, val coverUrl: String?)

class ApiException(val code: Int, message: String) : Exception(message)

/** Opslag van het adres van de server en de sleutel (token) van de gebruiker. */
object Store {
    private fun p(c: Context) = c.getSharedPreferences("retro", Context.MODE_PRIVATE)
    fun base(c: Context): String = p(c).getString("base", "https://games.ourhaven.nl") ?: "https://games.ourhaven.nl"
    fun token(c: Context): String? = p(c).getString("token", null)
    fun save(c: Context, base: String, token: String) {
        p(c).edit().putString("base", base.trim().trimEnd('/')).putString("token", token).apply()
    }
    fun clear(c: Context) {
        p(c).edit().remove("token").apply()
    }
}

object Api {
    fun request(base: String, path: String, token: String?, method: String = "GET", body: String? = null): String {
        val c = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 40000
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", "RetroHaven/0.1")
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw ApiException(code, text.take(200))
        return text
    }

    /** Zoekt in het antwoord een tekst die met rmm_ begint (de sleutel), ook als de naam van het veld onbekend is. */
    private fun findToken(v: Any?): String? {
        when (v) {
            is String -> return if (v.startsWith("rmm_")) v else null
            is JSONObject -> {
                val keys = v.keys()
                while (keys.hasNext()) {
                    val r = findToken(v.opt(keys.next()))
                    if (r != null) return r
                }
            }
            is JSONArray -> for (i in 0 until v.length()) {
                val r = findToken(v.opt(i))
                if (r != null) return r
            }
        }
        return null
    }

    /** Wisselt de 8-cijferige koppelcode in voor een sleutel. */
    fun exchange(base: String, code: String): String {
        val text = request(base, "/api/client-tokens/exchange", null, "POST", JSONObject().put("code", code).toString())
        return findToken(JSONTokener(text)) ?: throw ApiException(0, "Geen sleutel in het antwoord van de server")
    }

    private fun JSONTokener(text: String): Any? = org.json.JSONTokener(text).nextValue()

    fun platforms(base: String, token: String): List<Platform> {
        val arr = JSONArray(request(base, "/api/platforms", token))
        val out = ArrayList<Platform>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val name = listOf("display_name", "custom_name", "name")
                .map { o.optString(it, "") }.firstOrNull { it.isNotBlank() && it != "null" } ?: "?"
            val count = o.optInt("rom_count", 0)
            val slug = o.optString("slug", "").let { if (it == "null") "" else it }
            if (count > 0) out.add(Platform(o.getInt("id"), name, count, slug))
        }
        return out.sortedBy { it.name.lowercase() }
    }

    /** Geeft de games van een systeem (of van alle systemen als platformId leeg is), en het totaal. */
    fun games(base: String, token: String, platformId: Int?, offset: Int, limit: Int, search: String): Pair<List<Game>, Int> {
        val sb = StringBuilder("/api/roms?limit=$limit&offset=$offset&order_by=name&order_dir=asc")
        if (platformId != null) sb.append("&platform_ids=$platformId&platform_id=$platformId")
        sb.append("&with_char_index=false&with_filter_values=false&with_rom_id_index=false&with_total=true")
        if (search.isNotBlank()) sb.append("&search_term=").append(java.net.URLEncoder.encode(search, "UTF-8"))
        val o = JSONObject(request(base, sb.toString(), token))
        val items = o.getJSONArray("items")
        val out = ArrayList<Game>()
        for (i in 0 until items.length()) {
            val g = items.getJSONObject(i)
            val name = listOf("name", "fs_name_no_ext").map { g.optString(it, "") }
                .firstOrNull { it.isNotBlank() && it != "null" } ?: "?"
            out.add(Game(g.getInt("id"), name, coverOf(base, g)))
        }
        val total = if (o.isNull("total")) offset + out.size else o.optInt("total", offset + out.size)
        return Pair(out, total)
    }

    private fun coverOf(base: String, g: JSONObject): String? {
        for (key in listOf("path_cover_small", "path_cover_large", "url_cover")) {
            val v = g.optString(key, "")
            if (v.isBlank() || v == "null") continue
            if (v.startsWith("http")) return v
            val p = v.trimStart('/')
            return if (p.startsWith("assets/")) "$base/$p" else "$base/assets/romm/resources/$p"
        }
        return null
    }
}

/** Kleine plaatjes-lader met geheugen-cache. De sleutel gaat alleen mee naar de eigen server. */
object Img {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val pool = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())

    fun load(view: ImageView, url: String?, base: String, token: String?) {
        view.tag = url
        view.setImageDrawable(null)
        if (url == null) return
        cache.get(url)?.let { view.setImageBitmap(it); return }
        pool.execute {
            val bmp = try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 15000
                c.readTimeout = 30000
                if (token != null && url.startsWith(base)) c.setRequestProperty("Authorization", "Bearer $token")
                if (c.responseCode in 200..299) c.inputStream.use { BitmapFactory.decodeStream(it) } else null
            } catch (e: Exception) {
                null
            }
            main.post {
                if (bmp != null) cache.put(url, bmp)
                if (view.tag == url && bmp != null) view.setImageBitmap(bmp)
            }
        }
    }
}
