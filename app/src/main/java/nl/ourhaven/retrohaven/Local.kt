package nl.ourhaven.retrohaven

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Favorieten en laatst gespeeld; bewaard op de telefoon zelf. */
object Local {
    private const val MAX_RECENT = 12

    private fun p(c: Context) = c.getSharedPreferences("retro_local", Context.MODE_PRIVATE)

    private fun read(c: Context, key: String): MutableList<Game> {
        val out = ArrayList<Game>()
        try {
            val arr = JSONArray(p(c).getString(key, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val cover = o.optString("cover", "")
                out.add(Game(o.getInt("id"), o.getString("name"), if (cover.isBlank()) null else cover))
            }
        } catch (e: Exception) {
            // kapotte data: opnieuw beginnen
        }
        return out
    }

    private fun write(c: Context, key: String, list: List<Game>) {
        val arr = JSONArray()
        for (g in list) {
            arr.put(JSONObject().put("id", g.id).put("name", g.name).put("cover", g.coverUrl ?: ""))
        }
        p(c).edit().putString(key, arr.toString()).apply()
    }

    fun favorites(c: Context): List<Game> = read(c, "fav")

    fun isFavorite(c: Context, id: Int): Boolean = read(c, "fav").any { it.id == id }

    /** Zet een game aan of uit de favorieten. Geeft terug of het nu een favoriet is. */
    fun toggleFavorite(c: Context, g: Game): Boolean {
        val list = read(c, "fav")
        val i = list.indexOfFirst { it.id == g.id }
        return if (i >= 0) {
            list.removeAt(i)
            write(c, "fav", list)
            false
        } else {
            list.add(0, g)
            write(c, "fav", list)
            true
        }
    }

    fun recent(c: Context): List<Game> = read(c, "recent")

    fun addRecent(c: Context, g: Game) {
        val list = read(c, "recent")
        list.removeAll { it.id == g.id }
        list.add(0, g)
        while (list.size > MAX_RECENT) list.removeAt(list.size - 1)
        write(c, "recent", list)
    }
}
