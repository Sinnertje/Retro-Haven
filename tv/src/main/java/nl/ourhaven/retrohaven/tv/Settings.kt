package nl.ourhaven.retrohaven.tv

import android.app.Activity
import android.content.Context
import nl.ourhaven.retrohaven.Platform
import nl.ourhaven.retrohaven.Updater

/** Instellingen van de TV-app, te openen vanuit het linkermenu. */
object Settings {
    private fun p(c: Context) = c.getSharedPreferences("tv_settings", Context.MODE_PRIVATE)

    /** Bij het afsluiten van een game zelf een save state maken. */
    fun autoSave(c: Context): Boolean = p(c).getBoolean("auto_save", true)

    /** Hoe het spelbeeld op het scherm staat. */
    const val ORIGINAL = 0
    const val STRETCH = 1
    const val COLOR = 2
    const val PICTURE = 3
    const val COVER = 4
    const val ARCADE = 5
    /** Vanaf hier: handhelds, in de volgorde van [Handheld.FRAMES]. */
    const val FIRST_HANDHELD = 6
    const val HANDHELD_GB = 6
    const val HANDHELD_GBC = 7
    const val HANDHELD_GBA = 8
    /** Vanaf hier: consoleranden. */
    const val FIRST_FRAME = 13
    val SCREENS = arrayOf(
        "Original", "Stretch to fit", "Border: console color", "Border: console picture",
        "Border: game cover", "Border: arcade cabinet",
        "Handheld: Game Boy", "Handheld: Game Boy Color", "Handheld: Game Boy Advance",
        "Handheld: Game Gear", "Handheld: Neo Geo Pocket", "Handheld: Neo Geo Pocket Color",
        "Handheld: Atari Lynx",
        "Frame: NES", "Frame: SNES", "Frame: Mega Drive", "Frame: Neo Geo", "Frame: Arcade",
        "Frame: Atari 2600", "Frame: Atari 7800", "Frame: ColecoVision", "Frame: WonderSwan",
        "Frame: WonderSwan Color", "Frame: Master System",
    )
    fun shortName(i: Int) = SCREENS[i].removePrefix("Border: ").removePrefix("Handheld: ").removePrefix("Frame: ")
    /** Deze systemen krijgen vanzelf hun eigen handheld of rand; de waarde is de plek in [SCREENS]. */
    private val OWN = mapOf(
        "gb" to HANDHELD_GB, "gbc" to HANDHELD_GBC, "gba" to HANDHELD_GBA, "gamegear" to 9,
        "neo-geo-pocket" to 10, "neo-geo-pocket-color" to 11, "lynx" to 12,
        "nes" to 13, "famicom" to 13, "snes" to 14, "sfam" to 14, "genesis" to 15, "segacd" to 15,
        "neogeomvs" to 16, "neogeoaes" to 16, "arcade" to 17, "mame" to 17, "fbneo" to 17,
        "atari2600" to 18, "atari7800" to 19, "colecovision" to 20, "wonderswan" to 21,
        "wonderswan-color" to 22, "sms" to 23,
    )

    /**
     * De schermkeuze voor dit systeem. Bij een systeem met een eigen plaatje is dat dat plaatje, tot je in het
     * pauzemenu iets anders kiest (dat onthouden we per systeem). De rest deelt één keuze.
     */
    fun screen(c: Context, slug: String = ""): Int {
        val own = OWN[slug]
        val i = if (own != null) p(c).getInt("screen_$slug", own) else p(c).getInt("screen", ORIGINAL)
        return i.coerceIn(0, SCREENS.size - 1)
    }

    fun setScreen(c: Context, i: Int, slug: String = "") =
        p(c).edit().putInt(if (slug in OWN) "screen_$slug" else "screen", i).apply()

    /** Gekozen kleur, per handheld. */
    fun frameColor(c: Context, id: String): Int = p(c).getInt("color_$id", 0)
    fun setFrameColor(c: Context, id: String, i: Int) = p(c).edit().putInt("color_$id", i).apply()

    /** Kleuren voor oude Game Boy-games. */
    val GB_COLORS = arrayOf("Gray", "Green", "Color")
    fun gbColors(c: Context): Int = p(c).getInt("gb_colors", 0).coerceIn(0, GB_COLORS.size - 1)
    fun setGbColors(c: Context, i: Int) = p(c).edit().putInt("gb_colors", i).apply()

    fun gbaFix(c: Context): Boolean = p(c).getBoolean("gba_fix", false)
    fun setGbaFix(c: Context, on: Boolean) = p(c).edit().putBoolean("gba_fix", on).apply()

    fun sharp(c: Context): Boolean = p(c).getBoolean("sharp", false)
    fun setSharp(c: Context, on: Boolean) = p(c).edit().putBoolean("sharp", on).apply()

    /** Na hoeveel minuten niets doen de filmpjes beginnen; 0 = uit. */
    fun screensaver(c: Context): Int = p(c).getInt("screensaver", 3)

    private val MINUTES = intArrayOf(1, 3, 5, 0)
    private fun minutesText(m: Int) = if (m == 0) "Off" else if (m == 1) "1 minute" else "$m minutes"

    private fun onOff(on: Boolean) = if (on) "On" else "Off"

    fun show(a: Activity, platforms: List<Platform>, changed: () -> Unit) {
        val menu = SideMenu(a, "Settings")
        menu.row("save", "Auto save on quit", onOff(autoSave(a))) { row ->
            p(a).edit().putBoolean("auto_save", !autoSave(a)).apply()
            row.value = onOff(autoSave(a))
        }
        menu.row("moon", "Screensaver with videos", minutesText(screensaver(a))) { screensaverChoice(a, it) }
        menu.row("screen", "Screen (other games)", shortName(screen(a))) { screenChoice(a, it) }
        menu.line()
        menu.row("grid", "Show systems", "\u203A") { systems(a, platforms, changed) }
        menu.row("info", "Credits", "\u203A") { credits(a) }
        menu.info("Retro Haven, build ${Updater.installedBuild(a)}\nMade by Chris Hermans")
        menu.show()
    }

    private fun screenChoice(a: Activity, from: MenuRow) {
        val menu = SideMenu(a, "Screen (other games)")
        val now = screen(a)
        for ((i, name) in SCREENS.withIndex()) {
            menu.row(if (i == now) "check" else "screen", name) {
                setScreen(a, i)
                from.value = shortName(i)
                menu.dismiss()
            }
        }
        menu.show(now)
    }

    private fun screensaverChoice(a: Activity, from: MenuRow) {
        val menu = SideMenu(a, "Screensaver after")
        val now = screensaver(a)
        for (m in MINUTES) {
            menu.row(if (m == now) "check" else "moon", minutesText(m)) {
                p(a).edit().putInt("screensaver", m).apply()
                from.value = minutesText(m)
                menu.dismiss()
            }
        }
        menu.show(MINUTES.indexOf(now))
    }

    /** On = zichtbaar; bewaard zodra je het menu sluit. */
    private fun systems(a: Activity, platforms: List<Platform>, changed: () -> Unit) {
        val off = Hidden.slugs(a)
        val on = BooleanArray(platforms.size) { platforms[it].slug !in off }
        val menu = SideMenu(a, "Show systems", "Press B when you're done")
        for ((i, p) in platforms.withIndex()) {
            menu.row(null, p.name, onOff(on[i])) { row ->
                on[i] = !on[i]
                row.value = onOff(on[i])
            }
        }
        menu.onClose = {
            // Keuzes voor systemen die nu niet op de server staan blijven zoals ze waren.
            val slugs = HashSet(off)
            platforms.forEachIndexed { i, p -> if (on[i]) slugs.remove(p.slug) else slugs.add(p.slug) }
            if (slugs != off) {
                Hidden.setSlugs(a, slugs)
                changed()
            }
        }
        menu.show()
    }

    private fun credits(a: Activity) {
        val menu = SideMenu(a, "Credits")
        menu.info(
            "Retro Haven is made by Chris Hermans.\n\n" +
                "System artwork: Art Book Next for ES-DE by anthonycaccese.\n" +
                "Outline System Artwork by Joppa Fallston, inspired by denizonm.\n" +
                "License: CC BY-NC-SA 2.0 (non-commercial). Images resized.\n\n" +
                "Full screen system pictures (loaded from your own server): Colorfully Details by Jamesinorbit and Viking."
        )
        menu.row("quit", "Close") { menu.dismiss() }
        menu.show()
    }
}
