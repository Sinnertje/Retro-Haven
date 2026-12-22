package nl.ourhaven.retrohaven.tv

import android.graphics.Bitmap
import android.graphics.RectF
import nl.ourhaven.retrohaven.Img

/**
 * Plaatjes van echte handhelds om het spelbeeld, met knoppen die meebewegen.
 * De plaatjes komen van de eigen server (RomM-map resources/overlays/<naam>), ze zitten niet in de app.
 * Op de achtergrond staat elke knop ingedrukt; de losse knop ligt erbovenop en verdwijnt zolang je drukt.
 * De posities komen uit de RetroArch-overlays (gameboy advance: ÁlvaroMG en AndersonCGW; de rest: andersonlino).
 */
object Handheld {
    /** [x],[y] is het midden en [hw],[hh] de halve maat, als deel van het hele plaatje. */
    class Sprite(val file: String, val x: Float, val y: Float, val hw: Float, val hh: Float, val buttons: IntArray, val all: Boolean = false) {
        /** Is deze knop nu ingedrukt? Een schuine pijl pas als beide richtingen ingedrukt zijn. */
        fun down(pressed: Set<Int>) = if (all) buttons.all { it in pressed } else buttons.any { it in pressed }
    }

    /** [screen] is de opening voor het spelbeeld, als deel van het plaatje. */
    class Frame(val id: String, val colors: List<String>, val screen: RectF, val sprites: List<Sprite>)

    /** Wat er van een handheld geladen is. */
    class Art(val frame: Frame, val background: Bitmap, val sprites: Map<String, Bitmap>)

    /** Dezelfde volgorde als de handhelds in [Settings.SCREENS]. */
    val FRAMES = listOf(
        Frame(
            "gb", listOf("Standard"), RectF(0.2109f, 0.0454f, 0.7927f, 0.9583f),
            listOf(
            Sprite("button.png", 0.93966f, 0.58713f, 0.02341f, 0.04108f, intArrayOf(8)),
            Sprite("button.png", 0.88104f, 0.65941f, 0.02341f, 0.04108f, intArrayOf(0)),
            Sprite("select-start.png", 0.94262f, 0.09752f, 0.02239f, 0.03228f, intArrayOf(3)),
            Sprite("select-start.png", 0.88134f, 0.09949f, 0.02239f, 0.03228f, intArrayOf(2)),
            Sprite("up.png", 0.0989f, 0.65459f, 0.02422f, 0.03787f, intArrayOf(4)),
            Sprite("down.png", 0.0989f, 0.80475f, 0.02422f, 0.03686f, intArrayOf(5)),
            Sprite("left.png", 0.05525f, 0.73077f, 0.0208f, 0.041f, intArrayOf(6)),
            Sprite("right.png", 0.14086f, 0.7307f, 0.021f, 0.03847f, intArrayOf(7)),
            ),
        ),
        Frame(
            "gbc", listOf("Purple", "Black"), RectF(0.2109f, 0.0454f, 0.7927f, 0.9583f),
            listOf(
            Sprite("left.png", 0.05888f, 0.72881f, 0.01782f, 0.03645f, intArrayOf(6)),
            Sprite("right.png", 0.1353f, 0.73021f, 0.01912f, 0.03815f, intArrayOf(7)),
            Sprite("up.png", 0.09755f, 0.6621f, 0.02173f, 0.03354f, intArrayOf(4)),
            Sprite("down.png", 0.09824f, 0.79481f, 0.02113f, 0.03314f, intArrayOf(5)),
            Sprite("start-select.png", 0.94083f, 0.04797f, 0.02213f, 0.0175f, intArrayOf(3)),
            Sprite("start-select.png", 0.87944f, 0.04917f, 0.02213f, 0.0175f, intArrayOf(2)),
            Sprite("button_b.png", 0.85941f, 0.69716f, 0.04016f, 0.0702f, intArrayOf(0)),
            Sprite("button_a.png", 0.94654f, 0.63306f, 0.03915f, 0.0682f, intArrayOf(8)),
            ),
        ),
        Frame(
            "gba", listOf("Purple", "Red", "Yellow", "Green", "Blue", "Orange"), RectF(0.1615f, 0.0981f, 0.8385f, 0.9009f),
            listOf(
            Sprite("l.png", 0.07083f, 0.04019f, 0.07577f, 0.04315f, intArrayOf(10)),
            Sprite("r.png", 0.9278f, 0.03426f, 0.07577f, 0.04315f, intArrayOf(11)),
            Sprite("button_a.png", 0.97158f, 0.57397f, 0.02441f, 0.04408f, intArrayOf(8)),
            Sprite("button_b.png", 0.90948f, 0.61303f, 0.02441f, 0.04408f, intArrayOf(0)),
            Sprite("select-start.png", 0.08793f, 0.72591f, 0.01349f, 0.02428f, intArrayOf(3)),
            Sprite("select-start.png", 0.0869f, 0.80128f, 0.01349f, 0.02428f, intArrayOf(2)),
            Sprite("up.png", 0.05918f, 0.48684f, 0.01562f, 0.02814f, intArrayOf(4)),
            Sprite("down.png", 0.05918f, 0.592f, 0.01562f, 0.02804f, intArrayOf(5)),
            Sprite("left.png", 0.02914f, 0.5398f, 0.01482f, 0.02613f, intArrayOf(6)),
            Sprite("right.png", 0.08923f, 0.5398f, 0.01482f, 0.02713f, intArrayOf(7)),
            ),
        ),
        Frame(
            "gg", listOf("Standard"), RectF(0.1938f, 0.0991f, 0.8036f, 0.9083f),
            listOf(
            Sprite("button.png", 0.90325f, 0.62f, 0.03255f, 0.0585f, intArrayOf(0)),
            Sprite("button.png", 0.9655f, 0.518f, 0.03255f, 0.058f, intArrayOf(8)),
            Sprite("start.png", 0.8976f, 0.393f, 0.0205f, 0.052f, intArrayOf(3)),
            Sprite("up.png", 0.07201f, 0.49004f, 0.0195f, 0.05193f, intArrayOf(4)),
            Sprite("down.png", 0.07201f, 0.59129f, 0.0195f, 0.05192f, intArrayOf(5)),
            Sprite("left.png", 0.04263f, 0.53996f, 0.02807f, 0.036f, intArrayOf(6)),
            Sprite("right.png", 0.10176f, 0.53966f, 0.02888f, 0.03513f, intArrayOf(7)),
            ),
        ),
        Frame(
            "ngp", listOf("Standard"), RectF(0.2714f, 0.0833f, 0.7292f, 0.8583f),
            listOf(
            Sprite("button.png", 0.8415f, 0.514f, 0.0439f, 0.077f, intArrayOf(0)),
            Sprite("button.png", 0.9428f, 0.391f, 0.04387f, 0.0763f, intArrayOf(8)),
            Sprite("option.png", 0.9556f, 0.096f, 0.031f, 0.053f, intArrayOf(3)),
            Sprite("direction.png", 0.11385f, 0.44697f, 0.03292f, 0.05885f, intArrayOf(4, 5, 6, 7)),
            Sprite("down.png", 0.11318f, 0.58634f, 0.01528f, 0.02924f, intArrayOf(5)),
            Sprite("up.png", 0.11567f, 0.30739f, 0.01388f, 0.02744f, intArrayOf(4)),
            Sprite("left.png", 0.03462f, 0.44448f, 0.01628f, 0.02425f, intArrayOf(6)),
            Sprite("right.png", 0.19254f, 0.44935f, 0.01548f, 0.02425f, intArrayOf(7)),
            Sprite("left_up.png", 0.06652f, 0.35923f, 0.0075f, 0.01388f, intArrayOf(6, 4), true),
            Sprite("right_up.png", 0.16373f, 0.36282f, 0.0075f, 0.01388f, intArrayOf(7, 4), true),
            Sprite("left_down.png", 0.06493f, 0.53231f, 0.0075f, 0.01388f, intArrayOf(6, 5), true),
            Sprite("right_down.png", 0.16223f, 0.5355f, 0.0083f, 0.01229f, intArrayOf(7, 5), true),
            ),
        ),
        Frame(
            "ngpc", listOf("Standard"), RectF(0.2714f, 0.0833f, 0.7292f, 0.8583f),
            listOf(
            Sprite("button.png", 0.8415f, 0.514f, 0.0439f, 0.077f, intArrayOf(0)),
            Sprite("button.png", 0.9428f, 0.391f, 0.04387f, 0.0763f, intArrayOf(8)),
            Sprite("option.png", 0.9556f, 0.096f, 0.031f, 0.053f, intArrayOf(3)),
            Sprite("direction.png", 0.11385f, 0.44697f, 0.03292f, 0.05885f, intArrayOf(4, 5, 6, 7)),
            Sprite("down.png", 0.11318f, 0.58634f, 0.01528f, 0.02924f, intArrayOf(5)),
            Sprite("up.png", 0.11567f, 0.30739f, 0.01388f, 0.02744f, intArrayOf(4)),
            Sprite("left.png", 0.03462f, 0.44448f, 0.01628f, 0.02425f, intArrayOf(6)),
            Sprite("right.png", 0.19254f, 0.44935f, 0.01548f, 0.02425f, intArrayOf(7)),
            Sprite("left_up.png", 0.06652f, 0.35923f, 0.0075f, 0.01388f, intArrayOf(6, 4), true),
            Sprite("right_up.png", 0.16373f, 0.36282f, 0.0075f, 0.01388f, intArrayOf(7, 4), true),
            Sprite("left_down.png", 0.06493f, 0.53231f, 0.0075f, 0.01388f, intArrayOf(6, 5), true),
            Sprite("right_down.png", 0.16223f, 0.5355f, 0.0083f, 0.01229f, intArrayOf(7, 5), true),
            ),
        ),
        Frame(
            "lynx", listOf("Standard"), RectF(0.2911f, 0.2639f, 0.7089f, 0.737f),
            listOf(),
        ),
    )

    fun of(style: Int): Frame? = FRAMES.getOrNull(style - Settings.FIRST_HANDHELD)

    /** Haalt achtergrond en knoppen op. Zonder achtergrond komt er niets; een knop die ontbreekt slaan we over. */
    fun load(frame: Frame, color: Int, base: String, token: String?, maxPx: Int, done: (Art) -> Unit) {
        val folder = "$base/assets/romm/resources/overlays/${frame.id}"
        Img.bitmap("$folder/bg${color.coerceIn(0, frame.colors.size - 1) + 1}.png", base, token, maxPx) { background ->
            if (background == null) return@bitmap
            val files = frame.sprites.map { it.file }.distinct()
            val got = HashMap<String, Bitmap>()
            var left = files.size
            if (left == 0) done(Art(frame, background, got))
            for (file in files) Img.bitmap("$folder/$file", base, token, maxPx) {
                if (it != null) got[file] = it
                if (--left == 0) done(Art(frame, background, got))
            }
        }
    }
}
