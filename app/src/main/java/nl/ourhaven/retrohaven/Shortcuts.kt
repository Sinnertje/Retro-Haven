package nl.ourhaven.retrohaven

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/** Zet de laatst gespeelde games als snelkoppelingen op het app-icoon (lang indrukken). */
object Shortcuts {
    fun update(ctx: Context) {
        val app = ctx.applicationContext
        Thread {
            try {
                val base = Store.base(app)
                val token = Store.token(app) ?: return@Thread
                val list = ArrayList<ShortcutInfoCompat>()
                for ((i, g) in Local.recent(app).take(3).withIndex()) {
                    val bmp = Img.fetch(g.coverUrl, base, token, 192)
                    val icon = if (bmp != null) IconCompat.createWithBitmap(bmp)
                    else IconCompat.createWithResource(app, R.mipmap.ic_launcher)
                    val intent = Intent(app, PlayerActivity::class.java)
                        .setAction(Intent.ACTION_VIEW)
                        .putExtra("romId", g.id)
                        .putExtra("name", g.name)
                        .putExtra("cover", g.coverUrl)
                        .putExtra("pid", g.platformId)
                    list.add(
                        ShortcutInfoCompat.Builder(app, "game_${g.id}")
                            .setShortLabel(g.name.take(24))
                            .setLongLabel(g.name)
                            .setIcon(icon)
                            .setIntent(intent)
                            .setRank(i)
                            .build()
                    )
                }
                if (list.isNotEmpty()) ShortcutManagerCompat.setDynamicShortcuts(app, list)
                else ShortcutManagerCompat.removeAllDynamicShortcuts(app)
            } catch (e: Exception) {
                // snelkoppelingen zijn een extraatje; bij een fout gewoon overslaan
            }
        }.start()
    }
}
