package showcase.tui

import go.charm.land.lipgloss.v2.color
import go.charm.land.lipgloss.v2.lightDark
import go.image.color.Color

/**
 * The Rose Pine palette: `main` on a dark terminal, `dawn` on a light one.
 *
 * Copied from `launcher/src/main/kotlin/tui/Theme.kt` (the source of the hex values) on purpose: the launcher must not import the showcase, and a shared package
 * across the two Go modules is not worth it (P-109). Change the colours there first.
 */
class Palette(val dark: Boolean) {
    private fun pick(dawn: String, main: String): Color = lightDark(dark)!!(color(dawn)!!, color(main)!!)

    val text = pick("#575279", "#e0def4")
    val subtle = pick("#797593", "#908caa")
    val muted = pick("#9893a5", "#6e6a86")
    val accent = pick("#907aa9", "#c4a7e7")
    val info = pick("#56949f", "#9ccfd8")
    val success = pick("#286983", "#31748f")
    val warning = pick("#ea9d34", "#f6c177")
    val error = pick("#b4637a", "#eb6f92")
}
