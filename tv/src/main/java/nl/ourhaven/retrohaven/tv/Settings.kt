package nl.ourhaven.retrohaven.tv

import android.app.Activity
import android.content.Context
import androidx.appcompat.app.AlertDialog

/** Instellingen van de TV-app, te openen vanuit het linkermenu. */
object Settings {
    private fun p(c: Context) = c.getSharedPreferences("tv_settings", Context.MODE_PRIVATE)

    /** Bij het afsluiten van een game zelf een save state maken. */
    fun autoSave(c: Context): Boolean = p(c).getBoolean("auto_save", true)

    fun show(a: Activity) {
        AlertDialog.Builder(a)
            .setTitle("Settings")
            .setMultiChoiceItems(arrayOf("Auto save when quitting a game"), booleanArrayOf(autoSave(a))) { _, _, on ->
                p(a).edit().putBoolean("auto_save", on).apply()
            }
            .setPositiveButton("Close", null)
            .setNeutralButton("Credits") { _, _ -> credits(a) }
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
