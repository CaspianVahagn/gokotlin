package showcase.app

import go.charm.land.bubbletea.v2.Cmd
import go.charm.land.bubbletea.v2.Msg
import go.charm.land.bubbles.v2.progress.FrameMsg
import go.charm.land.bubbles.v2.spinner.TickMsg
import go.charm.land.lipgloss.v2.Top
import go.charm.land.lipgloss.v2.joinHorizontal
import go.charm.land.lipgloss.v2.roundedBorder
import go.time.Millisecond
import showcase.tui.Palette
import showcase.tui.ProgressView
import showcase.tui.SelectView
import showcase.tui.SpinnerView
import showcase.tui.TuiModel
import showcase.tui.after
import showcase.tui.cmds
import showcase.tui.noCmd
import showcase.tui.quitCmd
import showcase.tui.style

/** The message of the work timer: step [n] of the running task is done. A plain class: `Msg` is a Go `any`. */
class StepMsg(val n: Int)

const val STEPS = 5

/**
 * A task board: a list of tasks (`j`/`k`, `enter` runs one), a spinner while it runs and a progress bar that follows the steps. Layer 1 of the DSL:
 * only `onKey`, `onMessage` and `render` are written, the message plumbing of Bubble Tea is not.
 */
class Board(val p: Palette) : TuiModel() {
    val tasks = SelectView(listOf("build", "run", "doctor", "tasks"), p)
    val spinner = SpinnerView(p)
    val bar = ProgressView(p, 24)
    var running = ""
    var step = 0
    var done = ""

    private val title = style { fg(p.accent); bold() }
    private val note = style { fg(p.muted); italic() }
    private val ok = style { fg(p.success); bold() }
    private val box = style { fg(p.subtle); padding(0, 1) }.border(roundedBorder())

    override fun start(): Cmd? = spinner.start()

    override fun onKey(key: String): Cmd? {
        when (key) {
            "q", "ctrl+c" -> return quitCmd()
            "enter" -> if (running == "") {
                running = tasks.selected()
                step = 0
                done = ""
                return cmds(bar.setPercent(0.0), after(Millisecond * 100) { StepMsg(0) })
            }
            else -> tasks.onKey(key)
        }
        return noCmd()
    }

    override fun onMessage(msg: Any?): Cmd? {
        when (msg) {
            is StepMsg -> {
                step = msg.n + 1
                val frame = bar.setPercent(step / STEPS.toDouble())
                if (step >= STEPS) {
                    done = running
                    running = ""
                    return frame
                }
                return cmds(frame, after(Millisecond * 100) { StepMsg(step) })
            }
            is TickMsg -> return spinner.update(msg)
            is FrameMsg -> return bar.update(msg)
        }
        return noCmd()
    }

    override fun render(): String {
        val left = box.render(tasks.render())
        val status = if (running != "") spinner.render() + " running " + running + " (" + step + "/" + STEPS + ")"
            else if (done != "") ok.render("done: " + done)
            else note.render("press enter to run a task")
        val right = title.render("gokt") + "\n" + status + "\n" + bar.render()
        return joinHorizontal(Top, left, "  ", right) + "\n" + note.render("j/k move, enter run, q quit")
    }
}
