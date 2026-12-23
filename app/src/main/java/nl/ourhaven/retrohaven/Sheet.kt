package nl.ourhaven.retrohaven

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat

/**
 * Mooi menu dat van onderen omhoog schuift: afgeronde kaart in het thema, groepskopjes,
 * iconen in een bolletje, schakelaars en een rood item voor gevaarlijke acties.
 * De inhoud wordt door [builder] getekend en kan met [refresh] opnieuw getekend worden (bijvoorbeeld na een schakelaar).
 */
class Sheet(private val a: Activity, private val title: String?, private val builder: Sheet.() -> Unit) {
    private lateinit var dialog: Dialog
    private lateinit var list: LinearLayout
    private lateinit var card: LinearLayout
    private var onClose: (() -> Unit)? = null
    private var closing = false
    /** Het blok waar de volgende regels in komen; een kopje begint een nieuw blok. */
    private var group: LinearLayout? = null

    /** Wordt aangeroepen als het menu dicht gaat (op welke manier dan ook). */
    fun onClose(cb: () -> Unit): Sheet {
        onClose = cb
        return this
    }

    private fun dp(v: Int) = a.dp(v)

    // ---------- inhoud ----------

    fun header(text: String) {
        group = null
        if (text.isBlank()) {
            list.addView(View(a), LinearLayout.LayoutParams(1, dp(10)))
            return
        }
        list.addView(TextView(a).apply {
            this.text = text.uppercase()
            textSize = 11f
            letterSpacing = 0.12f
            setTypeface(C.BODY, Typeface.BOLD)
            setTextColor(C.ON_CARD_MUTED)
            setPadding(dp(6), dp(14), dp(6), dp(4))
        })
    }

    /** Eigen view in het menu zetten. */
    fun add(v: View) {
        group = null
        list.addView(v)
    }

    /** Zet een regel in het blok van nu, met een dun lijntje tussen twee regels. */
    private fun addRow(row: View) {
        val g = group ?: LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(blend(C.ON_CARD, C.CARD, 0.07f)); cornerRadius = dp(18).toFloat() }
            list.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            group = this
        }
        if (g.childCount > 0) {
            g.addView(View(a).apply { setBackgroundColor(blend(C.ON_CARD, C.CARD, 0.13f)) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { marginStart = dp(12); marginEnd = dp(12) })
        }
        g.addView(row)
    }

    /** Kleur van het vakje achter een icoon; hetzelfde icoon heeft altijd dezelfde kleur. */
    private fun iconColor(icon: String): Int = ICON_COLORS[Math.floorMod(icon.hashCode(), ICON_COLORS.size)]

    /** Gewoon item. Met danger=true wordt het rood. Het menu sluit na een tik, tenzij keepOpen. */
    fun item(icon: String?, label: String, sub: String? = null, danger: Boolean = false, keepOpen: Boolean = false, arrow: Boolean = false, action: () -> Unit) {
        val row = row(icon, label, sub, danger)
        if (arrow) {
            row.addView(TextView(a).apply {
                text = "\u203A"
                textSize = 22f
                setTextColor(C.ON_CARD_MUTED)
            })
        }
        row.setOnClickListener {
            if (keepOpen) {
                action()
                refresh()
            } else {
                close { action() }
            }
        }
        addRow(row)
    }

    /** Item met een schakelaar. Het menu blijft open en tekent zichzelf opnieuw. */
    fun toggle(icon: String?, label: String, on: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
        val row = row(icon, label, sub, false)
        val sw = SwitchCompat(a).apply {
            isChecked = on
            isClickable = false
            isFocusable = false
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            trackTintList = ColorStateList(states, intArrayOf(blend(C.ORANGE, C.CARD, 0.6f), Color.argb(90, 255, 255, 255)))
            thumbTintList = ColorStateList(states, intArrayOf(C.ORANGE, Color.rgb(190, 190, 200)))
        }
        row.addView(sw)
        row.setOnClickListener {
            onChange(!on)
            refresh()
        }
        addRow(row)
    }

    /** Keuzerij met een vinkje bij de gekozen waarde. Sluit standaard na de keuze. */
    fun choice(label: String, selected: Boolean, sub: String? = null, keepOpen: Boolean = false, action: () -> Unit) {
        val row = row(null, label, sub, false)
        if (selected) {
            row.addView(TextView(a).apply {
                text = "✓"
                textSize = 18f
                setTypeface(C.BODY, Typeface.BOLD)
                setTextColor(C.ORANGE)
            })
        }
        row.setOnClickListener {
            if (keepOpen) {
                action()
                refresh()
            } else {
                close { action() }
            }
        }
        addRow(row)
    }

    private fun row(icon: String?, label: String, sub: String?, danger: Boolean): LinearLayout {
        val tint = if (danger) C.ERROR else C.ORANGE
        val row = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(54)
            setPadding(dp(8), dp(6), dp(10), dp(6))
            val mask = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(14).toFloat() }
            background = RippleDrawable(ColorStateList.valueOf(Color.argb(45, 255, 255, 255)), null, mask)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        if (icon != null) {
            row.addView(TextView(a).apply {
                text = icon
                textSize = 17f
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    cornerRadius = dp(11).toFloat()
                    setColor(if (danger) blend(tint, C.CARD, 0.25f) else blend(iconColor(icon), C.CARD, 0.8f))
                }
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(12) }
            })
        } else {
            row.setPadding(dp(14), dp(6), dp(10), dp(6))
        }
        val texts = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(a).apply {
            text = label
            textSize = 16f
            setTypeface(C.BODY, Typeface.NORMAL)
            setTextColor(if (danger) C.ERROR else C.ON_CARD)
        })
        if (!sub.isNullOrBlank()) {
            texts.addView(TextView(a).apply {
                text = sub
                textSize = 12f
                setTextColor(C.ON_CARD_MUTED)
                setPadding(0, dp(1), 0, 0)
            })
        }
        row.addView(texts)
        return row
    }

    // ---------- tonen ----------

    fun refresh() {
        if (!::list.isInitialized) return
        list.removeAllViews()
        group = null
        builder()
    }

    fun show() {
        dialog = Dialog(a)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val screenW = a.resources.displayMetrics.widthPixels
        val screenH = a.resources.displayMetrics.heightPixels

        list = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        val scroll = object : ScrollView(a) {
            override fun onMeasure(w: Int, h: Int) {
                super.onMeasure(w, MeasureSpec.makeMeasureSpec((screenH * 0.68f).toInt(), MeasureSpec.AT_MOST))
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(list)
        }

        val r = dp(26).toFloat()
        card = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.argb(248, Color.red(C.CARD), Color.green(C.CARD), Color.blue(C.CARD)))
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                if (C.STROKE > 0) setStroke((C.STROKE * a.resources.displayMetrics.density).toInt(), C.STROKE_COLOR)
                else setStroke(dp(1), Color.argb(40, 255, 255, 255))
            }
            setPadding(dp(14), 0, dp(14), dp(22))
        }

        // greep om omlaag te vegen
        val handle = FrameLayout(a).apply {
            addView(View(a).apply {
                background = GradientDrawable().apply { setColor(Color.argb(90, 255, 255, 255)); cornerRadius = dp(3).toFloat() }
            }, FrameLayout.LayoutParams(dp(40), dp(5), Gravity.CENTER))
        }
        card.addView(handle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)))
        var startY = 0f
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startY = e.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    card.translationY = (e.rawY - startY).coerceAtLeast(0f)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (card.translationY > dp(90)) close(null)
                    else card.animate().translationY(0f).setDuration(150).start()
                    true
                }
                else -> true
            }
        }

        if (!title.isNullOrBlank()) {
            card.addView(TextView(a).apply {
                text = title
                heading(17f)
                setTextColor(C.ON_CARD)
                maxLines = 2
                setPadding(dp(6), 0, dp(6), dp(4))
            })
        }
        card.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        builder()

        dialog.setContentView(card)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnCancelListener { close(null) }
        dialog.setOnDismissListener { fireClose() }
        val w = dialog.window!!
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        w.setGravity(Gravity.BOTTOM)
        w.setLayout(minOf(screenW, dp(560)), WindowManager.LayoutParams.WRAP_CONTENT)
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        w.setDimAmount(0.55f)
        if (Build.VERSION.SDK_INT >= 31) {
            w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            w.attributes = w.attributes.also { it.blurBehindRadius = 28 }
        }
        // in een spel op volledig scherm de balken niet laten verschijnen
        w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        dialog.show()
        dialog.window?.let { Themes.hideStatus(it) }
        w.decorView.systemUiVisibility = a.window.decorView.systemUiVisibility
        w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)

        card.translationY = dp(700).toFloat()
        card.post { card.animate().translationY(0f).setDuration(220).start() }
    }

    private var fired = false
    private fun fireClose() {
        if (fired) return
        fired = true
        onClose?.invoke()
    }

    /** Schuift het menu weg en doet daarna [then]. */
    fun close(then: (() -> Unit)?) {
        if (closing) return
        closing = true
        card.animate().translationY(card.height.toFloat() + dp(40)).setDuration(160).withEndAction {
            try { dialog.dismiss() } catch (e: Exception) { }
            then?.invoke()
        }.start()
    }

    fun dismiss() = close(null)

    private companion object {
        val ICON_COLORS = intArrayOf(
            0xFF7B4FD6.toInt(), 0xFF2F7DE1.toInt(), 0xFFD9574A.toInt(),
            0xFF2E9E6B.toInt(), 0xFFC98A1E.toInt(), 0xFF2A9DB8.toInt()
        )
    }
}
