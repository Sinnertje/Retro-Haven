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

    /** Snel opslaan, laden en terugspoelen tijdens het spel: een eigen knop, eventueel met Select erbij. Standaard uit. */
    class Quick(val key: Int, val select: Boolean)
    private val QUICK_IDS = listOf("save", "load", "rewind")

    /** Systemen die te zwaar zijn om onderweg steeds de stand bij te houden. */
    val NO_REWIND = setOf("psx", "n64", "nds", "saturn", "segacd", "sega32", "arcade", "mame", "neogeomvs", "neogeoaes", "neo-geo-cd", "turbografx-cd")

    fun quick(c: Context, id: String): Quick? {
        val v = p(c).getString("quick_$id", null)?.split(":") ?: return null
        val key = v.getOrNull(1)?.toIntOrNull() ?: return null
        return Quick(key, v[0] == "1")
    }

    /** Dezelfde keuze bij een andere actie verdwijnt, anders doet één knop twee dingen. */
    fun setQuick(c: Context, id: String, q: Quick?) {
        val e = p(c).edit()
        if (q == null) e.remove("quick_$id") else {
            for (other in QUICK_IDS - id) {
                val o = quick(c, other)
                if (o != null && o.key == q.key && o.select == q.select) e.remove("quick_$other")
            }
            e.putString("quick_$id", "${if (q.select) 1 else 0}:${q.key}")
        }
        e.apply()
    }

    fun quickName(q: Quick?): String = if (q == null) "Off" else (if (q.select) "Select + " else "") + keyName(q.key)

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

    /** Systemen waarvoor je de knoppen apart kunt instellen. [buttons]: nummer van de emulator naar de naam in het spel. */
    class Group(val id: String, val name: String, val slugs: Set<String>, val buttons: List<Pair<Int, String>>, val lettered: Boolean = false)

    private val SEGA6 = listOf(1 to "A", 0 to "B", 8 to "C", 10 to "X", 9 to "Y", 11 to "Z", 2 to "Mode", 3 to "Start")

    val GROUPS = listOf(
        Group("nes", "NES", setOf("nes", "famicom", "fds"), listOf(8 to "A", 0 to "B", 2 to "Select", 3 to "Start"), true),
        Group("snes", "Super Nintendo", setOf("snes", "sfam"),
            listOf(8 to "A", 0 to "B", 9 to "X", 1 to "Y", 10 to "L", 11 to "R", 2 to "Select", 3 to "Start"), true),
        Group("gb", "Game Boy (Color)", setOf("gb", "gbc"), listOf(8 to "A", 0 to "B", 2 to "Select", 3 to "Start"), true),
        Group("gba", "Game Boy Advance", setOf("gba"), listOf(8 to "A", 0 to "B", 10 to "L", 11 to "R", 2 to "Select", 3 to "Start"), true),
        Group("nds", "Nintendo DS", setOf("nds"),
            listOf(8 to "A", 0 to "B", 9 to "X", 1 to "Y", 10 to "L", 11 to "R", 2 to "Select", 3 to "Start"), true),
        Group("n64", "Nintendo 64", setOf("n64"), listOf(0 to "A", 1 to "B", 10 to "L", 11 to "R", 12 to "Z", 3 to "Start")),
        Group("md", "Mega Drive / Sega CD / 32X", setOf("genesis", "segacd", "sega32"), SEGA6),
        Group("sms", "Master System", setOf("sms", "sg1000"), listOf(0 to "1", 8 to "2", 3 to "Pause")),
        Group("gg", "Game Gear", setOf("gamegear"), listOf(0 to "1", 8 to "2", 3 to "Start")),
        Group("psx", "PlayStation", setOf("psx"),
            listOf(0 to "Cross", 8 to "Circle", 1 to "Square", 9 to "Triangle", 10 to "L1", 11 to "R1", 12 to "L2", 13 to "R2", 2 to "Select", 3 to "Start")),
        Group("neogeo", "Neo Geo", setOf("neogeoaes", "neogeomvs", "neo-geo-cd"), listOf(0 to "A", 8 to "B", 1 to "C", 9 to "D", 2 to "Coin", 3 to "Start")),
        Group("pce", "PC Engine", setOf("tg16", "turbografx-cd"), listOf(8 to "I", 0 to "II", 2 to "Select", 3 to "Run")),
        Group("arcade", "Arcade", setOf("arcade", "mame"),
            listOf(0 to "1", 8 to "2", 1 to "3", 9 to "4", 10 to "5", 11 to "6", 2 to "Coin", 3 to "Start")),
        Group("atari2600", "Atari 2600", setOf("atari2600"), listOf(0 to "Fire", 2 to "Select", 3 to "Reset"))
    )

    fun group(slug: String): Group? = GROUPS.firstOrNull { slug in it.slugs }

    /** Op letter: A op de controller is A in het spel. Anders telt de plek van de knop. */
    fun byLetter(c: Context, g: Group): Boolean = g.lettered && p(c).getBoolean("letters_${g.id}", true)

    /** Wisselen van letter/plek begint weer met de standaard voor dit systeem. */
    fun setByLetter(c: Context, g: Group, on: Boolean) = p(c).edit().putBoolean("letters_${g.id}", on).remove("sys_${g.id}").apply()

    private val SWAP = mapOf(0 to 8, 8 to 0, 1 to 9, 9 to 1)

    /** Knoppen voor dit systeem (Android-code naar emulatornummer). */
    fun map(c: Context, d: InputDevice?, g: Group?): Map<Int, Int> {
        if (g == null) return map(c, d)
        p(c).getString("sys_${g.id}", null)?.let { saved ->
            try {
                val o = JSONObject(saved)
                val own = HashMap<Int, Int>()
                for (k in o.keys()) own[k.toInt()] = o.getInt(k)
                return own + FIXED
            } catch (e: Exception) {
            }
        }
        val standard = map(c, d)
        if (!byLetter(c, g)) return standard
        return standard.mapValues { (key, index) -> if (key in FIXED) index else SWAP[index] ?: index }
    }

    /** Zet de spelknop [index] op de controllerknop [key]; wat daar zat ruilt van plek. */
    fun assign(c: Context, d: InputDevice?, g: Group, index: Int, key: Int) {
        val now = HashMap(map(c, d, g))
        for (k in FIXED.keys) now.remove(k)
        val oldKey = now.entries.firstOrNull { it.value == index }?.key
        val displaced = now[key]
        now[key] = index
        if (oldKey != null && oldKey != key) {
            if (displaced != null) now[oldKey] = displaced else now.remove(oldKey)
        }
        val o = JSONObject()
        for ((k, v) in now) o.put(k.toString(), v)
        p(c).edit().putString("sys_${g.id}", o.toString()).apply()
    }

    fun resetGroup(c: Context, g: Group) = p(c).edit().remove("sys_${g.id}").remove("letters_${g.id}").apply()

    /** Hoe de knop op de controller heet. */
    fun keyName(key: Int): String = when (key) {
        KeyEvent.KEYCODE_BUTTON_A -> "A"
        KeyEvent.KEYCODE_BUTTON_B -> "B"
        KeyEvent.KEYCODE_BUTTON_X -> "X"
        KeyEvent.KEYCODE_BUTTON_Y -> "Y"
        KeyEvent.KEYCODE_BUTTON_L1 -> "L1"
        KeyEvent.KEYCODE_BUTTON_R1 -> "R1"
        KeyEvent.KEYCODE_BUTTON_L2 -> "L2"
        KeyEvent.KEYCODE_BUTTON_R2 -> "R2"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "\u2212"
        KeyEvent.KEYCODE_BUTTON_START -> "+"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "L3"
        KeyEvent.KEYCODE_BUTTON_THUMBR -> "R3"
        else -> KeyEvent.keyCodeToString(key).removePrefix("KEYCODE_").removePrefix("BUTTON_")
    }

    fun save(c: Context, d: InputDevice, map: Map<Int, Int>) {
        val o = JSONObject()
        for ((k, v) in map) o.put(k.toString(), v)
        p(c).edit().putString("map_${d.descriptor}", o.toString()).apply()
    }

    fun reset(c: Context) {
        val e = p(c).edit()
        for (k in p(c).all.keys) if (k.startsWith("map_") || k.startsWith("sys_") || k.startsWith("letters_") || k.startsWith("quick_")) e.remove(k)
        e.apply()
    }
}
