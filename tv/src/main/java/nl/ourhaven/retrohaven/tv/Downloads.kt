package nl.ourhaven.retrohaven.tv

import android.app.Activity
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.InputStream

/**
 * De gedownloade games. De app bewaart ze zelf als bestand: de opslag van de speler in de webpagina
 * bleek grote games op de tv niet te onthouden.
 */
object Downloads {
    private const val MAX = 2L * 1024 * 1024 * 1024
    /** Zoveel ruimte blijft altijd vrij op het apparaat. */
    private const val SPARE = 500L * 1024 * 1024

    private fun dir(c: Context) = File(c.filesDir, "games").apply { mkdirs() }

    /** Het bestand voor deze download; bij een ander adres (ander bestand) hoort een andere naam. */
    fun file(c: Context, romId: Int, address: String) = File(dir(c), "${romId}_${Integer.toHexString(address.hashCode())}.rom")

    /** Leest de download door en schrijft hem meteen weg; alleen een complete download blijft bewaard. */
    fun keep(c: Context, source: InputStream, target: File, size: Long): InputStream {
        if (size <= 0 || size > MAX || dir(c).usableSpace < size + SPARE) return source
        val part = File(target.path + "." + System.nanoTime() + ".part")
        val out = try { FileOutputStream(part) } catch (e: Exception) { return source }
        return object : FilterInputStream(source) {
            private var written = 0L
            private var done = false

            override fun read(): Int {
                val one = ByteArray(1)
                val n = read(one, 0, 1)
                return if (n <= 0) -1 else one[0].toInt() and 0xff
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = super.read(b, off, len)
                if (n > 0 && !done) {
                    try {
                        out.write(b, off, n)
                        written += n
                    } catch (e: Exception) {
                        finish()
                    }
                }
                if (n < 0 || written >= size) finish()
                return n
            }

            override fun skip(n: Long): Long = 0L

            override fun markSupported() = false

            override fun close() {
                finish()
                super.close()
            }

            @Synchronized
            private fun finish() {
                if (done) return
                done = true
                try { out.close() } catch (e: Exception) {}
                if (written == size && part.renameTo(target)) trim(c, target) else part.delete()
            }
        }
    }

    /** Boven de grens gaat de game die het langst niet gespeeld is weg. */
    private fun trim(c: Context, now: File) {
        val all = dir(c).listFiles { f -> f.name.endsWith(".rom") } ?: return
        var used = all.sumOf { it.length() }
        for (f in all.sortedBy { it.lastModified() }) {
            if (used <= MAX) break
            if (f == now) continue
            val size = f.length()
            if (f.delete()) used -= size
        }
    }

    /** Venster met wat er in gebruik is. */
    fun show(a: Activity) {
        val files = dir(a).listFiles { f -> f.name.endsWith(".rom") } ?: emptyArray()
        val mb = files.sumOf { it.length() } / 1048576
        val menu = SideMenu(a, "Downloaded games", "${files.size} games, $mb MB of ${MAX / 1048576} MB")
        menu.info(
            "When it's full, the game you haven't played for the longest time is removed. Save states stay on the server.\n\n" +
                "Game not starting anymore? Use Reset player."
        )
        menu.row("quit", "Close") { menu.dismiss() }
        menu.row("trash", "Delete games") {
            dir(a).deleteRecursively()
            Toast.makeText(a, "Downloads deleted", Toast.LENGTH_SHORT).show()
            menu.dismiss()
        }
        menu.row("restart", "Reset player") {
            menu.dismiss()
            confirmReset(a)
        }
        menu.show()
    }

    /** Wist alles wat de speler zelf bewaart. Koppeling, favorieten en speeltijd staan in de app en blijven. */
    private fun confirmReset(a: Activity) {
        val menu = SideMenu(a, "Reset player?")
        menu.info(
            "Removes downloaded games, emulator settings and saves that are only on this TV. " +
                "Pairing, favorites and play time stay. Saves on the server stay."
        )
        menu.row("quit", "Cancel") { menu.dismiss() }
        menu.row("trash", "Reset") {
            WebStorage.getInstance().deleteAllData()
            CookieManager.getInstance().removeAllCookies(null)
            WebView(a).apply {
                clearCache(true)
                destroy()
            }
            dir(a).deleteRecursively()
            Toast.makeText(a, "Player is reset", Toast.LENGTH_SHORT).show()
            menu.dismiss()
        }
        menu.show()
    }
}
