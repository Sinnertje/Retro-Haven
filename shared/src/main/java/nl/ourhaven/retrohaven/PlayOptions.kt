package nl.ourhaven.retrohaven

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Firmware(val id: Int, val name: String)

/** Wat er voor een game te kiezen is, zoals onder Settings op de speelpagina van RomM. */
data class PlayOptions(val slug: String, val cores: List<String>, val bios: List<Firmware>, val userId: Int, val romName: String)

/**
 * Emulator (core) en BIOS per game. RomM leest deze keuzes uit de browseropslag van zijn speelpagina;
 * de app vult die vooraf in. Geen eigen keuze = RomM beslist, behalve de BIOS die op regio wordt gekozen.
 */
object Play {
    private fun p(c: Context) = c.getSharedPreferences("retro_local", Context.MODE_PRIVATE)

    fun core(c: Context, romId: Int): String? = p(c).getString("core_$romId", null)
    fun setCore(c: Context, romId: Int, core: String?) {
        p(c).edit().apply { if (core == null) remove("core_$romId") else putString("core_$romId", core) }.apply()
    }

    /** Vaste emulator voor alle games van een systeem (bijvoorbeeld fbneo voor Arcade). */
    fun systemCore(c: Context, slug: String): String? = p(c).getString("coredef_$slug", null)
    fun setSystemCore(c: Context, slug: String, core: String?) {
        p(c).edit().apply { if (core == null) remove("coredef_$slug") else putString("coredef_$slug", core) }.apply()
    }

    /** 0 = automatisch. */
    fun bios(c: Context, romId: Int): Int = p(c).getInt("bios_$romId", 0)
    fun setBios(c: Context, romId: Int, id: Int) {
        p(c).edit().apply { if (id == 0) remove("bios_$romId") else putInt("bios_$romId", id) }.apply()
    }

    /** Haalt de keuzes op. Elk onderdeel mag mislukken; dan blijft die lijst leeg. */
    fun load(base: String, token: String, romId: Int): PlayOptions? {
        val rom = try { JSONObject(Api.request(base, "/api/roms/$romId", token)) } catch (e: Exception) { return null }
        val slug = rom.optString("platform_slug")
        val pid = rom.optInt("platform_id", -1)
        val name = rom.optString("fs_name", rom.optString("name"))
        val cores = try {
            val map = JSONObject(Api.request(base, "/api/heartbeat", token)).getJSONObject("EMULATION").getJSONObject("EJS_CORES")
            val a = map.optJSONArray(slug.lowercase()) ?: JSONArray()
            (0 until a.length()).map { a.getString(it) }
        } catch (e: Exception) { emptyList() }
        val bios = try {
            val a = JSONArray(Api.request(base, "/api/firmware?platform_id=$pid", token))
            (0 until a.length()).map { a.getJSONObject(it) }
                .filter { !it.optBoolean("missing_from_fs") }
                .map { Firmware(it.getInt("id"), it.getString("file_name")) }
        } catch (e: Exception) { emptyList() }
        val user = try { JSONObject(Api.request(base, "/api/users/me", token)).getInt("id") } catch (e: Exception) { -1 }
        return PlayOptions(slug, cores, bios, user, name)
    }

    /** De BIOS die bij de regio in de bestandsnaam hoort, zoals (U) of (Europe) bij bios_CD_U.bin. */
    fun regionBios(o: PlayOptions): Firmware? {
        val n = o.romName
        fun has(re: String) = Regex(re, RegexOption.IGNORE_CASE).containsMatchIn(n)
        val region = when {
            has("\\((U|USA|US)[,)]") -> "U"
            has("\\((E|Europe|EU)[,)]") -> "E"
            has("\\((J|Japan|JP)[,)]") -> "J"
            else -> return null
        }
        return o.bios.firstOrNull { Regex("bios_CD_$region\\.", RegexOption.IGNORE_CASE).containsMatchIn(it.name) }
    }

    /** De gekozen emulator: die van de state, anders van de game, anders van het systeem. Null = RomM beslist. */
    fun chosenCore(c: Context, romId: Int, o: PlayOptions, forcedCore: String? = null): String? =
        forcedCore?.takeIf { it in o.cores } ?: core(c, romId)?.takeIf { it in o.cores } ?: systemCore(c, o.slug)?.takeIf { it in o.cores }

    /** JavaScript dat de keuzes in de opslag van de RomM-pagina zet; geeft 'changed' als er iets veranderde. */
    fun script(c: Context, romId: Int, o: PlayOptions, forcedCore: String? = null): String? {
        val values = JSONObject()
        // Eigen keuze van de game gaat voor, anders de vaste emulator van het systeem.
        val core = chosenCore(c, romId, o, forcedCore)
        if (core != null) {
            values.put("player:$romId:core", core)
            values.put("player:${o.slug}:core", core)
        }
        val own = o.bios.firstOrNull { it.id == bios(c, romId) }
        val pick = own ?: regionBios(o)
        if (pick != null) values.put("player:${o.slug}:bios_id", pick.id.toString())
        if (values.length() == 0) return null
        return """
            (function(values, uid) {
              try {
                var changed = false;
                var users = uid >= 0 ? ['user:' + uid + ':'] : [];
                for (var i = 0; i < localStorage.length; i++) {
                  var m = /^user:\d+:/.exec(localStorage.key(i));
                  if (uid < 0 && m && users.indexOf(m[0]) < 0) users.push(m[0]);
                }
                if (!users.length) users = [''];
                // Leest RomM de keuze voordat hij weet wie er is ingelogd, dan kijkt hij zonder voorvoegsel.
                if (users.indexOf('') < 0) for (var u in values) localStorage.setItem(u, values[u]);
                users.forEach(function(prefix) {
                  for (var k in values) {
                    if (localStorage.getItem(prefix + k) !== values[k]) { localStorage.setItem(prefix + k, values[k]); changed = true; }
                  }
                });
                return changed ? 'changed' : 'same';
              } catch (e) { return 'error'; }
            })($values, ${o.userId});
        """.trimIndent()
    }
}
