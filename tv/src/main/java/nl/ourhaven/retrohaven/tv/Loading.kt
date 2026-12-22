package nl.ourhaven.retrohaven.tv

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Outline
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.Color
import android.graphics.Bitmap
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import nl.ourhaven.retrohaven.Img
import nl.ourhaven.retrohaven.Store
import nl.ourhaven.retrohaven.dp

/** Laadscherm van een game: hoes, naam, wat er gebeurt en hoe ver dat is. */
class Loading(c: Context, name: String) : LinearLayout(c) {
    private val cover = ImageView(c)
    private val step = c.label("Opening RomM", 15f, Tv.TEXT)
    private val bar = ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal)
    private val detail = c.label(" ", 13f, Tv.MUTED)
    private val hint = c.label("Press B to cancel", 12f, Tv.MUTED)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Tv.BG)

        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        cover.background = c.box(Tv.CARD)
        cover.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, c.dp(8).toFloat())
            }
        }
        cover.clipToOutline = true
        addView(cover.margins(w = c.dp(120), h = c.dp(165)))
        val title = c.label(name, 20f, Tv.TEXT, true)
        title.gravity = Gravity.CENTER
        addView(title.margins(t = 14, b = 6))
        step.gravity = Gravity.CENTER
        addView(step.margins(b = 10))
        bar.max = 100
        bar.isIndeterminate = true
        bar.progressTintList = ColorStateList.valueOf(Tv.ACCENT)
        bar.indeterminateTintList = ColorStateList.valueOf(Tv.ACCENT)
        bar.progressBackgroundTintList = ColorStateList.valueOf(Tv.BUTTON)
        addView(bar.margins(w = c.dp(340), h = c.dp(10)))
        addView(detail.margins(t = 6))
        addView(hint.margins(t = 18))
    }

    /** Achtergrond: de screenshot van de game, wazig en donker; zonder screenshot de kleur van de console. */
    fun backdrop(shot: Bitmap?, color: Int) {
        background = if (shot != null) {
            // Eerst uitsnijden op 16:9 en klein maken; groot getekend is dat vanzelf wazig.
            val high = minOf(shot.height, shot.width * 9 / 16).coerceAtLeast(1)
            val wide = minOf(shot.width, high * 16 / 9).coerceAtLeast(1)
            val cut = Bitmap.createBitmap(shot, (shot.width - wide) / 2, (shot.height - high) / 2, wide, high)
            LayerDrawable(
                arrayOf(
                    BitmapDrawable(resources, Bitmap.createScaledBitmap(cut, 128, 72, true)),
                    ColorDrawable(Color.argb(160, 0, 0, 0))
                )
            )
        } else {
            val dark = Color.rgb((Color.red(color) * 0.2f).toInt(), (Color.green(color) * 0.2f).toInt(), (Color.blue(color) * 0.2f).toInt())
            val soft = Color.rgb((Color.red(color) * 0.6f).toInt(), (Color.green(color) * 0.6f).toInt(), (Color.blue(color) * 0.6f).toInt())
            GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(soft, dark))
        }
    }

    fun cover(url: String?) {
        if (url != null) Img.load(cover, url, Store.base(context), Store.token(context))
    }

    /** percent null: nog niet te zeggen hoe ver, dan beweegt de balk heen en weer. */
    fun progress(text: String, percent: Int?, info: String = "") {
        step.text = text
        bar.visibility = View.VISIBLE
        bar.isIndeterminate = percent == null
        if (percent != null) bar.progress = percent
        detail.text = info.ifEmpty { if (percent != null) "$percent%" else " " }
    }

    fun fail(why: String) {
        step.text = "Couldn't open this game.\n$why"
        bar.visibility = View.GONE
        detail.text = " "
        hint.text = "Press B to go back."
    }
}
