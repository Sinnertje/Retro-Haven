package nl.ourhaven.retrohaven

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Back-up en terugzetten van alles wat de app op de telefoon bewaart (favorieten, status, speeltijd, indelingen, slots). */
object Backup {
    private const val PREFS = "retro_local"

    fun export(c: Context, uri: Uri): Boolean {
        return try {
            val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val arr = JSONArray()
            for ((k, v) in prefs.all) {
                val o = JSONObject().put("k", k)
                when (v) {
                    is String -> o.put("t", "s").put("v", v)
                    is Int -> o.put("t", "i").put("v", v)
                    is Long -> o.put("t", "l").put("v", v)
                    is Float -> o.put("t", "f").put("v", v.toDouble())
                    is Boolean -> o.put("t", "b").put("v", v)
                    is Set<*> -> {
                        val sa = JSONArray()
                        for (x in v) sa.put(x.toString())
                        o.put("t", "ss").put("v", sa)
                    }
                    else -> continue
                }
                arr.put(o)
            }
            c.contentResolver.openOutputStream(uri)?.use { raw ->
                ZipOutputStream(raw.buffered()).use { zip ->
                    zip.putNextEntry(ZipEntry("prefs.json"))
                    zip.write(JSONObject().put("app", "retro-haven").put("prefs", arr).toString().toByteArray())
                    zip.closeEntry()
                    for (f in Slots.dir(c).listFiles().orEmpty()) {
                        if (!f.isFile || f.name.endsWith(".tmp")) continue
                        zip.putNextEntry(ZipEntry("slots/${f.name}"))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            } ?: return false
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Zet een back-up terug. Alles wat nu op de telefoon staat wordt vervangen. */
    fun import(c: Context, uri: Uri): Boolean {
        return try {
            var gotPrefs = false
            c.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw.buffered()).use { zip ->
                    var e = zip.nextEntry
                    while (e != null) {
                        val name = e.name
                        if (name == "prefs.json") {
                            val root = JSONObject(String(zip.readBytes()))
                            if (root.optString("app") != "retro-haven") return false
                            applyPrefs(c, root.getJSONArray("prefs"))
                            for (f in Slots.dir(c).listFiles().orEmpty()) f.delete()
                            gotPrefs = true
                        } else if (gotPrefs && name.startsWith("slots/") && !name.removePrefix("slots/").contains("/") && !name.contains("..")) {
                            java.io.File(Slots.dir(c), name.removePrefix("slots/")).outputStream().use { zip.copyTo(it) }
                        }
                        e = zip.nextEntry
                    }
                }
            } ?: return false
            gotPrefs
        } catch (e: Exception) {
            false
        }
    }

    private fun applyPrefs(c: Context, arr: JSONArray) {
        val ed = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val k = o.getString("k")
            when (o.getString("t")) {
                "s" -> ed.putString(k, o.getString("v"))
                "i" -> ed.putInt(k, o.getInt("v"))
                "l" -> ed.putLong(k, o.getLong("v"))
                "f" -> ed.putFloat(k, o.getDouble("v").toFloat())
                "b" -> ed.putBoolean(k, o.getBoolean("v"))
                "ss" -> {
                    val sa = o.getJSONArray("v")
                    val set = HashSet<String>()
                    for (j in 0 until sa.length()) set.add(sa.getString(j))
                    ed.putStringSet(k, set)
                }
            }
        }
        ed.commit()
    }
}
