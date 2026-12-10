package showcase.tui

import go.charm.land.bubbles.v2.progress.withColors
import go.charm.land.bubbles.v2.progress.withWidth
import go.charm.land.bubbles.v2.spinner.dot
import go.charm.land.bubbles.v2.spinner.withSpinner
import go.charm.land.bubbles.v2.spinner.withStyle
import go.charm.land.bubbletea.v2.Cmd
import go.charm.land.bubbletea.v2.Msg
import go.charm.land.lipgloss.v2.newStyle
import go.charm.land.bubbles.v2.progress.Model as Bar
import go.charm.land.bubbles.v2.spinner.Model as Spin

/** A Bubbles spinner: [start] returns the first tick, [update] must be given every message (it ignores the foreign ones). */
class SpinnerView(p: Palette) {
    private var m: Spin = go.charm.land.bubbles.v2.spinner.new(withSpinner(dot)!!, withStyle(style { fg(p.info) })!!)

    fun start(): Cmd = { m.tick() }

    fun update(msg: Msg): Cmd? {
        val (next, c) = m.update(msg)
        m = next
        return c
    }

    fun render(): String = m.view()
}

/** A Bubbles progress bar with an animated (spring) percentage: [setPercent] returns the command that drives the animation. */
class ProgressView(p: Palette, width: Int) {
    private var m: Bar = go.charm.land.bubbles.v2.progress.new(withColors(p.accent, p.info)!!, withWidth(width)!!)

    fun setPercent(percent: Double): Cmd = m.setPercent(percent)!!

    fun update(msg: Msg): Cmd? {
        val (next, c) = m.update(msg)
        m = next
        return c
    }

    fun render(): String = m.view()
}

/** A key-driven list: [onKey] moves the cursor for `j`/`k`/`down`/`up` and returns whether it used the key. */
class SelectView(val items: List<String>, val p: Palette) {
    var cursor = 0
    private val on = style { fg(p.accent); bold() }
    private val off = style { fg(p.muted) }

    fun selected(): String = items[cursor]

    fun onKey(key: String): Boolean {
        when (key) {
            "down", "j" -> if (cursor < items.size - 1) cursor++
            "up", "k" -> if (cursor > 0) cursor--
            else -> return false
        }
        return true
    }

    fun render(): String {
        val sb = StringBuilder()
        for ((i, item) in items.withIndex()) {
            if (i > 0) sb.append('\n')
            if (i == cursor) sb.append(on.render("> " + item)) else sb.append(off.render("  " + item))
        }
        return sb.toString()
    }
}
