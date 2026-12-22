package nl.ourhaven.retrohaven

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Favorieten, laatst gespeeld en status staan op het toestel en lopen gelijk met RomM (zie FavSync); de rest blijft hier. */
object Local {
    private const val MAX_RECENT = 12
    /** Totaal onthouden; per systeem blijven er MAX_RECENT, zodat het ene systeem het andere niet verdringt. */
    private const val MAX_STORED = 240

    private fun p(c: Context) = c.getSharedPreferences("retro_local", Context.MODE_PRIVATE)

    private fun read(c: Context, key: String): MutableList<Game> {
        val out = ArrayList<Game>()
        try {
            val arr = JSONArray(p(c).getString(key, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val cover = o.optString("cover", "")
                out.add(Game(o.getInt("id"), o.getString("name"), if (cover.isBlank()) null else cover, o.optInt("pid", -1)))
            }
        } catch (e: Exception) {
            // kapotte data: opnieuw beginnen
        }
        return out
    }

    private fun write(c: Context, key: String, list: List<Game>) {
        val arr = JSONArray()
        for (g in list) {
            arr.put(JSONObject().put("id", g.id).put("name", g.name).put("cover", g.coverUrl ?: "").put("pid", g.platformId))
        }
        p(c).edit().putString(key, arr.toString()).apply()
    }

    fun favorites(c: Context): List<Game> = read(c, "fav")

    fun isFavorite(c: Context, id: Int): Boolean = read(c, "fav").any { it.id == id }

    /** Zet een game aan of uit de favorieten. Geeft terug of het nu een favoriet is. */
    fun toggleFavorite(c: Context, g: Game): Boolean {
        val now = synchronized(this) {
            val list = read(c, "fav")
            val add = !list.removeAll { it.id == g.id }
            if (add) list.add(0, g)
            write(c, "fav", list)
            queue(c, "fav_pending", g.id, add)
            add
        }
        FavSync.sync(c)
        return now
    }

    // ---------- favorieten gelijk houden met de server ----------

    /** Wijzigingen die nog naar de server moeten: game-id -> erbij (true) of eraf (false). */
    private fun pending(c: Context, key: String): MutableMap<Int, Boolean> {
        val out = LinkedHashMap<Int, Boolean>()
        try {
            val o = JSONObject(p(c).getString(key, "{}") ?: "{}")
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k.toInt()] = o.getBoolean(k)
            }
        } catch (e: Exception) {
            // kapotte data: niets te versturen
        }
        return out
    }

    private fun setPending(c: Context, key: String, m: Map<Int, Boolean>) {
        val o = JSONObject()
        for ((k, v) in m) o.put(k.toString(), v)
        p(c).edit().putString(key, o.toString()).apply()
    }

    private fun queue(c: Context, key: String, id: Int, add: Boolean) {
        val m = pending(c, key)
        m[id] = add
        setPending(c, key, m)
    }

    fun favPending(c: Context): Map<Int, Boolean> = pending(c, "fav_pending")

    fun recentPending(c: Context): Map<Int, Boolean> = pending(c, "recent_pending")

    /** Van welke gebruiker de favorieten op dit toestel zijn (null = nog nooit gelijkgezet). */
    fun favUser(c: Context): String? = p(c).getString("fav_user", null)

    /**
     * Onthoudt de gebruiker. Waren de favorieten nog nooit gelijkgezet, dan gaan ze allemaal mee naar de server;
     * waren ze van iemand anders, dan beginnen we leeg.
     */
    fun setFavUser(c: Context, user: String) = synchronized(this) {
        val old = favUser(c)
        if (old == null) queueAllFavorites(c)
        else if (old != user) {
            write(c, "fav", emptyList())
            setPending(c, "fav_pending", emptyMap())
            write(c, "recent", emptyList())
            setPending(c, "recent_pending", emptyMap())
            p(c).edit().remove("status").apply()
            setPending(c, "status_pending", emptyMap())
        }
        p(c).edit().putString("fav_user", user).apply()
    }

    /** Zet alle favorieten van dit toestel klaar om (opnieuw) te versturen. */
    fun queueAllFavorites(c: Context) = synchronized(this) {
        val pending = pending(c, "fav_pending")
        for (g in read(c, "fav")) if (g.id !in pending) pending[g.id] = true
        setPending(c, "fav_pending", pending)
    }

    /** Haalt verstuurde wijzigingen uit de wachtrij, behalve wat intussen weer is omgezet. */
    fun favSent(c: Context, sent: Map<Int, Boolean>) = dequeue(c, "fav_pending", sent)

    fun recentSent(c: Context, sent: Map<Int, Boolean>) = dequeue(c, "recent_pending", sent)

    private fun dequeue(c: Context, key: String, sent: Map<Int, Boolean>): Unit = synchronized(this) {
        val m = pending(c, key)
        for ((id, add) in sent) if (m[id] == add) m.remove(id)
        setPending(c, key, m)
    }

    /** Neemt de lijst van de server over. Geeft terug of er iets veranderde. */
    fun mergeFavorites(c: Context, remote: Set<Int>, fetched: List<Game>): Boolean = synchronized(this) {
        val pending = favPending(c)
        val old = read(c, "fav")
        val keep = old.filter { pending[it.id] ?: (it.id in remote) }
        val have = keep.map { it.id }.toHashSet()
        val new = fetched.filter { it.id !in have && pending[it.id] != false }
        val list = new + keep
        if (list.map { it.id } == old.map { it.id }) return@synchronized false
        write(c, "fav", list)
        true
    }

    /** Eén keer: wat alleen op dit toestel stond gaat mee naar de server, oudste eerst zodat de volgorde klopt. */
    fun queueOldRecent(c: Context, onServer: Set<Int>): Unit = synchronized(this) {
        if (p(c).getBoolean("recent_synced", false)) return@synchronized
        for (g in read(c, "recent").asReversed()) if (g.id !in onServer) queue(c, "recent_pending", g.id, true)
        p(c).edit().putBoolean("recent_synced", true).apply()
    }

    /** Neemt "laatst gespeeld" van de server over. Geeft terug of er iets veranderde. */
    fun mergeRecent(c: Context, remote: List<Game>): Boolean = synchronized(this) {
        val waiting = pending(c, "recent_pending")
        val old = read(c, "recent")
        // nog niet verstuurd: blijft bovenaan staan
        val unsent = old.filter { waiting[it.id] == true }
        val have = unsent.map { it.id }.toHashSet()
        val list = trimRecent(unsent + remote.filter { it.id !in have && waiting[it.id] != false })
        if (list.map { it.id to it.coverUrl } == old.map { it.id to it.coverUrl }) return@synchronized false
        write(c, "recent", list)
        true
    }

    private fun trimRecent(games: List<Game>): List<Game> {
        val perSystem = HashMap<Int, Int>()
        return games.filter { g ->
            val n = (perSystem[g.platformId] ?: 0) + 1
            perSystem[g.platformId] = n
            n <= MAX_RECENT
        }.take(MAX_STORED)
    }

    fun recent(c: Context): List<Game> = read(c, "recent").take(MAX_RECENT)

    /** Laatst gespeeld op een systeem. */
    fun recentFor(c: Context, platformId: Int): List<Game> = read(c, "recent").filter { it.platformId == platformId }

    fun addRecent(c: Context, g: Game) {
        synchronized(this) {
            val list = read(c, "recent")
            list.removeAll { it.id == g.id }
            list.add(0, g)
            write(c, "recent", trimRecent(list))
            queue(c, "recent_pending", g.id, true)
        }
        FavSync.sync(c)
    }

    /** Zet een (nieuwe) hoes bij een onthouden game, zonder de volgorde te veranderen. */
    fun setCover(c: Context, id: Int, url: String) = synchronized(this) {
        for (key in listOf("recent", "fav")) {
            val list = read(c, key)
            if (list.none { it.id == id }) continue
            write(c, key, list.map { if (it.id == id) it.copy(coverUrl = url) else it })
        }
    }

    fun removeRecent(c: Context, id: Int) {
        synchronized(this) {
            val list = read(c, "recent")
            list.removeAll { it.id == id }
            write(c, "recent", list)
            queue(c, "recent_pending", id, false)
        }
        FavSync.sync(c)
    }

    /** Onthoudt van welke games er een bewaarstand op de server staat (voor het 💾-icoontje). */
    fun saveIds(c: Context): Set<Int> =
        (p(c).getStringSet("saves", emptySet()) ?: emptySet()).mapNotNull { it.toIntOrNull() }.toSet()

    fun hasSave(c: Context, id: Int): Boolean = saveIds(c).contains(id)

    fun setHasSave(c: Context, id: Int, value: Boolean) {
        val set = HashSet<String>(p(c).getStringSet("saves", emptySet()) ?: emptySet())
        if (value) set.add(id.toString()) else set.remove(id.toString())
        p(c).edit().putStringSet("saves", set).apply()
    }

    /** Systemen die de gebruiker op deze telefoon heeft verborgen. */
    fun hiddenPlatforms(c: Context): Set<Int> =
        (p(c).getStringSet("hidden_platforms", emptySet()) ?: emptySet()).mapNotNull { it.toIntOrNull() }.toSet()

    fun setHiddenPlatforms(c: Context, ids: Set<Int>) {
        p(c).edit().putStringSet("hidden_platforms", ids.map { it.toString() }.toSet()).apply()
    }

    // ---------- speeltijd (alleen op deze telefoon) ----------

    private fun readPlay(c: Context): JSONObject =
        try { JSONObject(p(c).getString("playtime", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    /** Telt speeltijd op bij een game (onder 10 seconden telt niet mee). */
    fun addPlayTime(c: Context, g: Game, ms: Long) {
        if (ms < 10_000) return
        val o = readPlay(c)
        val key = g.id.toString()
        val old = o.optJSONObject(key)
        val total = (old?.optLong("ms", 0L) ?: 0L) + ms
        val years = old?.optJSONObject("y") ?: JSONObject()
        val yk = java.time.Year.now().value.toString()
        years.put(yk, years.optLong(yk, 0L) + ms)
        o.put(
            key,
            JSONObject().put("id", g.id).put("name", g.name).put("cover", g.coverUrl ?: "").put("pid", g.platformId)
                .put("ms", total).put("y", years)
        )
        p(c).edit().putString("playtime", o.toString()).apply()
        markDay(c)
    }

    // ---------- dagen waarop je speelde (voor "op rij"-prestaties) ----------

    private fun markDay(c: Context) {
        val today = java.time.LocalDate.now().toString()
        val set = HashSet<String>(p(c).getStringSet("days", emptySet()) ?: emptySet())
        if (set.add(today)) p(c).edit().putStringSet("days", set).apply()
    }

    /** Aantal dagen op rij dat je speelde, tot en met vandaag (of gisteren, als je vandaag nog niet speelde). */
    fun currentStreak(c: Context): Int {
        val set = p(c).getStringSet("days", emptySet()) ?: emptySet()
        var d = java.time.LocalDate.now()
        if (!set.contains(d.toString())) d = d.minusDays(1)
        var n = 0
        while (set.contains(d.toString())) {
            n++
            d = d.minusDays(1)
        }
        return n
    }

    fun bestStreak(c: Context): Int {
        val days = (p(c).getStringSet("days", emptySet()) ?: emptySet()).mapNotNull {
            try { java.time.LocalDate.parse(it) } catch (e: Exception) { null }
        }.sorted()
        var best = 0
        var run = 0
        var prev: java.time.LocalDate? = null
        for (d in days) {
            run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
            if (run > best) best = run
            prev = d
        }
        return best
    }

    // ---------- behaalde prestaties ----------

    fun unlocked(c: Context): Set<String> = p(c).getStringSet("ach", emptySet()) ?: emptySet()

    fun unlock(c: Context, id: String) {
        val set = HashSet<String>(unlocked(c))
        set.add(id)
        p(c).edit().putStringSet("ach", set).apply()
    }

    /** Alle games met speeltijd, meest gespeeld eerst. */
    fun playTimes(c: Context): List<Pair<Game, Long>> {
        val o = readPlay(c)
        val out = ArrayList<Pair<Game, Long>>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val e = o.optJSONObject(keys.next()) ?: continue
            val cover = e.optString("cover", "")
            out.add(Game(e.optInt("id"), e.optString("name"), if (cover.isBlank()) null else cover, e.optInt("pid", -1)) to e.optLong("ms", 0L))
        }
        return out.sortedByDescending { it.second }
    }

    fun resetPlayTime(c: Context, id: Int) {
        val o = readPlay(c)
        o.remove(id.toString())
        p(c).edit().putString("playtime", o.toString()).apply()
    }

    /** Speeltijd van dit jaar (telt pas mee vanaf de versie die dit bijhoudt). */
    fun playTimeThisYear(c: Context): Long {
        val o = readPlay(c)
        val yk = java.time.Year.now().value.toString()
        var sum = 0L
        val keys = o.keys()
        while (keys.hasNext()) sum += o.optJSONObject(keys.next())?.optJSONObject("y")?.optLong(yk, 0L) ?: 0L
        return sum
    }

    // ---------- status per game: 1 backlog, 2 playing, 3 finished ----------

    private fun readStatus(c: Context): JSONObject =
        try { JSONObject(p(c).getString("status", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    fun statusOf(c: Context, id: Int): Int = readStatus(c).optJSONObject(id.toString())?.optInt("s", 0) ?: 0

    /** auto = door de app zelf gezet bij het spelen; dat overschrijft nooit een status die al op de server staat. */
    fun setStatus(c: Context, g: Game, s: Int, auto: Boolean = false) {
        synchronized(this) {
            val o = readStatus(c)
            if (s == 0) o.remove(g.id.toString()) else o.put(g.id.toString(), statusEntry(g, s))
            p(c).edit().putString("status", o.toString()).apply()
            queue(c, "status_pending", g.id, !auto)
        }
        FavSync.sync(c)
    }

    private fun statusEntry(g: Game, s: Int) =
        JSONObject().put("id", g.id).put("name", g.name).put("cover", g.coverUrl ?: "").put("pid", g.platformId).put("s", s)

    /** Te versturen statussen: game-id -> zelf gekozen (true) of automatisch (false). */
    fun statusPending(c: Context): Map<Int, Boolean> = pending(c, "status_pending")

    fun statusSent(c: Context, id: Int, status: Int): Unit = synchronized(this) {
        // intussen weer veranderd? dan blijft hij in de wachtrij
        if (statusOf(c, id) != status) return@synchronized
        val m = pending(c, "status_pending")
        m.remove(id)
        setPending(c, "status_pending", m)
    }

    /** Eén keer: wat alleen op dit toestel stond gaat mee. "Playing" kan vanzelf gezet zijn, dus dat wint niet van de server. */
    fun queueOldStatus(c: Context): Unit = synchronized(this) {
        if (p(c).getBoolean("status_synced", false)) return@synchronized
        for ((id, s) in statusMap(c)) if (id !in pending(c, "status_pending")) queue(c, "status_pending", id, s != 2)
        p(c).edit().putBoolean("status_synced", true).apply()
    }

    /** Neemt de statussen van de server over. Geeft terug of er iets veranderde. */
    fun mergeStatus(c: Context, remote: List<Pair<Game, Int>>): Boolean = synchronized(this) {
        val waiting = pending(c, "status_pending")
        val old = readStatus(c)
        val before = statusMap(c)
        val o = JSONObject()
        for ((g, s) in remote) if (g.id !in waiting) o.put(g.id.toString(), statusEntry(g, s))
        for (id in waiting.keys) old.optJSONObject(id.toString())?.let { o.put(id.toString(), it) }
        p(c).edit().putString("status", o.toString()).apply()
        statusMap(c) != before
    }

    fun statusMap(c: Context): Map<Int, Int> {
        val o = readStatus(c)
        val out = HashMap<Int, Int>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val e = o.optJSONObject(keys.next()) ?: continue
            out[e.optInt("id")] = e.optInt("s", 0)
        }
        return out
    }

    fun statusGames(c: Context, s: Int): List<Game> {
        val o = readStatus(c)
        val out = ArrayList<Game>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val e = o.optJSONObject(keys.next()) ?: continue
            if (e.optInt("s", 0) != s) continue
            val cover = e.optString("cover", "")
            out.add(Game(e.optInt("id"), e.optString("name"), if (cover.isBlank()) null else cover, e.optInt("pid", -1)))
        }
        return out
    }

    fun playTimeOf(c: Context, id: Int): Long = readPlay(c).optJSONObject(id.toString())?.optLong("ms", 0L) ?: 0L

    fun formatTime(ms: Long): String {
        val min = ms / 60_000
        return if (min < 60) "${maxOf(min, 1)} min" else "${min / 60} h ${min % 60} min"
    }

    // ---------- kleine instellingen ----------

    fun getInt(c: Context, key: String, def: Int): Int = p(c).getInt(key, def)

    // ---------- eigen controller per systeem ----------

    /** 0 = knoppen van RomM, 1 = eigen controller, 2 = eigen controller gespiegeld. Per systeem, anders de keuze voor alle systemen. */
    fun padMode(c: Context, platformId: Int): Int = p(c).getInt("pad_$platformId", p(c).getInt("pad_all", 0))

    fun setPadMode(c: Context, platformId: Int, mode: Int) {
        p(c).edit().putInt("pad_$platformId", mode).apply()
    }

    /** Zet één keuze voor alle systemen en vergeet de keuzes per systeem. */
    fun setPadModeAll(c: Context, mode: Int) {
        val e = p(c).edit()
        for (k in p(c).all.keys) if (k.startsWith("pad_")) e.remove(k)
        e.putInt("pad_all", mode).apply()
    }

    /** Hoe je beweegt: 0 = kruis, 1 = duimstick, 2 = zwevende duimstick. Per systeem, anders de keuze voor alle systemen. */
    fun padMove(c: Context, platformId: Int, standard: Int = 0): Int = p(c).getInt("padmove_$platformId", p(c).getInt("padmove_all", standard))

    fun setPadMove(c: Context, platformId: Int, mode: Int) {
        p(c).edit().putInt("padmove_$platformId", mode).apply()
    }

    fun setPadMoveAll(c: Context, mode: Int) {
        val e = p(c).edit()
        for (k in p(c).all.keys) if (k.startsWith("padmove_")) e.remove(k)
        e.putInt("padmove_all", mode).apply()
    }

    /** Eigen indeling van de controller. Eerst die van deze game, anders die van het systeem. orient is "l" (liggend) of "p" (rechtop). */
    fun padLayout(c: Context, romId: Int, platformId: Int, orient: String): String? =
        p(c).getString("padlay_g${romId}_$orient", null) ?: p(c).getString("padlay_s${platformId}_$orient", null)

    fun hasGameLayout(c: Context, romId: Int, orient: String): Boolean = p(c).contains("padlay_g${romId}_$orient")

    /** scope is "g<romId>" voor een game of "s<platformId>" voor een systeem. */
    fun savePadLayout(c: Context, scope: String, orient: String, json: String) {
        p(c).edit().putString("padlay_${scope}_$orient", json).apply()
    }

    fun clearPadLayout(c: Context, scope: String, orient: String) {
        p(c).edit().remove("padlay_${scope}_$orient").apply()
    }

    /** Onthoudt welk soort controller bij een systeem hoort ("" = geen eigen controller beschikbaar). */
    fun padKind(c: Context, platformId: Int): String? = p(c).getString("pk2_$platformId", null)

    fun setPadKind(c: Context, platformId: Int, kind: String) {
        p(c).edit().putString("pk2_$platformId", kind).apply()
    }

    fun setInt(c: Context, key: String, value: Int) {
        p(c).edit().putInt(key, value).apply()
    }
}
