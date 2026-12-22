package nl.ourhaven.retrohaven.tv

import android.graphics.Bitmap
import android.graphics.RectF
import nl.ourhaven.retrohaven.Img

/**
 * Plaatjes van handhelds en consoles om het spelbeeld, waar mogelijk met knoppen die meebewegen.
 * De plaatjes komen van de eigen server (RomM-map resources/overlays/<naam>), ze zitten niet in de app.
 * Op de achtergrond staat elke knop ingedrukt; de losse knop ligt erbovenop en verdwijnt zolang je drukt.
 * De posities komen uit de RetroArch-overlays (gameboy advance: ÁlvaroMG en AndersonCGW; andere handhelds: andersonlino; NES, SNES en Mega Drive: fercho;
 * arcade en Neo Geo: Nosh; Atari 2600: Mr. RetroLust).
 */
object Handheld {
    /** [x],[y] is het midden en [hw],[hh] de halve maat, als deel van het hele plaatje. */
    class Sprite(val file: String, val x: Float, val y: Float, val hw: Float, val hh: Float, val buttons: IntArray, val all: Boolean = false, val variant: Int = -1) {
        /** Is deze knop nu ingedrukt? Een schuine pijl pas als beide richtingen ingedrukt zijn. */
        fun down(pressed: Set<Int>) = if (all) buttons.all { it in pressed } else buttons.any { it in pressed }
    }

    /** [screen] is de opening voor het spelbeeld, als deel van het plaatje. */
    class Frame(val id: String, val colors: List<String>, val screen: RectF, val sprites: List<Sprite>)

    /** Wat er van een handheld geladen is. */
    class Art(val frame: Frame, val background: Bitmap, val sprites: Map<String, Bitmap>, variant: Int) {
        /** De losse knoppen die bij de gekozen kleur of uitvoering horen. */
        val shown = frame.sprites.filter { it.variant < 0 || it.variant == variant }
    }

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
        // Vanaf hier: randen voor de consoles die geen handheld zijn.
        Frame(
            "nes", listOf("Light", "Dark"), RectF(0.125f, 0f, 0.875f, 1f),
            listOf(
                Sprite("0_BUTTON.png", 0.9164f, 0.7699f, 0.0206f, 0.0366f, intArrayOf(0), variant = 0),
                Sprite("0_BUTTON.png", 0.9653f, 0.7699f, 0.0206f, 0.0366f, intArrayOf(8), variant = 0),
                Sprite("SYSTEM.png", 0.9208f, 0.6315f, 0.0182f, 0.0167f, intArrayOf(2), variant = 0),
                Sprite("SYSTEM.png", 0.96f, 0.6315f, 0.0182f, 0.0167f, intArrayOf(3), variant = 0),
                Sprite("PAD_UP.png", 0.0596f, 0.6667f, 0.01697f, 0.0278f, intArrayOf(4), variant = 0),
                Sprite("PAD_DOWN.png", 0.05963f, 0.7704f, 0.01697f, 0.0277f, intArrayOf(5), variant = 0),
                Sprite("PAD_LEFT.png", 0.03025f, 0.719f, 0.0157f, 0.0292f, intArrayOf(6), variant = 0),
                Sprite("PAD_RIGHT.png", 0.0891f, 0.719f, 0.0156f, 0.0292f, intArrayOf(7), variant = 0),
                Sprite("1_BUTTON.png", 0.9164f, 0.7699f, 0.0206f, 0.0366f, intArrayOf(0), variant = 1),
                Sprite("1_BUTTON.png", 0.9653f, 0.7699f, 0.0206f, 0.0366f, intArrayOf(8), variant = 1),
                Sprite("SYSTEM.png", 0.9208f, 0.6315f, 0.0182f, 0.0167f, intArrayOf(2), variant = 1),
                Sprite("SYSTEM.png", 0.96f, 0.6315f, 0.0182f, 0.0167f, intArrayOf(3), variant = 1),
                Sprite("PAD_UP.png", 0.0596f, 0.6667f, 0.01697f, 0.0278f, intArrayOf(4), variant = 1),
                Sprite("PAD_DOWN.png", 0.05963f, 0.7704f, 0.01697f, 0.0277f, intArrayOf(5), variant = 1),
                Sprite("PAD_LEFT.png", 0.03025f, 0.719f, 0.0157f, 0.0292f, intArrayOf(6), variant = 1),
                Sprite("PAD_RIGHT.png", 0.0891f, 0.719f, 0.0156f, 0.0292f, intArrayOf(7), variant = 1),
            ),
        ),
        Frame(
            "snes", listOf("Light", "Dark"), RectF(0.125f, 0f, 0.875f, 1f),
            listOf(
                Sprite("0_BUTTON_L.png", 0.06354f, 0.5956f, 0.04196f, 0.02815f, intArrayOf(10), variant = 0),
                Sprite("0_BUTTON_R.png", 0.937f, 0.5956f, 0.04196f, 0.02815f, intArrayOf(11), variant = 0),
                Sprite("0_PAD_UP.png", 0.06474f, 0.69403f, 0.01355f, 0.02164f, intArrayOf(4), variant = 0),
                Sprite("0_PAD_DOWN.png", 0.0656f, 0.78997f, 0.014f, 0.0256f, intArrayOf(5), variant = 0),
                Sprite("0_PAD_LEFT.png", 0.0377f, 0.745f, 0.0135f, 0.026f, intArrayOf(6), variant = 0),
                Sprite("0_PAD_RIGHT.png", 0.09232f, 0.743f, 0.01235f, 0.027f, intArrayOf(7), variant = 0),
                Sprite("0_BUTTON_SYS_DIAG.png", 0.042f, 0.8969f, 0.0155f, 0.02725f, intArrayOf(2), variant = 0),
                Sprite("0_BUTTON_SYS_DIAG.png", 0.0883f, 0.8969f, 0.0155f, 0.02725f, intArrayOf(3), variant = 0),
                Sprite("0_BUTTON_PAD_2.png", 0.906f, 0.743f, 0.0154f, 0.02735f, intArrayOf(1), variant = 0),
                Sprite("0_BUTTON_PAD_2.png", 0.93725f, 0.68748f, 0.0154f, 0.02735f, intArrayOf(9), variant = 0),
                Sprite("0_BUTTON_PAD_1.png", 0.9361f, 0.797f, 0.0153f, 0.02723f, intArrayOf(0), variant = 0),
                Sprite("0_BUTTON_PAD_1.png", 0.9675f, 0.741f, 0.0153f, 0.02723f, intArrayOf(8), variant = 0),
                Sprite("1_BUTTON_L.png", 0.06354f, 0.5956f, 0.04196f, 0.02815f, intArrayOf(10), variant = 1),
                Sprite("1_BUTTON_R.png", 0.937f, 0.5956f, 0.04196f, 0.02815f, intArrayOf(11), variant = 1),
                Sprite("1_PAD_UP.png", 0.06474f, 0.69403f, 0.01355f, 0.02164f, intArrayOf(4), variant = 1),
                Sprite("1_PAD_DOWN.png", 0.0656f, 0.78997f, 0.014f, 0.0256f, intArrayOf(5), variant = 1),
                Sprite("1_PAD_LEFT.png", 0.0377f, 0.745f, 0.0135f, 0.026f, intArrayOf(6), variant = 1),
                Sprite("1_PAD_RIGHT.png", 0.09232f, 0.743f, 0.01235f, 0.027f, intArrayOf(7), variant = 1),
                Sprite("1_BUTTON_SYS_DIAG.png", 0.042f, 0.8969f, 0.0155f, 0.02725f, intArrayOf(2), variant = 1),
                Sprite("1_BUTTON_SYS_DIAG.png", 0.0883f, 0.8969f, 0.0155f, 0.02725f, intArrayOf(3), variant = 1),
                Sprite("1_BUTTON_PAD_2.png", 0.906f, 0.743f, 0.0154f, 0.02735f, intArrayOf(1), variant = 1),
                Sprite("1_BUTTON_PAD_2.png", 0.93725f, 0.68748f, 0.0154f, 0.02735f, intArrayOf(9), variant = 1),
                Sprite("1_BUTTON_PAD_1.png", 0.9361f, 0.797f, 0.0153f, 0.02723f, intArrayOf(0), variant = 1),
                Sprite("1_BUTTON_PAD_1.png", 0.9675f, 0.741f, 0.0153f, 0.02723f, intArrayOf(8), variant = 1),
            ),
        ),
        Frame(
            "md", listOf("3 buttons", "6 buttons"), RectF(0.125f, 0f, 0.875f, 1f),
            listOf(
                Sprite("pad_up.png", 0.0688367f, 0.854447f, 0.0235825f, 0.0298959f, intArrayOf(4), variant = 0),
                Sprite("pad_down.png", 0.0690572f, 0.908361f, 0.0241755f, 0.0338905f, intArrayOf(5), variant = 0),
                Sprite("pad_left.png", 0.0523872f, 0.881796f, 0.016966f, 0.0419466f, intArrayOf(6), variant = 0),
                Sprite("pad_right.png", 0.0852862f, 0.884808f, 0.0165595f, 0.0414712f, intArrayOf(7), variant = 0),
                Sprite("button_start.png", 0.9285f, 0.7505f, 0.0231f, 0.018f, intArrayOf(3), variant = 0),
                Sprite("button_a.png", 0.908299f, 0.929f, 0.0150415f, 0.0259638f, intArrayOf(1), variant = 0),
                Sprite("button_b.png", 0.930228f, 0.8822f, 0.0150414f, 0.0259638f, intArrayOf(0), variant = 0),
                Sprite("button_c.png", 0.952898f, 0.929f, 0.0150414f, 0.0259638f, intArrayOf(8), variant = 0),
                Sprite("button_mode.png", 0.9287f, 0.806f, 0.0079f, 0.0143f, intArrayOf(2), variant = 0),
                Sprite("pad_up.png", 0.0688367f, 0.854447f, 0.0235825f, 0.0298959f, intArrayOf(4), variant = 1),
                Sprite("pad_down.png", 0.0690572f, 0.908361f, 0.0241755f, 0.0338905f, intArrayOf(5), variant = 1),
                Sprite("pad_left.png", 0.0523872f, 0.881796f, 0.016966f, 0.0419466f, intArrayOf(6), variant = 1),
                Sprite("pad_right.png", 0.0852862f, 0.884808f, 0.0165595f, 0.0414712f, intArrayOf(7), variant = 1),
                Sprite("button_a.png", 0.8986f, 0.931f, 0.0148f, 0.0263f, intArrayOf(1), variant = 1),
                Sprite("button_b.png", 0.9295f, 0.931f, 0.0148f, 0.0263f, intArrayOf(0), variant = 1),
                Sprite("button_c.png", 0.9605f, 0.931f, 0.0148f, 0.0263f, intArrayOf(8), variant = 1),
                Sprite("button_mode_6b.png", 0.9287f, 0.806f, 0.0079f, 0.0143f, intArrayOf(2), variant = 1),
                Sprite("button_x.png", 0.9024f, 0.8805f, 0.0102f, 0.0185f, intArrayOf(10), variant = 1),
                Sprite("button_y.png", 0.9295f, 0.8805f, 0.0102f, 0.0185f, intArrayOf(9), variant = 1),
                Sprite("button_z.png", 0.9555f, 0.8805f, 0.0102f, 0.0185f, intArrayOf(11), variant = 1),
                Sprite("button_start.png", 0.9285f, 0.7505f, 0.0232231f, 0.0177f, intArrayOf(3), variant = 1),
            ),
        ),
        Frame(
            "neogeo", listOf("Standard"), RectF(0.1854f, 0.0815f, 0.8146f, 0.9185f),
            listOf(),
        ),
        Frame(
            "arcade", listOf("Standard"), RectF(0.1401f, 0.0435f, 0.8578f, 0.9583f),
            listOf(),
        ),
        Frame(
            "atari2600", listOf("Standard"), RectF(0.1688f, 0.1167f, 0.687f, 0.8f),
            listOf(),
        ),
        Frame(
            "atari7800", listOf("Standard"), RectF(0.2198f, 0.1296f, 0.7771f, 0.8676f),
            listOf(),
        ),
        Frame(
            "coleco", listOf("Standard"), RectF(0.125f, 0.0009f, 0.8734f, 0.9981f),
            listOf(),
        ),
        Frame(
            "ws", listOf("Standard"), RectF(0.3203f, 0.1806f, 0.7661f, 0.6917f),
            listOf(),
        ),
        Frame(
            "wsc", listOf("Standard"), RectF(0.3198f, 0.1796f, 0.7667f, 0.6917f),
            listOf(),
        ),
        Frame(
            "sms", listOf("Standard"), RectF(0.1526f, 0.037f, 0.8474f, 0.963f),
            listOf(),
        ),
    )

    fun of(style: Int): Frame? = FRAMES.getOrNull(style - Settings.FIRST_HANDHELD)

    /** Haalt achtergrond en knoppen op. Zonder achtergrond komt er niets; een knop die ontbreekt slaan we over. */
    fun load(frame: Frame, color: Int, base: String, token: String?, maxPx: Int, done: (Art) -> Unit) {
        val folder = "$base/assets/romm/resources/overlays/${frame.id}"
        val variant = color.coerceIn(0, frame.colors.size - 1)
        Img.bitmap("$folder/bg${variant + 1}.png", base, token, maxPx) { background ->
            if (background == null) return@bitmap
            val files = frame.sprites.filter { it.variant < 0 || it.variant == variant }.map { it.file }.distinct()
            val got = HashMap<String, Bitmap>()
            var left = files.size
            if (left == 0) done(Art(frame, background, got, variant))
            for (file in files) Img.bitmap("$folder/$file", base, token, maxPx) {
                if (it != null) got[file] = it
                if (--left == 0) done(Art(frame, background, got, variant))
            }
        }
    }
}
