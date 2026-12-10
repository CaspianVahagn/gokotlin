package showcase.tui

import go.charm.land.bubbletea.v2.Cmd
import go.charm.land.bubbletea.v2.KeyPressMsg
import go.charm.land.bubbletea.v2.Model
import go.charm.land.bubbletea.v2.Msg
import go.charm.land.bubbletea.v2.View
import go.charm.land.bubbletea.v2.batch
import go.charm.land.bubbletea.v2.newProgram
import go.charm.land.bubbletea.v2.newView
import go.charm.land.bubbletea.v2.quit
import go.charm.land.bubbletea.v2.tick
import go.charm.land.lipgloss.v2.Style
import go.charm.land.lipgloss.v2.newStyle
import go.github.com.charmbracelet.x.ansi.strip
import go.image.color.Color
import go.time.Duration

// ---- helpers over Bubble Tea ----

/** A command that quits the program. */
fun quitCmd(): Cmd? = { quit()!! }

/** No command: a Go `nil` Cmd. */
fun noCmd(): Cmd? = null

/** A command that delivers [msg] after [d]: `after(Millisecond * 100) { StepMsg(1) }`. */
fun after(d: Duration, msg: () -> Any): Cmd = tick(d) { t -> msg() }!!

/** Runs [model] on the terminal. */
fun runTui(model: TuiModel) {
    newProgram(model).run()
}

// ---- Lip Gloss style DSL ----

/** Collects the Lip Gloss calls of a `style { }` block, so the block reads as a list of properties. */
class StyleScope(var s: Style) {
    fun fg(c: Color) { s = s.foreground(c) }
    fun bg(c: Color) { s = s.background(c) }
    fun bold() { s = s.bold(true) }
    fun italic() { s = s.italic(true) }
    fun padding(v: Int, h: Int) { s = s.padding(v, h) }
}

/** `style { fg(p.accent); bold() }` is a Lip Gloss `Style`. (The Go has `rt.Ptr(s.S.Foreground(c))`: a Kotlin class holds the Go struct `Style` by pointer.) */
inline fun style(block: StyleScope.() -> Unit): Style {
    val sc = StyleScope(newStyle())
    sc.block()
    return sc.s
}

// ---- layer 1: a model class ----

/**
 * Layer 1: hides `Msg` (a Go `any`), the `(Model, Cmd)` result and the `View` value. A subclass overrides [start], [onKey], [onMessage] and [render].
 * [onKey] gets the keystroke text (`"j"`, `"enter"`, `"ctrl+c"`); everything else, the messages of Bubbles included, goes to [onMessage].
 */
abstract class TuiModel : Model {
    open val altScreen: Boolean = false
    open fun start(): Cmd? = noCmd()
    open fun onKey(key: String): Cmd? = noCmd()
    open fun onMessage(msg: Any?): Cmd? = noCmd()
    abstract fun render(): String

    override fun init(): Cmd? = start()

    override fun update(p0: Msg): Pair<Model?, Cmd?> {
        val m: Any? = p0
        val c = when (m) {
            is KeyPressMsg -> onKey(m.keystroke())
            else -> onMessage(m)
        }
        return Pair(this, c)
    }

    override fun view(): View {
        val v = newView(render())
        v.altScreen = altScreen
        return v
    }

    /** The current view as plain text: the Lip Gloss escape sequences are stripped, so a frame does not depend on the colour profile. */
    fun plain(): String = strip(view().content)
}

/** Runs the commands together (`tea.Batch`). */
fun cmds(vararg c: Cmd): Cmd? = batch(*c)

// ---- layer 2: a state and four lambdas ----

/** The lambdas of a [tuiApp]; each one gets the state, which is a plain mutable Kotlin object. */
class TuiAppBuilder<S> {
    var startFn: (S) -> Cmd? = { s -> noCmd() }
    var keyFn: (S, String) -> Cmd? = { s, k -> noCmd() }
    var messageFn: (S, Any?) -> Cmd? = { s, m -> noCmd() }
    var renderFn: (S) -> String = { s -> "" }

    fun start(f: (S) -> Cmd?) { startFn = f }
    fun onKey(f: (S, String) -> Cmd?) { keyFn = f }
    fun onMessage(f: (S, Any?) -> Cmd?) { messageFn = f }
    fun render(f: (S) -> String) { renderFn = f }
}

/** The model of [tuiApp]: [TuiModel] over a state of type [S]. */
class StateModel<S>(val state: S, val b: TuiAppBuilder<S>) : TuiModel() {
    override fun start(): Cmd? = b.startFn(state)
    override fun onKey(key: String): Cmd? = b.keyFn(state, key)
    override fun onMessage(msg: Any?): Cmd? = b.messageFn(state, msg)
    override fun render(): String = b.renderFn(state)
}

/**
 * Layer 2: `tuiApp(State()) { onKey { s, k -> ...; noCmd() }; render { s -> "..." } }`.
 */
fun <S> tuiApp(initial: S, block: TuiAppBuilder<S>.() -> Unit): TuiModel {
    val b = TuiAppBuilder<S>()
    b.block()
    return StateModel(initial, b)
}
