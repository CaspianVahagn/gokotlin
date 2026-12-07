package showcase.app

import go.os.args
import showcase.tui.Palette
import showcase.tui.runTui

/**
 * Without arguments: the headless check (`e2eTest` compares its output with `expected.out`). `--tui` runs the task board on the terminal
 * (`--light`: Rose Pine Dawn).
 */
fun main() {
    val a = args.toList()
    if (a.contains("--tui")) {
        runTui(Board(Palette(!a.contains("--light"))))
        return
    }
    runHeadless()
}
