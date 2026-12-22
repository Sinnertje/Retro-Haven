package nl.ourhaven.retrohaven.tv

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Outline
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
