package showcase.app

import showcase.tui.Palette
import showcase.tui.TuiModel
import showcase.tui.noCmd
import showcase.tui.quitCmd
import showcase.tui.style
import showcase.tui.tuiApp

class Count(var n: Int = 0)

/** Layer 2 of the DSL: a state object and two lambdas, no class, no `Msg`. */
fun counterApp(p: Palette): TuiModel {
    val num = style { fg(p.accent); bold() }
    return tuiApp(Count()) {
        onKey { s, k ->
            when (k) {
                "+", "up" -> s.n++
                "-", "down" -> s.n--
                "q" -> return@onKey quitCmd()
            }
            noCmd()
        }
        render { s -> "count: " + num.render(s.n.toString()) }
    }
}
