package nl.ourhaven.retrohaven

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Handleidingen (pdf) van RomM: ophalen met de sleutel, bewaren in de cache en openen in de eigen lezer. */
object Manual {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** Opent de handleiding in de lezer van de app. */
    fun open(c: Context, romId: Int, url: String, title: String) {
        c.startActivity(
            Intent(c, ManualActivity::class.java)
                .putExtra("romId", romId).putExtra("url", url).putExtra("name", title)
        )
    }

    /** Geeft het bestand (uit de cache of net gedownload) terug op de hoofddraad, of een foutmelding. */
    fun get(c: Context, romId: Int, url: String, base: String, token: String?, done: (File?, String?) -> Unit) {
        val dir = File(c.cacheDir, "manuals")
        dir.mkdirs()
        val f = File(dir, "manual_$romId.pdf")
        if (f.exists() && f.length() > 1000) {
            f.setLastModified(System.currentTimeMillis())
            done(f, null)
            return
        }
        io.execute {
            try {
                // oude handleidingen opruimen, zodat de cache klein blijft
                val old = dir.listFiles()?.sortedBy { it.lastModified() } ?: emptyList()
                if (old.size > 12) old.take(old.size - 12).forEach { it.delete() }
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 40000
                conn.setRequestProperty("User-Agent", "RetroHaven")
                if (token != null && url.startsWith(base)) conn.setRequestProperty("Authorization", "Bearer $token")
                if (conn.responseCode != 200) throw Exception("Server answered ${conn.responseCode}")
                val tmp = File(dir, "manual_$romId.tmp")
                conn.inputStream.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
                if (tmp.length() < 1000) throw Exception("The file looks empty")
                tmp.renameTo(f)
                main.post { done(f, null) }
            } catch (e: Exception) {
                main.post { done(null, e.message ?: "unknown error") }
            }
        }
    }

    /** Opent de pdf in een andere app op de telefoon. */
    fun showExternal(a: AppCompatActivity, f: File) {
        try {
            val uri = FileProvider.getUriForFile(a, "${a.packageName}.files", f)
            val i = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/pdf")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            a.startActivity(Intent.createChooser(i, "Open manual"))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(a, "No app found to open PDF files", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(a, "Couldn't open the manual: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
