package nl.ourhaven.retrohaven

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Widget voor op het beginscherm: toont de laatst gespeelde game, een tik en je speelt verder. */
class ContinueWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        Thread {
            try {
                appWidgetManager.updateAppWidget(appWidgetIds, build(context))
            } catch (e: Exception) {
                // widget blijft zoals hij was
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        /** Ververst alle widgets op het beginscherm (op de achtergrond). */
        fun refresh(ctx: Context) {
            val app = ctx.applicationContext
            val mgr = AppWidgetManager.getInstance(app)
            val ids = mgr.getAppWidgetIds(ComponentName(app, ContinueWidget::class.java))
            if (ids.isEmpty()) return
            Thread {
                try {
                    mgr.updateAppWidget(ids, build(app))
                } catch (e: Exception) {
                    // negeren
                }
            }.start()
        }

        private fun build(ctx: Context): RemoteViews {
            val views = RemoteViews(ctx.packageName, R.layout.widget_continue)
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val token = Store.token(ctx)
            val g = Local.recent(ctx).firstOrNull()
            if (g == null || token == null) {
                views.setTextViewText(R.id.w_title, "No game played yet")
                views.setTextViewText(R.id.w_hint, "Tap to open Retro Haven")
                views.setImageViewResource(R.id.w_cover, R.drawable.logo)
                views.setOnClickPendingIntent(
                    R.id.w_root,
                    PendingIntent.getActivity(ctx, 0, Intent(ctx, LibraryActivity::class.java), flags)
                )
            } else {
                views.setTextViewText(R.id.w_title, g.name)
                views.setTextViewText(R.id.w_hint, "Tap to continue")
                val bmp = Img.fetch(g.coverUrl, Store.base(ctx), token, 300)
                if (bmp != null) views.setImageViewBitmap(R.id.w_cover, bmp)
                else views.setImageViewResource(R.id.w_cover, R.drawable.logo)
                val intent = Intent(ctx, PlayerActivity::class.java)
                    .putExtra("romId", g.id)
                    .putExtra("name", g.name)
                    .putExtra("cover", g.coverUrl)
                    .putExtra("pid", g.platformId)
                views.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, g.id, intent, flags))
            }
            return views
        }
    }
}
