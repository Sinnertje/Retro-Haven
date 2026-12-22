package nl.ourhaven.retrohaven.tv

import android.os.Bundle
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import nl.ourhaven.retrohaven.dp

/** Controller instellen: elke knop een keer indrukken, en kiezen waarmee het menu opent. */
class PadActivity : AppCompatActivity() {
    private var step = -1
    private var device: InputDevice? = null
    private val picked = HashMap<Int, Int>()
    private var swallowUp = -1
    private lateinit var status: android.widget.TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(80), dp(32), dp(80), dp(32))
            setBackgroundColor(Tv.BG)
        }
        col.addView(label("Controller", 24f, Tv.TEXT, true))
        status = label("Most controllers work without setup.", 16f, Tv.MUTED)
        col.addView(status.margins(t = 8, b = 20))
        val setup = button("Set up buttons", true) { start() }.margins(b = 12)
        col.addView(setup)
        val combo = button("") {}
        fun comboText() { combo.text = "Menu in game: ${Pad.COMBOS[Pad.combo(this)].first}" }
        combo.setOnClickListener {
            Pad.setCombo(this, (Pad.combo(this) + 1) % Pad.COMBOS.size)
            comboText()
        }
        comboText()
        col.addView(combo.margins(b = 12))
        col.addView(button("Back to standard buttons") {
            Pad.reset(this)
            Toast.makeText(this, "Standard buttons restored", Toast.LENGTH_SHORT).show()
        })
        setContentView(col)
        setup.requestFocus()
    }

    private fun start() {
        step = 0
        device = null
        picked.clear()
        ask()
    }

    private fun ask() {
        status.text = "Press: ${Pad.ACTIONS[step].second}\n(remote: OK = skip, Back = cancel)"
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
            status.text = "Saved for ${d.name}"
        } else {
            status.text = "Nothing changed"
        }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == swallowUp && e.action == KeyEvent.ACTION_UP) {
            swallowUp = -1
            return true
        }
        if (step < 0) return super.dispatchKeyEvent(e)
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount > 0) return true
        swallowUp = e.keyCode
        val dev = e.device
        if (!Pad.isGamepad(dev)) {
            if (e.keyCode == KeyEvent.KEYCODE_BACK) {
                step = -1
                status.text = "Cancelled"
            } else next()
            return true
        }
        // Het kruis is al vast en hoeft niet ingesteld te worden.
        if (e.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER) return true
        device = dev
        picked[e.keyCode] = Pad.ACTIONS[step].first
        next()
        return true
    }
}
