package nl.ourhaven.retrohaven

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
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
data class Game(val id: Int, val name: String, val coverUrl: String?, val platformId: Int = -1)
data class GameCollection(val id: Int, val name: String, val count: Int, val coverUrl: String?)
data class Page(val items: List<Game>, val total: Int, val chars: Map<String, Int>)
data class SaveInfo(val saves: Int, val states: Int) {
    val any: Boolean get() = saves + states > 0
}
data class GameInfo(
    val platform: String, val year: String, val date: String, val genres: String, val size: String, val summary: String,
    val players: String, val ageRating: String, val developers: String, val publishers: String, val companies: String,
    val rating: String = "", val screenshots: List<String> = emptyList(), val manual: String = "",
    val slug: String = "", val video: String = "", val coverLarge: String = ""
)

data class SaveItem(val kind: String, val id: Int, val name: String, val date: String, val sortKey: String, val thumb: String?, val url: String? = null, val emulator: String = "")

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
    fun request(
        base: String, path: String, token: String?, method: String = "GET", body: String? = null,
        contentType: String = "application/json"
    ): String {
        val c = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 40000
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", "RetroHaven/0.1")
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", contentType)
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
        return findToken(JSONTokener(text)) ?: throw ApiException(0, "No token in the server's response")
    }

    private fun JSONTokener(text: String): Any? = org.json.JSONTokener(text).nextValue()

    /** Volgorde van de systemen: eerst arcade, dan de spelcomputers en daarna de handhelds, per merk van oud naar nieuw. */
    private val order = listOf(
        "arcade", "mame", "fbneo",
        // spelcomputers: Nintendo, Sega, Sony, Atari, SNK, NEC, overig
        "famicom", "nes", "fds", "sfam", "snes", "n64", "ngc", "gc", "wii",
        "sg1000", "sms", "genesis", "segacd", "sega32", "saturn", "dc",
        "psx", "ps2",
        "atari2600", "atari5200", "atari7800", "jaguar",
        "neogeomvs", "neogeoaes", "neo-geo-cd",
        "tg16", "turbografx-cd",
        "colecovision", "philips-cd-i", "3do",
        // handhelds
        "gb", "gbc", "gba", "virtualboy", "nds", "3ds",
        "gamegear",
        "psp",
        "lynx",
        "neo-geo-pocket", "neo-geo-pocket-color",
        "wonderswan", "wonderswan-color"
    )

    private fun rank(slug: String): Int = order.indexOf(slug).let { if (it < 0) order.size else it }

    /** Met handheldsFirst komen de handhelds (vanaf de Game Boy in de lijst) vóór de spelcomputers; onbekende blijven achteraan. */
    private fun rank(slug: String, handheldsFirst: Boolean): Int {
        val r = rank(slug)
        return if (handheldsFirst && r >= order.indexOf("gb") && r < order.size) r - order.size else r
    }

    fun platforms(base: String, token: String, handheldsFirst: Boolean = false): List<Platform> {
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
        return out.sortedWith(compareBy<Platform> { rank(it.slug, handheldsFirst) }.thenBy { it.name.lowercase() })
    }

    /** Geeft een stuk van de games van een systeem of collectie (of van alles als beide leeg zijn), het totaal en de letter-index. */
    fun games(
        base: String, token: String, platformId: Int?, collectionId: Int?,
        offset: Int, limit: Int, search: String, withChars: Boolean = false,
        orderBy: String = "name", orderDir: String = "asc",
        genre: String? = null, yearMin: Int? = null, yearMax: Int? = null
    ): Page {
        val sb = StringBuilder("/api/roms?limit=$limit&offset=$offset&order_by=$orderBy&order_dir=$orderDir")
        if (platformId != null) sb.append("&platform_ids=$platformId&platform_id=$platformId")
        if (collectionId != null) sb.append("&collection_id=$collectionId")
        sb.append("&with_char_index=$withChars&with_filter_values=false&with_rom_id_index=false&with_total=true")
        if (search.isNotBlank()) sb.append("&search_term=").append(java.net.URLEncoder.encode(search, "UTF-8"))
        if (genre != null) sb.append("&genres=").append(java.net.URLEncoder.encode(genre, "UTF-8"))
        if (yearMin != null) sb.append("&release_year_min=$yearMin")
        if (yearMax != null) sb.append("&release_year_max=$yearMax")
        val o = JSONObject(request(base, sb.toString(), token))
        val items = o.getJSONArray("items")
        val out = ArrayList<Game>()
        for (i in 0 until items.length()) {
            val g = items.getJSONObject(i)
            val name = listOf("name", "fs_name_no_ext").map { g.optString(it, "") }
                .firstOrNull { it.isNotBlank() && it != "null" } ?: "?"
            out.add(Game(g.getInt("id"), name, coverOf(base, g), g.optInt("platform_id", -1)))
        }
        val total = if (o.isNull("total")) offset + out.size else o.optInt("total", offset + out.size)
        val chars = LinkedHashMap<String, Int>()
        val ci = o.optJSONObject("char_index")
        if (ci != null) {
            val keys = ci.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                chars[k] = ci.optInt(k, 0)
            }
        }
        return Page(out, total, chars)
    }

    /** De genres die bij de games van een systeem voorkomen. */
    fun genres(base: String, token: String, platformId: Int): List<String> {
        val o = JSONObject(request(base, "/api/roms/filter-values?platform_ids=$platformId&platform_id=$platformId", token))
        val a = o.optJSONArray("genres") ?: return emptyList()
        return (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
    }

    /** Een stuk van de games van een systeem, alleen die met een filmpje; plus het totaal van het systeem. */
    fun videoGames(base: String, token: String, platformId: Int, offset: Int, limit: Int): Pair<List<Pair<Game, String>>, Int> {
        val o = JSONObject(
            request(
                base, "/api/roms?limit=$limit&offset=$offset&platform_ids=$platformId&platform_id=$platformId" +
                    "&with_char_index=false&with_filter_values=false&with_rom_id_index=false&with_total=true", token
            )
        )
        val items = o.getJSONArray("items")
        val out = ArrayList<Pair<Game, String>>()
        for (i in 0 until items.length()) {
            val g = items.getJSONObject(i)
            val video = videoOf(base, g)
            if (video.isEmpty()) continue
            val name = listOf("name", "fs_name_no_ext").map { g.optString(it, "") }
                .firstOrNull { it.isNotBlank() && it != "null" } ?: "?"
            out.add(Game(g.getInt("id"), name, coverOf(base, g), g.optInt("platform_id", -1)) to video)
        }
        return out to o.optInt("total", items.length())
    }

    /** Kiest een willekeurige game (binnen een systeem of collectie als die is opgegeven). */
    fun randomGame(base: String, token: String, platformId: Int?, collectionId: Int?): Game? {
        val first = games(base, token, platformId, collectionId, 0, 1, "")
        if (first.total <= 0) return null
        val off = (0 until first.total).random()
        val p = games(base, token, platformId, collectionId, off, 1, "")
        return p.items.firstOrNull() ?: first.items.firstOrNull()
    }

    private fun countOf(text: String): Int {
        val v = org.json.JSONTokener(text).nextValue()
        return when (v) {
            is JSONArray -> v.length()
            is JSONObject -> v.optJSONArray("items")?.length() ?: v.optInt("total", 0)
            else -> 0
        }
    }

    /** Kijkt of er bewaarde standen (saves) of savestates van dit spel op de server staan. */
    fun saveInfo(base: String, token: String, romId: Int): SaveInfo {
        val s = try { countOf(request(base, "/api/saves?rom_id=$romId", token)) } catch (e: ApiException) { 0 }
        val st = try { countOf(request(base, "/api/states?rom_id=$romId", token)) } catch (e: ApiException) { 0 }
        return SaveInfo(s, st)
    }

    private fun niceDate(raw: String): String {
        if (raw.isBlank() || raw == "null") return ""
        val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")
        return try {
            java.time.OffsetDateTime.parse(raw).atZoneSameInstant(java.time.ZoneId.systemDefault()).format(fmt)
        } catch (e: Exception) {
            try {
                java.time.LocalDateTime.parse(raw).atZone(java.time.ZoneOffset.UTC).withZoneSameInstant(java.time.ZoneId.systemDefault()).format(fmt)
            } catch (e2: Exception) {
                raw.take(16).replace('T', ' ')
            }
        }
    }

    /** Alle bewaarstanden (states) en saves van een game, nieuwste eerst. Veldnamen niet geverifieerd; wat ontbreekt blijft leeg. */
    fun saveItems(base: String, token: String, romId: Int): List<SaveItem> {
        val out = ArrayList<SaveItem>()
        for ((kind, path) in listOf("state" to "/api/states?rom_id=$romId", "save" to "/api/saves?rom_id=$romId")) {
            val text = try { request(base, path, token) } catch (e: ApiException) { continue }
            val v = org.json.JSONTokener(text).nextValue()
            val arr = when (v) {
                is JSONArray -> v
                is JSONObject -> v.optJSONArray("items")
                else -> null
            } ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optInt("id", -1)
                if (id < 0) continue
                val name = listOf("file_name_no_ext", "file_name").map { o.optString(it, "") }
                    .firstOrNull { it.isNotBlank() && it != "null" } ?: kind
                val raw = o.optString("updated_at", "").ifBlank { o.optString("created_at", "") }
                val shot = o.optJSONObject("screenshot")
                val sp = shot?.let { s -> listOf("download_path", "file_path").map { s.optString(it, "") }.firstOrNull { it.isNotBlank() && it != "null" } }
                val thumb = sp?.let { p -> if (p.startsWith("http")) p else if (p.startsWith("/")) base + p else "$base/$p" }
                val url = o.optString("download_path", "").takeIf { it.startsWith("/") }?.let { base.trimEnd('/') + it }
                val emu = o.optString("emulator", "").takeIf { it != "null" } ?: ""
                out.add(SaveItem(kind, id, name, niceDate(raw), raw, thumb, url, emu))
            }
        }
        return out.sortedByDescending { it.sortKey }
    }

    fun deleteSave(base: String, token: String, item: SaveItem) {
        val (path, key) = if (item.kind == "state") "/api/states/delete" to "states" else "/api/saves/delete" to "saves"
        request(base, path, token, "POST", JSONObject().put(key, JSONArray().put(item.id)).toString())
    }

    fun collections(base: String, token: String): List<GameCollection> {
        val arr = JSONArray(request(base, "/api/collections", token))
        val out = ArrayList<GameCollection>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val name = o.optString("name", "").takeIf { it.isNotBlank() && it != "null" } ?: continue
            // de eigen favorieten staan al onder Favorites
            if (o.optBoolean("is_favorite") && !o.optBoolean("is_public")) continue
            val count = if (o.has("rom_count")) o.optInt("rom_count", 0) else (o.optJSONArray("rom_ids")?.length() ?: 0)
            var cover: String? = null
            val covers = o.optJSONArray("path_covers_small")
            if (covers != null && covers.length() > 0) cover = pathToUrl(base, covers.optString(0, ""))
            if (cover == null) cover = coverOf(base, o)
            out.add(GameCollection(o.getInt("id"), name, count, cover))
        }
        return out.sortedBy { it.name.lowercase() }
    }

    /** Eén game, met net genoeg om hem in een lijst te tonen. */
    fun game(base: String, token: String, romId: Int): Game {
        val g = JSONObject(request(base, "/api/roms/$romId", token))
        val name = listOf("name", "fs_name_no_ext").map { g.optString(it, "") }
            .firstOrNull { it.isNotBlank() && it != "null" } ?: "?"
        return Game(romId, name, coverOf(base, g), g.optInt("platform_id", -1))
    }

    /** Nummer van de ingelogde gebruiker, of -1 als de sleutel dat niet mag vragen. */
    fun userId(base: String, token: String): Int = try {
        JSONObject(request(base, "/api/users/me", token)).getInt("id")
    } catch (e: ApiException) {
        if (e.code != 403) throw e
        -1
    }

    /** De favorieten-verzameling van deze gebruiker in RomM, of null als die er nog niet is. */
    fun favoriteCollection(base: String, token: String, userId: Int): Int? {
        val arr = JSONArray(request(base, "/api/collections", token))
        val mine = (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { if (userId >= 0) it.optInt("user_id", -1) == userId else !it.optBoolean("is_public") }
        val found = mine.firstOrNull { it.optBoolean("is_favorite") }
            ?: mine.firstOrNull { it.optString("name").lowercase() in listOf("favorites", "favourites") }
        return found?.getInt("id")
    }

    fun createFavoriteCollection(base: String, token: String): Int = JSONObject(
        request(base, "/api/collections?is_favorite=true", token, "POST", "name=Favorites", "application/x-www-form-urlencoded")
    ).getInt("id")

    fun collectionRomIds(base: String, token: String, id: Int): Set<Int> {
        val ids = JSONObject(request(base, "/api/collections/$id", token)).getJSONArray("rom_ids")
        return (0 until ids.length()).map { ids.getInt(it) }.toSet()
    }

    /** add = true zet games erbij, false haalt ze eraf. */
    fun changeCollection(base: String, token: String, id: Int, romIds: Collection<Int>, add: Boolean) {
        val body = JSONObject().put("rom_ids", JSONArray(romIds.toList())).toString()
        request(base, "/api/collections/$id/roms", token, if (add) "POST" else "DELETE", body)
    }

    /** Laatst gespeelde games van deze gebruiker, nieuwste eerst. */
    fun recentlyPlayed(base: String, token: String): List<Game> {
        val o = JSONObject(
            request(
                base, "/api/roms?limit=100&order_by=last_played&order_dir=desc&last_played=true" +
                    "&with_char_index=false&with_filter_values=false&with_rom_id_index=false&with_total=false", token
            )
        )
        val items = o.getJSONArray("items")
        val out = ArrayList<Game>()
        for (i in 0 until items.length()) {
            val g = items.getJSONObject(i)
            val played = g.optJSONObject("rom_user")?.optString("last_played", "") ?: ""
            if (played.isBlank() || played == "null") continue
            val name = listOf("name", "fs_name_no_ext").map { g.optString(it, "") }
                .firstOrNull { it.isNotBlank() && it != "null" } ?: "?"
            out.add(Game(g.getInt("id"), name, coverOf(base, g), g.optInt("platform_id", -1)))
        }
        return out
    }

    /** played = true zet "laatst gespeeld" op nu, false haalt de game eruit. */
    fun setLastPlayed(base: String, token: String, romId: Int, played: Boolean) {
        val flag = if (played) "update_last_played" else "remove_last_played"
        request(base, "/api/roms/$romId/props?$flag=true", token, "PUT", "{}")
    }

    /** 0 geen, 1 backlog, 2 playing, 3 finished; uit wat RomM per gebruiker bijhoudt. */
    private fun statusFrom(u: JSONObject?): Int {
        if (u == null) return 0
        return when {
            u.optString("status") in listOf("finished", "completed_100") -> 3
            u.optBoolean("now_playing") -> 2
            u.optBoolean("backlogged") -> 1
            else -> 0
        }
    }

    fun status(base: String, token: String, romId: Int): Int =
        statusFrom(JSONObject(request(base, "/api/roms/$romId", token)).optJSONObject("rom_user"))

    /** Alle games met een status bij deze gebruiker. */
    fun statusGames(base: String, token: String): List<Pair<Game, Int>> {
        val out = ArrayList<Pair<Game, Int>>()
        var offset = 0
        while (offset < 5000) {
            val o = JSONObject(
                request(
                    base, "/api/roms?limit=500&offset=$offset&statuses=now_playing&statuses=backlogged&statuses=finished" +
                        "&statuses=completed_100&statuses_logic=any&with_char_index=false&with_filter_values=false" +
                        "&with_rom_id_index=false&with_total=false", token
                )
            )
            val items = o.getJSONArray("items")
            for (i in 0 until items.length()) {
                val g = items.getJSONObject(i)
                // alleen wat echt een status heeft, ook als de server het filter niet zou kennen
                val s = statusFrom(g.optJSONObject("rom_user"))
                if (s == 0) continue
                val name = listOf("name", "fs_name_no_ext").map { g.optString(it, "") }
                    .firstOrNull { it.isNotBlank() && it != "null" } ?: "?"
                out.add(Game(g.getInt("id"), name, coverOf(base, g), g.optInt("platform_id", -1)) to s)
            }
            if (items.length() < 500) break
            offset += 500
        }
        return out
    }

    fun setStatus(base: String, token: String, romId: Int, status: Int) {
        val body = JSONObject().put("backlogged", status == 1).put("now_playing", status == 2)
            .put("status", if (status == 3) "finished" else JSONObject.NULL)
        request(base, "/api/roms/$romId/props", token, "PUT", body.toString())
    }

    /**
     * Andere games uit dezelfde serie, over alle systemen, met de naam van het systeem.
     * Eerst op de serie of franchise die RomM kent; weet RomM dat niet, dan op het begin van de titel.
     */
    fun series(base: String, token: String, romId: Int, title: String): List<Pair<Game, String>> {
        val own = JSONObject(request(base, "/api/roms/$romId", token))
        val found = LinkedHashMap<Int, Pair<Game, String>>()

        fun nameOf(g: JSONObject) = listOf("name", "fs_name_no_ext").map { g.optString(it, "") }
            .firstOrNull { it.isNotBlank() && it != "null" } ?: "?"
        fun meta(g: JSONObject, key: String): List<String> = strList(g.optJSONObject("metadatum")?.opt(key))

        fun search(query: String, matches: (JSONObject) -> Boolean) {
            val o = JSONObject(
                request(
                    base, "/api/roms?limit=60&order_by=name&$query&with_char_index=false&with_filter_values=false" +
                        "&with_rom_id_index=false&with_total=false", token
                )
            )
            val items = o.getJSONArray("items")
            for (i in 0 until items.length()) {
                val g = items.getJSONObject(i)
                val id = g.getInt("id")
                // controle op de inhoud: kent de server het filter niet, dan krijgen we niet zomaar alles
                if (id == romId || !matches(g)) continue
                val platform = listOf("platform_display_name", "platform_name").map { g.optString(it, "") }
                    .firstOrNull { it.isNotBlank() && it != "null" } ?: ""
                found.getOrPut(id) { Game(id, nameOf(g), coverOf(base, g), g.optInt("platform_id", -1)) to platform }
            }
        }

        fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
        for (key in listOf("collections", "franchises")) for (value in meta(own, key).take(3)) {
            search("$key=${enc(value)}") { value in meta(it, key) }
        }

        if (found.isEmpty()) {
            // "Sonic the Hedgehog 2 (USA)" -> "Sonic the Hedgehog"
            val stem = title.replace(Regex("\\(.*?\\)|\\[.*?]"), "").split(":", " - ")[0].trim()
                .replace(Regex("\\s+(\\d+|II|III|IV|V|VI)$"), "")
            if (stem.length >= 4) search("search_term=${enc(stem)}") {
                val n = nameOf(it)
                n.startsWith(stem, ignoreCase = true) && n.getOrNull(stem.length)?.isLetter() != true
            }
        }

        // dezelfde titel op hetzelfde systeem maar één keer, en niet de game zelf in een andere versie
        val pid = own.optInt("platform_id", -1)
        val seen = hashSetOf("$pid|${title.lowercase()}")
        return found.values.filter { seen.add("${it.first.platformId}|${it.first.name.lowercase()}") }.take(30)
    }

    private fun strList(v: Any?): List<String> = when (v) {
        is JSONArray -> (0 until v.length()).flatMap { strList(v.opt(it)) }
        is JSONObject -> listOf("name", "rating", "title", "value")
            .map { v.optString(it, "") }.firstOrNull { it.isNotBlank() && it != "null" }
            ?.let { listOf(it) } ?: emptyList()
        is String -> if (v.isBlank() || v == "null") emptyList() else listOf(v)
        is Number -> listOf(v.toString())
        else -> emptyList()
    }

    /** Haalt de details van een game op (datum, spelers, leeftijd, makers, beschrijving...). Wat de server niet heeft blijft leeg. */
    fun cover(base: String, token: String, romId: Int): String? =
        coverOf(base, JSONObject(request(base, "/api/roms/$romId", token)))

    fun gameInfo(base: String, token: String, romId: Int): GameInfo {
        val o = JSONObject(request(base, "/api/roms/$romId", token))
        fun s(j: JSONObject, k: String): String = j.optString(k, "").let { if (it == "null") "" else it }
        val metaKeys = listOf("metadatum", "igdb_metadata", "ss_metadata", "moby_metadata", "launchbox_metadata")
        fun pick(key: String): List<String> {
            for (mk in metaKeys) {
                val m = o.optJSONObject(mk) ?: continue
                val l = strList(m.opt(key))
                if (l.isNotEmpty()) return l.distinct()
            }
            return strList(o.opt(key)).distinct()
        }
        val platform = s(o, "platform_display_name").ifBlank { s(o, "platform_name") }
        var summary = s(o, "summary")
        if (summary.isBlank()) for (mk in metaKeys) {
            val m = o.optJSONObject(mk) ?: continue
            summary = s(m, "summary")
            if (summary.isNotBlank()) break
        }
        var t = 0L
        for (mk in metaKeys) {
            val m = o.optJSONObject(mk) ?: continue
            t = m.optLong("first_release_date", 0L)
            if (t > 0) break
        }
        var year = ""
        var date = ""
        if (t > 0) {
            val ms = if (t > 100_000_000_000L) t else t * 1000
            val d = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneOffset.UTC).toLocalDate()
            year = d.year.toString()
            date = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).format(d)
        }
        val bytes = o.optLong("fs_size_bytes", 0L)
        val size = when {
            bytes >= 1048576L -> "%.1f MB".format(bytes / 1048576.0)
            bytes > 0 -> "${(bytes + 1023) / 1024} KB"
            else -> ""
        }
        val players = pick("player_count").joinToString(", ")
        // screenshots en beoordeling (veldnamen niet geverifieerd; wat ontbreekt blijft leeg)
        val shots = ArrayList<String>()
        for (key in listOf("merged_screenshots", "url_screenshots")) {
            val arr = o.optJSONArray(key) ?: continue
            for (i in 0 until arr.length()) pathToUrl(base, arr.optString(i, ""))?.let { shots.add(it) }
            if (shots.isNotEmpty()) break
        }
        var rate = 0.0
        for (mk in metaKeys) {
            val m = o.optJSONObject(mk) ?: continue
            for (k in listOf("total_rating", "aggregated_rating", "average_rating", "rating")) {
                val v = m.optDouble(k, 0.0)
                if (!v.isNaN() && v > 0) { rate = v; break }
            }
            if (rate > 0) break
        }
        if (rate <= 0) rate = o.optDouble("average_rating", 0.0).let { if (it.isNaN()) 0.0 else it }
        val stars = if (rate > 10) rate / 20.0 else rate / 2.0
        val ratingText = if (rate > 0) "★ %.1f / 5".format(java.util.Locale.US, stars.coerceAtMost(5.0)) else ""
        return GameInfo(
            platform, year, date, pick("genres").joinToString(", "), size, summary,
            if (players.isBlank()) "" else "$players players",
            pick("age_ratings").take(4).joinToString(", "),
            pick("developers").joinToString(", "), pick("publishers").joinToString(", "),
            pick("companies").joinToString(", "), ratingText, shots.take(10),
            pathToUrl(base, s(o, "path_manual")) ?: "",
            s(o, "platform_slug"), videoOf(base, o),
            pathToUrl(base, s(o, "path_cover_large")) ?: ""
        )
    }

    /** Filmpje van ScreenScraper, als RomM het bij het scannen heeft opgehaald. */
    private fun videoOf(base: String, o: JSONObject): String {
        val m = o.optJSONObject("ss_metadata") ?: return ""
        for (key in listOf("video_normalized_path", "video_path")) {
            pathToUrl(base, m.optString(key, ""))?.let { return it }
        }
        return ""
    }

    private fun pathToUrl(base: String, v: String): String? {
        if (v.isBlank() || v == "null") return null
        if (v.startsWith("http")) return v
        val p = v.trimStart('/')
        return if (p.startsWith("assets/")) "$base/$p" else "$base/assets/romm/resources/$p"
    }

    private fun coverOf(base: String, g: JSONObject): String? {
        for (key in listOf("path_cover_small", "path_cover_large", "url_cover")) {
            val u = pathToUrl(base, g.optString(key, ""))
            if (u != null) return u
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

    /** Elke app kiest zelf wat er staat zolang een hoesje laadt. */
    var placeholder: (() -> android.graphics.drawable.Drawable)? = null

    /** Haalt een plaatje direct op (alleen vanaf een achtergrond-draad gebruiken), verkleind tot maxPx. */
    fun fetch(url: String?, base: String, token: String?, maxPx: Int): Bitmap? {
        if (url == null) return null
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 15000
            c.readTimeout = 30000
            if (token != null && url.startsWith(base)) c.setRequestProperty("Authorization", "Bearer $token")
            val bmp = if (c.responseCode in 200..299) c.inputStream.use { BitmapFactory.decodeStream(it) } else null
            if (bmp != null && (bmp.width > maxPx || bmp.height > maxPx)) {
                val f = maxPx.toFloat() / maxOf(bmp.width, bmp.height)
                Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt().coerceAtLeast(1), (bmp.height * f).toInt().coerceAtLeast(1), true)
            } else bmp
        } catch (e: Exception) {
            null
        }
    }

    /** Geeft het plaatje aan de terugroepfunctie (meteen als het in het geheugen staat, anders na het ophalen). */
    fun bitmap(url: String?, base: String, token: String?, maxPx: Int = 1200, done: (Bitmap?) -> Unit) {
        if (url == null) { done(null); return }
        // De grootte hoort bij de sleutel: anders krijgt de grote hoes het verkleinde plaatje.
        val key = "$url@$maxPx"
        cache.get(key)?.let { done(it); return }
        pool.execute {
            val bmp = fetch(url, base, token, maxPx)
            main.post {
                if (bmp != null) cache.put(key, bmp)
                done(bmp)
            }
        }
    }

    /** Kiest een levendige hoofdkleur uit een hoesje (donkere, grijze en witte pixels tellen niet mee). */
    fun accentOf(b: Bitmap, fallback: Int): Int {
        val s = Bitmap.createScaledBitmap(b, 24, 32, true)
        val hsv = FloatArray(3)
        var r = 0.0
        var g = 0.0
        var bl = 0.0
        var sum = 0.0
        for (y in 0 until s.height) for (x in 0 until s.width) {
            val px = s.getPixel(x, y)
            android.graphics.Color.colorToHSV(px, hsv)
            if (hsv[1] < 0.3f || hsv[2] < 0.3f) continue
            val w = (hsv[1] * hsv[2]).toDouble()
            r += android.graphics.Color.red(px) * w
            g += android.graphics.Color.green(px) * w
            bl += android.graphics.Color.blue(px) * w
            sum += w
        }
        if (sum < 0.5) return fallback
        val avg = android.graphics.Color.rgb((r / sum).toInt(), (g / sum).toInt(), (bl / sum).toInt())
        android.graphics.Color.colorToHSV(avg, hsv)
        hsv[1] = hsv[1].coerceIn(0.45f, 0.9f)
        hsv[2] = hsv[2].coerceIn(0.75f, 1f)
        return android.graphics.Color.HSVToColor(hsv)
    }

    fun load(view: ImageView, url: String?, base: String, token: String?) {
        view.tag = url
        view.setImageDrawable(null)
        if (view.background is LoadingDrawable) view.background = null
        if (url == null) return
        cache.get(url)?.let { view.setImageBitmap(it); return }
        if (view.background == null) view.background = placeholder?.invoke()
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
                if (view.tag == url) {
                    if (view.background is LoadingDrawable) view.background = null
                    if (bmp != null) {
                        val d = BitmapDrawable(view.resources, bmp)
                        d.alpha = 0
                        view.setImageDrawable(d)
                        android.animation.ValueAnimator.ofInt(0, 255).apply {
                            duration = 240
                            addUpdateListener { d.alpha = it.animatedValue as Int }
                            start()
                        }
                    }
                }
            }
        }
    }
}
