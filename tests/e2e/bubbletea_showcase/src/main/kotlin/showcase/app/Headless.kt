package showcase.app

import go.charm.land.bubbletea.v2.Cmd
import go.charm.land.bubbletea.v2.KeyDown
import go.charm.land.bubbletea.v2.KeyPressMsg
import go.charm.land.bubbletea.v2.KeyUp
import go.charm.land.bubbletea.v2.QuitMsg
import go.charm.land.bubbletea.v2.newProgram
import go.charm.land.bubbletea.v2.withInput
import go.charm.land.bubbletea.v2.withOutput
import go.charm.land.bubbletea.v2.withWindowSize
import go.strings.Builder
import go.strings.newReader
import showcase.tui.Palette
import showcase.tui.TuiModel

/** A key press as the terminal reader delivers it: `key("j")`, `key("enter")`. */
fun key(name: String): KeyPressMsg {
    val k = KeyPressMsg()
    when (name) {
        "enter" -> k.code = '\r'
        else -> {
            k.code = name[0]
            k.text = name
        }
    }
    return k
}

/** An arrow key: Bubble Tea puts the special keys above the Unicode range (`KeyUp` is 1114113), a gokotlin `Char` is a Go `rune` and holds them (P-182). */
fun arrow(code: Char): KeyPressMsg = KeyPressMsg().apply { this.code = code }

/** A `when` on a key code with the extended keys as branches. */
fun arrowName(k: KeyPressMsg): String = when (k.code) {
    KeyUp -> "up"
    KeyDown -> "down"
    '\r' -> "enter"
    else -> "other"
}

fun check(ok: Boolean, what: String) {
    if (!ok) throw IllegalStateException("FAILED: " + what)
    println("ok: " + what)
}

/**
 * Drives the models without a terminal: `update` is called with the messages Bubble Tea would deliver, and the command results are fed back. This is the
 * Q446 regression: on the old compiler `is KeyPressMsg` / `is TickMsg` / `is FrameMsg` never matched (Go held the value, the test was for a pointer).
 */
fun runHeadless() {
    val board = Board(Palette(true))
    println(board.plain())
    println()

    // KeyPressMsg: the cursor moves
    board.update(key("j"))
    board.update(key("j"))
    board.update(key("k"))
    check(board.tasks.cursor == 1, "j j k leaves the cursor on 'run'")
    check(board.tasks.selected() == "run", "the selection is 'run'")

    // the arrow keys: rune constants above unicode.MaxRune (P-182, GK-046)
    check(KeyUp.code == 1114113 && KeyDown.code == 1114114, "KeyUp and KeyDown are the runes 1114113 and 1114114")
    check(arrowName(arrow(KeyUp)) == "up" && arrowName(arrow(KeyDown)) == "down" && arrowName(key("enter")) == "enter", "a when on the key code matches KeyUp, KeyDown and '\\r'")
    check(arrow(KeyUp).keystroke() == "up", "Bubble Tea reads arrow(KeyUp) as 'up'")
    board.update(arrow(KeyDown))
    check(board.tasks.selected() == "doctor", "KeyDown moves the cursor to 'doctor'")
    board.update(arrow(KeyUp))
    check(board.tasks.selected() == "run", "KeyUp moves it back to 'run'")

    // TickMsg: the spinner advances (the command is the real Bubbles tick of this spinner)
    val before = board.spinner.render()
    val tick = board.spinner.start()()
    val next1 = board.update(tick).second
    check(board.spinner.render() != before, "a TickMsg advances the spinner")
    check(next1 != null, "the spinner asks for the next tick")

    // enter starts the task; StepMsg moves the step
    val started = board.update(key("enter")).second
    check(board.running == "run", "enter starts the selected task")
    check(started != null, "enter returns the work timer and the bar command")
    println(board.plain())
    println()
    for (n in 0 until STEPS) board.update(StepMsg(n))
    check(board.step == STEPS && board.running == "" && board.done == "run", "five StepMsg finish the task")

    // FrameMsg: the bar animates to 100 percent (each update returns the command of the next frame, nil when the spring has settled)
    var c: Cmd? = board.bar.setPercent(1.0)
    var frames = 0
    while (c != null) {
        val next = board.update(c())
        c = next.second
        frames++
    }
    check(frames > 1, "FrameMsg animates the bar over several frames")
    println(board.plain())
    println()
    check(board.plain().contains("100%"), "the bar ends at 100%")

    // q quits
    val q = board.update(key("q")).second
    check(q!!() is QuitMsg, "q returns the quit command")

    // layer 2: a state object and lambdas
    val counter = counterApp(Palette(false))
    counter.update(key("+"))
    counter.update(key("+"))
    counter.update(key("-"))
    check(counter.plain() == "count: 1", "counterApp counts 1")
    println(counter.plain())

    // the real loop, with scripted input and a buffer as output: no terminal
    val loop = counterApp(Palette(false))
    val out = Builder()
    val final = newProgram(loop, withInput(newReader("++-+q"))!!, withOutput(out), withWindowSize(40, 10)).run()
    check((final as TuiModel).plain() == "count: 2", "the loop counted 2 keys of '++-+q' and quit")
}
