package nl.ourhaven.retrohaven.tv

import android.content.Context
import android.view.InputDevice
import android.view.KeyEvent
import org.json.JSONObject

/**
 * Vertaalt knoppen van een controller naar de nummers van de emulator (RetroPad):
 * 0 onder, 1 links, 2 select, 3 start, 4-7 kruis, 8 rechts, 9 boven, 10 L, 11 R, 12 L2, 13 R2, 14 L3, 15 R3.
 * Android noemt de onderste knop A; op een SNES-controller heet die plek B (nummer 0).
 */
object Pad {
    val ACTIONS = listOf(
        0 to "Bottom button", 8 to "Right button", 1 to "Left button", 9 to "Top button",
        10 to "L", 11 to "R", 12 to "L2", 13 to "R2", 2 to "Select", 3 to "Start", 14 to "Left stick press", 15 to "Right stick press"
    )

    private val DEFAULTS = mapOf(
        KeyEvent.KEYCODE_BUTTON_A to 0, KeyEvent.KEYCODE_BUTTON_B to 8,
        KeyEvent.KEYCODE_BUTTON_X to 1, KeyEvent.KEYCODE_BUTTON_Y to 9,
        KeyEvent.KEYCODE_BUTTON_L1 to 10, KeyEvent.KEYCODE_BUTTON_R1 to 11,
        KeyEvent.KEYCODE_BUTTON_L2 to 12, KeyEvent.KEYCODE_BUTTON_R2 to 13,
        KeyEvent.KEYCODE_BUTTON_SELECT to 2, KeyEvent.KEYCODE_BUTTON_START to 3,
        KeyEvent.KEYCODE_BUTTON_THUMBL to 14, KeyEvent.KEYCODE_BUTTON_THUMBR to 15
    )

    /** Kruis en OK-knop: altijd vast, niet in te stellen. */
    private val FIXED = mapOf(
        KeyEvent.KEYCODE_DPAD_UP to 4, KeyEvent.KEYCODE_DPAD_DOWN to 5,
        KeyEvent.KEYCODE_DPAD_LEFT to 6, KeyEvent.KEYCODE_DPAD_RIGHT to 7,
        KeyEvent.KEYCODE_DPAD_CENTER to 0
    )

    /** Manieren om tijdens het spel het menu te openen. */
    val COMBOS = listOf(
        "Select + Start" to setOf(2, 3),
        "Both sticks pressed" to setOf(14, 15),
        "L + R + Start" to setOf(10, 11, 3)
    )

    private fun p(c: Context) = c.getSharedPreferences("tv_pad", Context.MODE_PRIVATE)

    fun combo(c: Context): Int = p(c).getInt("combo", 0).coerceIn(0, COMBOS.size - 1)
    fun setCombo(c: Context, i: Int) = p(c).edit().putInt("combo", i).apply()

    fun isGamepad(d: InputDevice?): Boolean = d != null &&
        (d.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            d.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK)

    /** Knoppen (Android-code naar emulatornummer) voor dit merk controller. */
    fun map(c: Context, d: InputDevice?): Map<Int, Int> {
        val saved = d?.let { p(c).getString("map_${it.descriptor}", null) } ?: return DEFAULTS + FIXED
        return try {
            val o = JSONObject(saved)
            val own = HashMap<Int, Int>()
            for (k in o.keys()) own[k.toInt()] = o.getInt(k)
            own + FIXED
        } catch (e: Exception) {
            DEFAULTS + FIXED
        }
    }

    fun save(c: Context, d: InputDevice, map: Map<Int, Int>) {
        val o = JSONObject()
        for ((k, v) in map) o.put(k.toString(), v)
        p(c).edit().putString("map_${d.descriptor}", o.toString()).apply()
    }

    fun reset(c: Context) {
        val e = p(c).edit()
        for (k in p(c).all.keys) if (k.startsWith("map_")) e.remove(k)
        e.apply()
    }
}
