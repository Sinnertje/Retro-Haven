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

    /** Hoe het spelbeeld op het scherm staat. */
    const val ORIGINAL = 0
    const val STRETCH = 1
    const val COLOR = 2
    const val PICTURE = 3
    const val COVER = 4
    const val ARCADE = 5
    private val SCREENS = arrayOf(
        "Original", "Stretch to fit", "Border: console color", "Border: console picture",
        "Border: game cover", "Border: arcade cabinet"
    )
    fun screen(c: Context): Int = p(c).getInt("screen", ORIGINAL).coerceIn(0, SCREENS.size - 1)

    /** Na hoeveel minuten niets doen de filmpjes beginnen; 0 = uit. */
    fun screensaver(c: Context): Int = p(c).getInt("screensaver", 3)

    private val MINUTES = intArrayOf(1, 3, 5, 0)
    private fun minutesText(m: Int) = if (m == 0) "Off" else if (m == 1) "1 minute" else "$m minutes"

    fun show(a: Activity, platforms: List<Platform>, changed: () -> Unit) {
        val items = arrayOf(
            "Auto save when quitting a game:  " + if (autoSave(a)) "On" else "Off",
            "Screensaver with videos:  " + minutesText(screensaver(a)),
            "Show systems", "Credits",
            "Screen:  " + SCREENS[screen(a)]
        )
        AlertDialog.Builder(a)
            .setTitle("Settings")
            .setItems(items) { _, i ->
                when (i) {
                    0 -> {
                        p(a).edit().putBoolean("auto_save", !autoSave(a)).apply()
                        show(a, platforms, changed)
                    }
                    1 -> screensaverChoice(a, platforms, changed)
                    2 -> systems(a, platforms, changed)
                    3 -> credits(a)
                    else -> screenChoice(a, platforms, changed)
                }
            }
            .setPositiveButton("Close", null)
            .show()
    }

    private fun screenChoice(a: Activity, platforms: List<Platform>, changed: () -> Unit) {
        AlertDialog.Builder(a)
            .setTitle("Screen while playing")
            .setSingleChoiceItems(SCREENS, screen(a)) { d, i ->
                p(a).edit().putInt("screen", i).apply()
                d.dismiss()
                show(a, platforms, changed)
            }
            .show()
    }

    private fun screensaverChoice(a: Activity, platforms: List<Platform>, changed: () -> Unit) {
        AlertDialog.Builder(a)
            .setTitle("Screensaver after")
            .setSingleChoiceItems(MINUTES.map { minutesText(it) }.toTypedArray(), MINUTES.indexOf(screensaver(a))) { d, i ->
                p(a).edit().putInt("screensaver", MINUTES[i]).apply()
                d.dismiss()
                show(a, platforms, changed)
            }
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
