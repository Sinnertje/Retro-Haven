package nl.ourhaven.retrohaven.tv

import android.content.Context
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Platform

/**
 * Systemen die de tv-app nergens laat zien. Te kiezen onder Instellingen > Systems;
 * standaard uit: wat op tv te traag is of niet start.
 */
object Hidden {
    private val DEFAULT = setOf("psx", "ps", "n64", "saturn", "jaguar", "nds", "sega32", "sega32x", "sg1000", "sg-1000")

    private fun p(c: Context) = c.getSharedPreferences("tv_hidden", Context.MODE_PRIVATE)
    fun slugs(c: Context): Set<String> = p(c).getStringSet("slugs", null) ?: DEFAULT
    fun setSlugs(c: Context, slugs: Set<String>) {
        p(c).edit().putStringSet("slugs", HashSet(slugs)).apply()
    }

    private fun ids(c: Context): Set<String> = p(c).getStringSet("ids", null) ?: emptySet()

    /** Geeft de zichtbare systemen en onthoudt de nummers van de verborgen, voor de gamelijsten. */
    fun platforms(c: Context, all: List<Platform>): List<Platform> {
        val off = slugs(c)
        val (hidden, shown) = all.partition { it.slug in off }
        p(c).edit().putStringSet("ids", hidden.map { it.id.toString() }.toSet()).apply()
        return shown
    }

    fun games(c: Context, list: List<Game>): List<Game> {
        val ids = ids(c)
        return list.filter { it.platformId.toString() !in ids }
    }
}
