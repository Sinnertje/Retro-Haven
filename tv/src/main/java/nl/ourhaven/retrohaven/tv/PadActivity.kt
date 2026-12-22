package nl.ourhaven.retrohaven.tv

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import nl.ourhaven.retrohaven.dp

/**
 * Controller instellen. Links kies je "All systems" (instellen voor deze controller en de menuknoppen)
 * of een systeem, en rechts zet je per knop van het spel welke knop je op de controller gebruikt.
 */
class PadActivity : AppCompatActivity() {
    private var step = -1
    private var device: InputDevice? = null
    private val picked = HashMap<Int, Int>()
    private var swallowUp = -1
    private var selected: Pad.Group? = null
    /** De spelknop waarvoor we op een druk op de controller wachten. */
    private var waiting: Int? = null
    private var status: TextView? = null
    /** "save", "load" of "rewind" terwijl we op de snelknop wachten. */
    private var waitingQuick: String? = null
    private var selectHeld = false

    private lateinit var list: LinearLayout
    private lateinit var panel: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        device = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }.firstOrNull { Pad.isGamepad(it) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(32), dp(20), dp(32), dp(12))
            setBackgroundColor(Tv.BG)
        }
        root.addView(label("Controller buttons", 22f, Tv.TEXT, true))
        root.addView(label(device?.name ?: "No controller connected", 13f, Tv.MUTED).margins(b = 10))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        row.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(dp(236), -1))
        panel = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(panel, LinearLayout.LayoutParams(0, -1, 1f))
        root.addView(row, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        buildList()
        buildPanel()
        list.getChildAt(0).requestFocus()
    }

    private fun pill(on: Boolean) = box(if (on) Color.WHITE else Color.TRANSPARENT, 18)

    private fun buildList() {
        val entries = listOf<Pad.Group?>(null) + Pad.GROUPS
        for (g in entries) {
            val item = button(g?.name ?: "All systems") {}.margins(b = 2, w = -1) as TextView
            item.gravity = Gravity.START
            item.textSize = 13f
            item.setOnClickListener {
                selected = g
                waiting = null
                waitingQuick = null
                step = -1
                paintList()
                buildPanel()
            }
            item.tag = g?.id ?: ""
            list.addView(item)
        }
        paintList()
    }

    private fun paintList() {
        for (i in 0 until list.childCount) {
            val item = list.getChildAt(i) as TextView
            val on = item.tag == (selected?.id ?: "")
            item.background = pill(on)
            item.setTextColor(if (on) Color.BLACK else Tv.TEXT)
        }
    }

    /** [focus] is de tag van de knop die daarna weer gekozen moet zijn. */
    private fun buildPanel(focus: String? = null) {
        panel.removeAllViews()
        status = null
        val g = selected
        val middle = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
        }
        middle.addView(label(g?.name ?: "All systems", 17f, Tv.TEXT, true))
        val hint = label(
            if (g == null) "Most controllers work without setup."
            else "Choose a game button, press OK and then the button on your controller.",
            12f, Tv.MUTED
        )
        status = hint
        middle.addView(hint.margins(t = 4, b = 8, w = -1))
        middle.addView(ImageView(this).apply { setImageResource(R.drawable.pad_ultimate); adjustViewBounds = true }, LinearLayout.LayoutParams(-1, dp(170)))

        fun add(tag: String, text: String, action: () -> Unit) {
            val b = button(text) { action() }.margins(t = 8, w = -1)
            b.tag = tag
            middle.addView(b)
        }
        if (g == null) {
            add("setup", "Set up all buttons") { start() }
            add("combo", "Menu in game: ${Pad.COMBOS[Pad.combo(this)].first}") {
                Pad.setCombo(this, (Pad.combo(this) + 1) % Pad.COMBOS.size)
                buildPanel("combo")
            }
            add("reset", "Back to standard buttons") {
                Pad.reset(this)
                Toast.makeText(this, "Standard buttons restored", Toast.LENGTH_SHORT).show()
                buildPanel("reset")
            }
        } else {
            if (g.lettered) add("letters", if (Pad.byLetter(this, g)) "A is A (by letter)" else "Like the original (by place)") {
                Pad.setByLetter(this, g, !Pad.byLetter(this, g))
                buildPanel("letters")
            }
            add("reset", "Reset this system") {
                Pad.resetGroup(this, g)
                buildPanel("reset")
            }
        }
        panel.addView(middle, LinearLayout.LayoutParams(dp(290), -1))

        if (g != null) {
            val rows = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(4), dp(8), dp(4))
            }
            val map = Pad.map(this, device, g)
            for ((index, name) in g.buttons) {
                val key = map.entries.firstOrNull { it.value == index && it.key !in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER }?.key
                val value = if (waiting == index) "press a button\u2026" else key?.let { Pad.keyName(it) } ?: "-"
                val b = button("$name   \u2192   $value") {
                    waiting = index
                    buildPanel("row$index")
                }.margins(b = 4, w = -1) as TextView
                b.textSize = 14f
                if (waiting == index) b.setTextColor(Tv.ACCENT)
                b.tag = "row$index"
                rows.addView(b)
            }
            panel.addView(ScrollView(this).apply { addView(rows) }, LinearLayout.LayoutParams(0, -1, 1f))
        }
        if (g == null) {
            val rows = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(4), dp(8), dp(4))
            }
            rows.addView(label("In game", 15f, Tv.TEXT, true).margins(b = 8))
            for ((id, name) in listOf("save" to "Quick save", "load" to "Quick load", "rewind" to "Rewind (hold)")) {
                val value = if (waitingQuick == id) "press a button\u2026" else Pad.quickName(Pad.quick(this, id))
                val b = button("$name   \u2192   $value") {
                    waitingQuick = id
                    selectHeld = false
                    buildPanel("quick$id")
                }.margins(b = 4, w = -1) as TextView
                b.textSize = 14f
                if (waitingQuick == id) b.setTextColor(Tv.ACCENT)
                b.tag = "quick$id"
                rows.addView(b)
            }
            rows.addView(label("Hold Select while choosing to use Select + button.\nD-pad = turn off.\nRewind works on lighter systems only.", 12f, Tv.MUTED).margins(t = 8, w = -1))
            panel.addView(ScrollView(this).apply { addView(rows) }, LinearLayout.LayoutParams(0, -1, 1f))
        }
        if (focus != null) panel.findViewWithTag<View>(focus)?.requestFocus()
    }

    private fun start() {
        step = 0
        picked.clear()
        ask()
    }

    private fun ask() {
        status?.text = "Press: ${Pad.ACTIONS[step].second}\n(remote: OK = skip, Back = cancel)"
    }

    private fun next() {
        step++
        if (step < Pad.ACTIONS.size) {
            ask()
            return
        }
        step = -1
        val d = device
        if (d != null && picked.isNotEmpty()) {
            Pad.save(this, d, picked)
            status?.text = "Saved for ${d.name}"
        } else {
            status?.text = "Nothing changed"
        }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == swallowUp && e.action == KeyEvent.ACTION_UP) {
            swallowUp = -1
            return true
        }
        val quick = waitingQuick
        if (quick != null) return chooseQuick(e, quick)
        val index = waiting
        if (step < 0 && index == null) return super.dispatchKeyEvent(e)
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount > 0) return true
        swallowUp = e.keyCode
        val dev = e.device
        val dpad = e.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER
        if (index != null) {
            // Een controllerknop wordt de nieuwe knop; het kruis of de afstandsbediening breekt af.
            val g = selected
            if (g != null && !dpad && Pad.isGamepad(dev) && e.keyCode != KeyEvent.KEYCODE_BACK) {
                device = dev
                Pad.assign(this, dev, g, index, e.keyCode)
            }
            waiting = null
            buildPanel("row$index")
            return true
        }
        if (!Pad.isGamepad(dev)) {
            if (e.keyCode == KeyEvent.KEYCODE_BACK) {
                step = -1
                status?.text = "Cancelled"
            } else next()
            return true
        }
        // Het kruis is al vast en hoeft niet ingesteld te worden.
        if (dpad) return true
        device = dev
        picked[e.keyCode] = Pad.ACTIONS[step].first
        next()
        return true
    }

    private fun chooseQuick(e: KeyEvent, id: String): Boolean {
        val pad = Pad.isGamepad(e.device)
        // Sommige controllers melden Select als Terug.
        if (pad && (e.keyCode == KeyEvent.KEYCODE_BUTTON_SELECT || e.keyCode == KeyEvent.KEYCODE_BACK)) {
            selectHeld = e.action == KeyEvent.ACTION_DOWN
            return true
        }
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount > 0) return true
        swallowUp = e.keyCode
        val dpad = e.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER
        Pad.setQuick(this, id, if (pad && !dpad) Pad.Quick(e.keyCode, selectHeld) else null)
        waitingQuick = null
        buildPanel("quick$id")
        return true
    }
}
