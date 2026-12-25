package nl.ourhaven.retrohaven

/** Waar op het scherm een onderdeel van de controller staat. Afstanden (dx, dy) zijn in "u": een eenheid die met het scherm meeschaalt. */
enum class Anchor { L, R, TL, TR, SEL, STA }

sealed class El { abstract val anchor: Anchor; abstract val dx: Float; abstract val dy: Float }

/** Kruis (digitaal). Stuurt de libretro-knoppen 4 t/m 7. */
class DpadEl(override val anchor: Anchor, override val dx: Float = 0f, override val dy: Float = 0f, val r: Float = 0.46f) : El()

/** Analoge stick. axis is 16 (linker stick) of 20 (rechter stick). */
class StickEl(override val anchor: Anchor, override val dx: Float, override val dy: Float, val r: Float, val axis: Int) : El()

/** Ronde knop. Een idx van 16 of hoger is een stickrichting (die wordt dan voluit ingedrukt). */
class BtnEl(override val anchor: Anchor, override val dx: Float, override val dy: Float, val r: Float, val label: String, val idx: Int) : El()

/** Langwerpige knop (Start, Select, schouderknoppen). */
class PillEl(override val anchor: Anchor, override val dx: Float, override val dy: Float, val w: Float, val h: Float, val label: String, val idx: Int) : El()

class PadSpec(val name: String, val scale: Float, val els: List<El>, val floating: Boolean = true)

/** Vaste naam van een onderdeel, waarmee de eigen indeling per knop wordt bewaard. */
fun El.key(): String = when (this) {
    is DpadEl -> "dpad"
    is StickEl -> "stick$axis"
    is BtnEl -> "b$idx$label"
    is PillEl -> "p$idx$label"
}

/**
 * De knopindeling per systeem. De knopnummers zijn die van libretro:
 * B=0 Y=1 Select=2 Start=3 Up=4 Down=5 Left=6 Right=7 A=8 X=9 L=10 R=11 L2=12 R2=13.
 * Het verband tussen die nummers en de knoppen van elke console komt uit de documentatie van de emulators (cores).
 */
object Pads {
    /** Geen knop van de console: wisselt bij de DS van scherm, dit handelt de app zelf af. */
    const val SWAP = 30
    private val B = 0
    private val Y = 1
    private val SELECT = 2
    private val START = 3
    private val A = 8
    private val X = 9
    private val L1 = 10
    private val R1 = 11
    private val L2 = 12
    private val R2 = 13

    /** Zoekt het soort controller bij een systeem, op naam en anders op de korte naam (slug). */
    fun kind(slug: String, name: String): String? {
        val n = name.lowercase()
        val s = slug.lowercase().filter { it.isLetterOrDigit() }
        return when {
            n == "arcade" || s == "arcade" -> "arcade"
            n.contains("neo geo pocket") || s == "ngp" || s == "ngpc" -> "ngp"
            n.contains("neo geo") || s.startsWith("neogeo") -> "neogeo"
            n.contains("2600") || s == "atari2600" -> "a2600"
            n.contains("7800") || s == "atari7800" -> "a7800"
            n.contains("jaguar") || s.contains("jaguar") -> "jaguar"
            n.contains("lynx") || s.contains("lynx") -> "lynx"
            n.contains("coleco") || s.contains("coleco") -> "coleco"
            n.contains("game boy advance") || s == "gba" -> "gba"
            n.contains("game boy") || s == "gb" || s == "gbc" -> "gb"
            n.contains("nintendo 64") || s == "n64" -> "n64"
            n.contains("nintendo ds") || s == "nds" -> "ds"
            n.contains("super nintendo") || s == "snes" || s == "sfam" -> "snes"
            n.contains("nintendo entertainment") || s == "nes" || s == "famicom" -> "nes"
            n.contains("playstation") || s == "ps" || s == "psx" -> "ps"
            n.contains("32x") || s.contains("32x") || s == "sega32" -> "md"
            n.contains("game gear") || s == "gamegear" || s == "gg" -> "gg"
            n.contains("master system") || s == "sms" -> "ms"
            n.contains("sg-1000") || n.contains("sg1000") || s == "sg1000" -> "ms"
            n.contains("sega cd") || n.contains("mega-cd") || n.contains("mega cd") || s == "segacd" || s == "megacd" || s == "scd" -> "md"
            n.contains("mega drive") || n.contains("genesis") || s == "genesis" || s == "megadrive" -> "md"
            n.contains("saturn") || s.contains("saturn") -> "saturn"
            n.contains("wonderswan") || s.contains("wonderswan") -> "ws"
            else -> null
        }
    }

    private fun shoulders(l: String = "L", li: Int = L1, r: String = "R", ri: Int = R1): List<El> = listOf(
        PillEl(Anchor.TL, 0f, 0f, 0.62f, 0.2f, l, li),
        PillEl(Anchor.TR, 0f, 0f, 0.62f, 0.2f, r, ri)
    )

    private fun pills(select: String = "SELECT", sel: Int = SELECT, start: String = "START", sta: Int = START): List<El> = listOf(
        PillEl(Anchor.SEL, 0f, 0f, 0.4f, 0.13f, select, sel),
        PillEl(Anchor.STA, 0f, 0f, 0.4f, 0.13f, start, sta)
    )

    private fun startOnly(label: String = "START", idx: Int = START): List<El> = listOf(
        PillEl(Anchor.STA, 0f, 0f, 0.4f, 0.13f, label, idx)
    )

    private fun diamond(idy: Float = 0f, r: Float = 0.2f, d: Float = 0.27f, bottom: String = "B", right: String = "A", top: String = "X", left: String = "Y"): List<El> = listOf(
        BtnEl(Anchor.R, d, idy, r, right, A),
        BtnEl(Anchor.R, 0f, d + idy, r, bottom, B),
        BtnEl(Anchor.R, 0f, -d + idy, r, top, X),
        BtnEl(Anchor.R, -d, idy, r, left, Y)
    )

    private fun two(bLabel: String = "B", aLabel: String = "A", bIdx: Int = B, aIdx: Int = A): List<El> = listOf(
        BtnEl(Anchor.R, -0.3f, 0.1f, 0.25f, bLabel, bIdx),
        BtnEl(Anchor.R, 0.3f, -0.1f, 0.25f, aLabel, aIdx)
    )

    private fun row3(labels: List<String>, idxs: List<Int>, y: Float, r: Float): List<El> =
        labels.indices.map { i -> BtnEl(Anchor.R, (i - 1) * 0.43f, y, r, labels[i], idxs[i]) }

    fun spec(kind: String): PadSpec? = when (kind) {
        "nes" -> PadSpec("NES", 1f, listOf<El>(DpadEl(Anchor.L)) + two() + pills())
        "snes" -> PadSpec("SNES", 1f, listOf<El>(DpadEl(Anchor.L)) + diamond() + shoulders() + pills())
        // de DS heeft een touchscreen: een zwevende stick zou aanrakingen van het spel opvangen
        "ds" -> PadSpec("Nintendo DS", 1f, listOf<El>(DpadEl(Anchor.L)) + diamond() + shoulders() + pills() +
            PillEl(Anchor.TR, 0f, 0.22f, 0.4f, 0.17f, "\u21C4 SWAP", SWAP), floating = false)
        "gb" -> PadSpec("Game Boy", 1f, listOf<El>(DpadEl(Anchor.L)) + two() + pills())
        "gba" -> PadSpec("Game Boy Advance", 1f, listOf<El>(DpadEl(Anchor.L)) + two() + shoulders() + pills())
        "md" -> PadSpec(
            "Mega Drive", 1f,
            listOf<El>(DpadEl(Anchor.L)) +
                row3(listOf("X", "Y", "Z"), listOf(L1, X, R1), -0.26f, 0.15f) +
                row3(listOf("A", "B", "C"), listOf(Y, B, A), 0.16f, 0.19f) +
                pills("MODE", SELECT, "START", START)
        )
        // Standaard Mega Drive-controller met 3 knoppen (A, B, C en Start).
        "md3" -> PadSpec(
            "Mega Drive", 1f,
            listOf<El>(DpadEl(Anchor.L)) + row3(listOf("A", "B", "C"), listOf(Y, B, A), 0f, 0.19f) + startOnly()
        )
        // De Master System en SG-1000 hebben geen Start: "Press Start" is daar knop 1, en het libretro-Start-signaal is Pauze.
        "ms" -> PadSpec("Master System", 1f, listOf<El>(DpadEl(Anchor.L)) + two("1", "2") + pills("PAUSE", START, "START", B))
        "gg" -> PadSpec("Game Gear", 1f, listOf<El>(DpadEl(Anchor.L)) + two("1", "2") + startOnly())
        "saturn" -> PadSpec(
            "Saturn", 0.88f,
            listOf<El>(DpadEl(Anchor.L)) +
                row3(listOf("X", "Y", "Z"), listOf(Y, X, L1), -0.26f, 0.15f) +
                row3(listOf("A", "B", "C"), listOf(B, A, R1), 0.16f, 0.19f) +
                shoulders("L", L2, "R", R2) + startOnly()
        )
        "n64" -> PadSpec(
            "Nintendo 64", 0.8f,
            listOf<El>(
                DpadEl(Anchor.L, 0f, -0.7f, 0.2f),
                StickEl(Anchor.L, 0f, 0.12f, 0.36f, 16),
                BtnEl(Anchor.R, -0.3f, 0.3f, 0.21f, "A", B),
                BtnEl(Anchor.R, -0.63f, 0.12f, 0.21f, "B", Y),
                BtnEl(Anchor.R, 0.13f, -0.32f, 0.14f, "C▲", 23),
                BtnEl(Anchor.R, 0.13f, 0.22f, 0.14f, "C▼", 22),
                BtnEl(Anchor.R, -0.11f, -0.05f, 0.14f, "C◀", 21),
                BtnEl(Anchor.R, 0.37f, -0.05f, 0.14f, "C▶", 20),
                PillEl(Anchor.TL, 0f, 0f, 0.62f, 0.2f, "L", L1),
                PillEl(Anchor.TL, 0f, 0.26f, 0.62f, 0.2f, "Z", L2),
                PillEl(Anchor.TR, 0f, 0f, 0.62f, 0.2f, "R", R1)
            ) + startOnly()
        )
        "ps" -> PadSpec(
            "PlayStation", 0.85f,
            listOf<El>(
                DpadEl(Anchor.L, 0f, -0.35f, 0.34f),
                StickEl(Anchor.L, 0.1f, 0.5f, 0.28f, 16),
                StickEl(Anchor.R, -0.1f, 0.5f, 0.28f, 20)
            ) + diamond(-0.35f, 0.16f, 0.24f, "✕", "○", "△", "□") + listOf<El>(
                PillEl(Anchor.TL, 0f, 0f, 0.5f, 0.17f, "L1", L1),
                PillEl(Anchor.TL, 0f, 0.24f, 0.5f, 0.17f, "L2", L2),
                PillEl(Anchor.TR, 0f, 0f, 0.5f, 0.17f, "R1", R1),
                PillEl(Anchor.TR, 0f, 0.24f, 0.5f, 0.17f, "R2", R2)
            ) + pills()
        )
        "arcade" -> PadSpec(
            "Arcade", 1f,
            listOf<El>(DpadEl(Anchor.L)) +
                row3(listOf("1", "2", "3"), listOf(Y, X, L1), -0.24f, 0.18f) +
                row3(listOf("4", "5", "6"), listOf(B, A, R1), 0.2f, 0.18f) +
                pills("COIN", SELECT, "START", START)
        )
        "neogeo" -> PadSpec(
            "Neo Geo", 1f,
            listOf<El>(
                DpadEl(Anchor.L),
                BtnEl(Anchor.R, -0.55f, 0.2f, 0.19f, "A", B),
                BtnEl(Anchor.R, -0.18f, 0.04f, 0.19f, "B", A),
                BtnEl(Anchor.R, 0.18f, -0.12f, 0.19f, "C", Y),
                BtnEl(Anchor.R, 0.55f, -0.28f, 0.19f, "D", X)
            ) + pills("COIN", SELECT, "START", START)
        )
        "ngp" -> PadSpec("Neo Geo Pocket", 1f, listOf<El>(DpadEl(Anchor.L)) + two() + startOnly("OPTION"))
        "a2600" -> PadSpec(
            "Atari 2600", 1f,
            listOf<El>(DpadEl(Anchor.L), BtnEl(Anchor.R, 0f, 0f, 0.32f, "FIRE", B)) + pills("SELECT", SELECT, "RESET", START)
        )
        "a7800" -> PadSpec("Atari 7800", 1f, listOf<El>(DpadEl(Anchor.L)) + two("1", "2") + pills("SELECT", SELECT, "PAUSE", START))
        "jaguar" -> PadSpec(
            "Atari Jaguar", 1f,
            listOf<El>(DpadEl(Anchor.L)) +
                row3(listOf("A", "B", "C"), listOf(B, A, Y), 0f, 0.19f) +
                pills("OPTION", SELECT, "PAUSE", START)
        )
        "lynx" -> PadSpec("Atari Lynx", 1f, listOf<El>(DpadEl(Anchor.L)) + two() + shoulders("OPT 1", L1, "OPT 2", R1) + startOnly("PAUSE"))
        "coleco" -> PadSpec(
            "ColecoVision", 1f,
            listOf<El>(DpadEl(Anchor.L)) + two("1", "2") + pills("SELECT", SELECT, "START", START)
        )
        "ws" -> PadSpec("WonderSwan", 1f, listOf<El>(DpadEl(Anchor.L)) + two() + startOnly())
        else -> null
    }
}
