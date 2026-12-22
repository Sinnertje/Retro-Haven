package nl.ourhaven.retrohaven.tv

import android.app.Activity
import android.content.Context
import androidx.appcompat.app.AlertDialog
import nl.ourhaven.retrohaven.Platform

/** Instellingen van de TV-app, te openen vanuit het linkermenu. */
object Settings {
    private fun p(c: Context) = c.getSharedPreferences("tv_settings", Context.MODE_PRIVATE)

    /** Bij het afsluiten van een game zelf een save state maken. */
    fun autoSave(c: Context): Boolean = p(c).getBoolean("auto_save", true)

    fun show(a: Activity, platforms: List<Platform>, changed: () -> Unit) {
        AlertDialog.Builder(a)
            .setTitle("Settings")
            .setMultiChoiceItems(arrayOf("Auto save when quitting a game"), booleanArrayOf(autoSave(a))) { _, _, on ->
                p(a).edit().putBoolean("auto_save", on).apply()
            }
            .setPositiveButton("Close", null)
            .setNeutralButton("Credits") { _, _ -> credits(a) }
            .setNegativeButton("Systems") { _, _ -> systems(a, platforms, changed) }
            .show()
    }

    /** Aangevinkt = zichtbaar. */
    private fun systems(a: Activity, platforms: List<Platform>, changed: () -> Unit) {
        val off = Hidden.slugs(a)
        val on = BooleanArray(platforms.size) { platforms[it].slug !in off }
        AlertDialog.Builder(a)
            .setTitle("Show systems")
            .setMultiChoiceItems(platforms.map { it.name }.toTypedArray(), on) { _, i, checked -> on[i] = checked }
            .setPositiveButton("Save") { _, _ ->
                // Keuzes voor systemen die nu niet op de server staan blijven zoals ze waren.
                val slugs = HashSet(off)
                platforms.forEachIndexed { i, p -> if (on[i]) slugs.remove(p.slug) else slugs.add(p.slug) }
                Hidden.setSlugs(a, slugs)
                changed()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun credits(a: Activity) {
        AlertDialog.Builder(a)
            .setTitle("Credits")
            .setMessage(
                "System artwork: Art Book Next for ES-DE by anthonycaccese.\n" +
                    "Outline System Artwork by Joppa Fallston, inspired by denizonm.\n" +
                    "License: CC BY-NC-SA 2.0 (non-commercial). Images resized.\n\n" +
                    "Full screen system pictures (loaded from your own server): Colorfully Details by Jamesinorbit and Viking."
            )
            .setPositiveButton("Close", null)
            .show()
    }
}
