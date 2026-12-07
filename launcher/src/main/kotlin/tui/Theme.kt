package gokotlin.tui

import go.charm.land.huh.v2.FieldStyles
import go.charm.land.huh.v2.Styles
import go.charm.land.huh.v2.Theme
import go.charm.land.huh.v2.themeBase
import go.charm.land.lipgloss.v2.color
import go.charm.land.lipgloss.v2.lightDark
import go.charm.land.lipgloss.v2.newStyle

/**
 * The Rose Pine palette: `main` on a dark terminal, `dawn` on a light one. Every role is one pair of hex colours; the semantic names are the ones of the
 * launcher output (error = love, warning = gold, success = pine, info = foam, accent = iris).
 */
object Palette {
    /** Error: love. */
    const val LOVE_MAIN = "#eb6f92"
    const val LOVE_DAWN = "#b4637a"

    /** Warning: gold. */
    const val GOLD_MAIN = "#f6c177"
    const val GOLD_DAWN = "#ea9d34"

    /** Success: pine. */
    const val PINE_MAIN = "#31748f"
    const val PINE_DAWN = "#286983"

    /** Info: foam. */
    const val FOAM_MAIN = "#9ccfd8"
    const val FOAM_DAWN = "#56949f"

    /** Accent: iris. */
    const val IRIS_MAIN = "#c4a7e7"
    const val IRIS_DAWN = "#907aa9"

    /** Muted text (descriptions, placeholders). */
    const val MUTED_MAIN = "#6e6a86"
    const val MUTED_DAWN = "#9893a5"

    /** Subtle text (blurred titles, unselected options). */
    const val SUBTLE_MAIN = "#908caa"
    const val SUBTLE_DAWN = "#797593"

    /** Normal text. */
    const val TEXT_MAIN = "#e0def4"
    const val TEXT_DAWN = "#575279"

    /** Highlight of the focused option. */
    const val HIGHLIGHT_MAIN = "#403d52"
    const val HIGHLIGHT_DAWN = "#dfdad9"
}

/**
 * The Rose Pine theme of huh. huh calls [theme] with the background it queried, so a light terminal gets `dawn` without code of ours; [dark] forces one
 * of the two (`GOKT_THEME=dark|light`, tests).
 */
class RosePine(
    /** True: always `main`; false: always `dawn`; null: what the terminal says. */
    val dark: Boolean? = null,
) : Theme {
    /** The huh styles for a terminal with a dark ([isDark]) or light background. */
    override fun theme(isDark: Boolean): Styles? {
        val dk = dark ?: isDark
        val s = themeBase(dk)!!
        val pick = lightDark(dk)
        // Q451: every style assignment of a value-receiver builder chain is a statement of its own
        val iris = pick(color(Palette.IRIS_DAWN)!!, color(Palette.IRIS_MAIN)!!)
        val love = pick(color(Palette.LOVE_DAWN)!!, color(Palette.LOVE_MAIN)!!)
        val pine = pick(color(Palette.PINE_DAWN)!!, color(Palette.PINE_MAIN)!!)
        val foam = pick(color(Palette.FOAM_DAWN)!!, color(Palette.FOAM_MAIN)!!)
        val gold = pick(color(Palette.GOLD_DAWN)!!, color(Palette.GOLD_MAIN)!!)
        val muted = pick(color(Palette.MUTED_DAWN)!!, color(Palette.MUTED_MAIN)!!)
        val subtle = pick(color(Palette.SUBTLE_DAWN)!!, color(Palette.SUBTLE_MAIN)!!)
        val text = pick(color(Palette.TEXT_DAWN)!!, color(Palette.TEXT_MAIN)!!)
        val highlight = pick(color(Palette.HIGHLIGHT_DAWN)!!, color(Palette.HIGHLIGHT_MAIN)!!)
        val f = s.focused
        f.base = f.base.borderForeground(iris)
        f.card = f.base
        f.title = f.title.foreground(iris).bold(true)
        f.noteTitle = f.noteTitle.foreground(iris).bold(true).marginBottom(1)
        f.directory = f.directory.foreground(iris)
        f.description = f.description.foreground(muted)
        f.errorIndicator = f.errorIndicator.foreground(love)
        f.errorMessage = f.errorMessage.foreground(love)
        f.selectSelector = f.selectSelector.foreground(gold)
        f.nextIndicator = f.nextIndicator.foreground(gold)
        f.prevIndicator = f.prevIndicator.foreground(gold)
        f.option = f.option.foreground(text)
        f.multiSelectSelector = f.multiSelectSelector.foreground(gold)
        f.selectedOption = f.selectedOption.foreground(foam)
        f.selectedPrefix = newStyle().foreground(pine).setString("✓ ")
        f.unselectedPrefix = newStyle().foreground(muted).setString("• ")
        f.unselectedOption = f.unselectedOption.foreground(text)
        f.focusedButton = f.focusedButton.foreground(text).background(iris)
        f.next = f.focusedButton
        f.blurredButton = f.blurredButton.foreground(text).background(highlight)
        f.textInput.cursor = f.textInput.cursor.foreground(foam)
        f.textInput.placeholder = f.textInput.placeholder.foreground(muted)
        f.textInput.prompt = f.textInput.prompt.foreground(gold)
        f.textInput.text = f.textInput.text.foreground(text)
        val b = f.copy() // Blurred starts as a copy of Focused, as in huh's own themes
        b.base = f.base.borderStyle(go.charm.land.lipgloss.v2.hiddenBorder())
        b.card = b.base
        b.title = f.title.foreground(subtle).bold(false)
        b.nextIndicator = newStyle()
        b.prevIndicator = newStyle()
        s.blurred = b
        s.group.title = f.title
        s.group.description = f.description
        return s
    }
}

/**
 * A theme without colours: huh's base theme with the colours of the buttons and the placeholder taken out. Used in accessible mode and with `NO_COLOR`,
 * where a colour escape sequence would be noise (huh writes the theme's sequences even in accessible mode, Q463).
 */
class NoColorTheme : Theme {
    /** The base styles, without colours. */
    override fun theme(isDark: Boolean): Styles? {
        val s = themeBase(isDark)!!
        val f = s.focused
        f.focusedButton = newStyle().padding(0, 2).marginRight(1).reverse(true)
        f.blurredButton = newStyle().padding(0, 2).marginRight(1)
        f.textInput.placeholder = newStyle()
        s.blurred = f.copy()
        return s
    }
}
