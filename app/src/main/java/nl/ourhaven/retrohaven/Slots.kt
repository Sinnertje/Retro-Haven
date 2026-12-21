package nl.ourhaven.retrohaven

import android.content.Context
import java.io.File

/** Snelle opslagplekken (3 per game) op de telefoon zelf. */
object Slots {
    const val CHUNK = 393216

    fun dir(c: Context): File = File(c.filesDir, "slots").also { it.mkdirs() }

    fun state(c: Context, rom: Int, n: Int) = File(dir(c), "${rom}_$n.state")

    fun thumb(c: Context, rom: Int, n: Int) = File(dir(c), "${rom}_$n.jpg")

    fun tmp(c: Context, rom: Int, n: Int) = File(dir(c), "${rom}_$n.tmp")

    /** Tijdstip van opslaan, of 0 als de plek leeg is. */
    fun time(c: Context, rom: Int, n: Int): Long {
        val f = state(c, rom, n)
        return if (f.exists() && f.length() > 0) f.lastModified() else 0L
    }
}
