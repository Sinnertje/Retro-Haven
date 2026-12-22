package nl.ourhaven.retrohaven.tv

import android.content.Context
import nl.ourhaven.retrohaven.Game
import nl.ourhaven.retrohaven.Platform

/** Systemen die op tv te traag zijn of niet starten; de tv-app laat ze nergens zien. */
object Hidden {
    private val SLUGS = setOf("psx", "ps", "n64", "saturn", "jaguar", "nds", "sega32", "sega32x", "sg1000", "sg-1000")

    private fun p(c: Context) = c.getSharedPreferences("tv_hidden", Context.MODE_PRIVATE)
    private fun ids(c: Context): Set<String> = p(c).getStringSet("ids", null) ?: emptySet()

    /** Geeft de zichtbare systemen en onthoudt de nummers van de verborgen, voor de gamelijsten. */
    fun platforms(c: Context, all: List<Platform>): List<Platform> {
        val (hidden, shown) = all.partition { it.slug in SLUGS }
        p(c).edit().putStringSet("ids", hidden.map { it.id.toString() }.toSet()).apply()
        return shown
    }

    fun games(c: Context, list: List<Game>): List<Game> {
        val ids = ids(c)
        return list.filter { it.platformId.toString() !in ids }
    }
}
