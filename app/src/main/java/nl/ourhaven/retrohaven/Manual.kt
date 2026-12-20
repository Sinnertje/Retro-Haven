package nl.ourhaven.retrohaven

import android.content.ActivityNotFoundException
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

/** Haalt de pdf-handleiding van een game op (met de sleutel) en opent hem in een pdf-app. */
object Manual {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun open(a: AppCompatActivity, romId: Int, url: String, title: String, base: String, token: String?) {
        val dir = File(a.cacheDir, "manuals")
        dir.mkdirs()
        val f = File(dir, "manual_$romId.pdf")
        if (f.exists() && f.length() > 1000) {
            show(a, f)
            return
        }
        Toast.makeText(a, "Downloading manual…", Toast.LENGTH_SHORT).show()
        io.execute {
            try {
                // oude handleidingen opruimen, zodat de cache klein blijft
                val old = dir.listFiles()?.sortedBy { it.lastModified() } ?: emptyList()
                if (old.size > 12) old.take(old.size - 12).forEach { it.delete() }
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 15000
                c.readTimeout = 40000
                c.setRequestProperty("User-Agent", "RetroHaven")
                if (token != null && url.startsWith(base)) c.setRequestProperty("Authorization", "Bearer $token")
                if (c.responseCode != 200) throw Exception("Server answered ${c.responseCode}")
                val tmp = File(dir, "manual_$romId.tmp")
                c.inputStream.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
                if (tmp.length() < 1000) throw Exception("The file looks empty")
                tmp.renameTo(f)
                main.post { if (!a.isFinishing) show(a, f) }
            } catch (e: Exception) {
                main.post { if (!a.isFinishing) Toast.makeText(a, "Couldn't get the manual: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun show(a: AppCompatActivity, f: File) {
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
