package gokotlin.tui

import go.charm.land.bubbles.v2.progress.new as newBar
import go.charm.land.bubbles.v2.progress.withColors
import go.charm.land.bubbles.v2.progress.withWidth
import go.charm.land.huh.v2.Field
import go.charm.land.huh.v2.Group
import go.charm.land.huh.v2.Theme
import go.charm.land.huh.v2.newForm
import go.charm.land.huh.v2.newGroup
import go.charm.land.huh.v2.spinner.dots
import go.charm.land.huh.v2.spinner.new as newSpinner
import go.charm.land.lipgloss.v2.color
import go.charm.land.lipgloss.v2.lightDark
import go.charm.land.lipgloss.v2.newStyle
import go.fmt.fprint
import go.fmt.fprintln
import go.io.Reader
import go.io.Writer
import go.os.File
import go.os.stdin
import go.os.stdout

/** The meaning of a colour in the output: the roles of the Rose Pine palette (pine ok, gold warning, love error, foam info, iris accent, muted). */
enum class Role { OK, WARNING, ERROR, INFO, ACCENT, MUTED }

/** A prompt was cancelled (Ctrl+C) or the terminal failed: the form did not complete. */
class TuiException(message: String) : Exception(message)

/** What a failed huh run says to the user: Ctrl+C is huh's `user aborted` in a form and `program was killed: program was interrupted` in a spinner, both are "user aborted". */
fun abortMessage(e: Exception): String {
    val m = e.message ?: return "the form was cancelled"
    return if (m.contains("interrupted") || m.contains("killed")) "user aborted" else m
}

/** The groups of a form; fill it with [group]. */
class FormBuilder {
    /** The groups in the order they were declared. */
    val groups = ArrayList<GroupBuilder>()

    /** The line printed when the form took its defaults because nobody could answer (`--yes`, no terminal); null prints nothing. */
    var defaultLine: String? = null

    /** A group is one page of the form (huh `Group`): its fields are shown together. */
    fun <R> group(title: String = "", description: String = "", init: GroupBuilder.() -> R): R {
        val g = GroupBuilder(title, description)
        val result = g.init()
        groups.add(g)
        return result
    }

    /** The line printed when the form took its defaults ([defaultLine]). */
    fun onDefault(line: String) {
        defaultLine = line
    }
}

/** The fields of one group. Each call returns the [Answer] holder of the field, filled after the form ran. */
class GroupBuilder(
    /** The title of the page; empty for none. */
    val title: String,
    /** The text under the title; empty for none. */
    val description: String,
) {
    /** The fields in the order they were declared. */
    val items = ArrayList<Item>()

    /** A text that is shown and needs no answer. */
    fun note(title: String, body: String = "") {
        items.add(NoteItem(title, body))
    }

    /** A choice from the options declared in [init] with `option(label, value)`; the answer is the value of the chosen option (the first one, or the `default = true` one, before the form ran). */
    fun <T> select(title: String, description: String = "", init: SelectBuilder<T>.() -> Unit): Answer<T> {
        val builder = SelectBuilder<T>()
        builder.init()
        if (builder.choices.isEmpty()) throw IllegalArgumentException("select \"$title\" has no option")
        val answer = Answer(builder.choices[builder.defaultIndex].value)
        items.add(SelectItem(title, description, builder, answer))
        return answer
    }

    /** Several choices from the options declared in [init]; the answer is the list of the chosen values in the order of the options (the `default = true` ones before the form ran). */
    fun <T> multiSelect(title: String, description: String = "", init: SelectBuilder<T>.() -> Unit): Answer<List<T>> {
        val builder = SelectBuilder<T>()
        builder.init()
        if (builder.choices.isEmpty()) throw IllegalArgumentException("multiSelect \"$title\" has no option")
        val first = ArrayList<T>()
        for (i in builder.defaults) first.add(builder.choices[i].value)
        val answer = Answer<List<T>>(first)
        items.add(MultiSelectItem(title, description, builder, answer))
        return answer
    }

    /** A yes / no question; [default] is the answer when the user just presses Enter and under `--yes`. */
    fun confirm(title: String, default: Boolean = true, description: String = ""): Answer<Boolean> {
        val answer = Answer(default)
        items.add(ConfirmItem(title, description, answer))
        return answer
    }

    /** A line of text; [default] is the initial text and the answer under `--yes`; `validate { }` in [init] rejects a text with a message. */
    fun input(title: String, default: String = "", description: String = "", init: InputBuilder.() -> Unit = {}): Answer<String> {
        val builder = InputBuilder()
        builder.init()
        val answer = Answer(default)
        items.add(InputItem(title, description, builder, answer))
        return answer
    }
}

/**
 * The user interface of one run: the decision [ui] of [uiMode], the streams and the environment. Every helper has its plain fallback inside, so the code that
 * uses it never asks whether it is on a terminal.
 *
 * [input] and [output] are the streams of the process when null. The forms, the spinner and the progress line draw on [output]; a program whose stdout
 * carries data (the launcher) passes stderr.
 */
class Tui(
    /** The decision of [uiMode]. */
    val ui: Ui,
    /** The environment ([processEnv]); `GOKT_THEME=dark|light` is read from it. */
    val env: Map<String, String> = processEnv(),
    private val input: Reader? = null,
    private val output: Writer? = null,
) {
    companion object {
        /** The [Tui] of the process: [flags] and the environment decide, [out] is where the interface draws (stdout by default). */
        fun process(flags: UiFlags, out: File? = stdout): Tui {
            val env = processEnv()
            return Tui(uiMode(env, processStream(stdin), processStream(out), flags), env, null, out)
        }
    }

    private val lines: Lines by lazy { Lines(input ?: stdin, output ?: stdout) }

    private fun writer(): Writer? = output ?: stdout

    private fun theme(): Theme = if (!ui.colors) NoColorTheme() else RosePine(darkOverride())

    private fun darkOverride(): Boolean? {
        val name = env["GOKT_THEME"] ?: ""
        return if (name == "dark") true else if (name == "light") false else null
    }

    /**
     * [text] in the colour of [role] on a terminal that shows colours (the doctor lines, the palette); the text unchanged in plain and accessible mode and with `NO_COLOR`,
     * so a plain run never has an escape sequence.
     */
    fun paint(role: Role, text: String): String {
        if (!ui.colors) return text
        val pick = lightDark(darkOverride() ?: true)!!
        val tone = when (role) {
            Role.OK -> pick(color(Palette.PINE_DAWN)!!, color(Palette.PINE_MAIN)!!)
            Role.WARNING -> pick(color(Palette.GOLD_DAWN)!!, color(Palette.GOLD_MAIN)!!)
            Role.ERROR -> pick(color(Palette.LOVE_DAWN)!!, color(Palette.LOVE_MAIN)!!)
            Role.INFO -> pick(color(Palette.FOAM_DAWN)!!, color(Palette.FOAM_MAIN)!!)
            Role.ACCENT -> pick(color(Palette.IRIS_DAWN)!!, color(Palette.IRIS_MAIN)!!)
            Role.MUTED -> pick(color(Palette.MUTED_DAWN)!!, color(Palette.MUTED_MAIN)!!)
        }
        val style = newStyle().foreground(tone)
        return style.render(text)
    }

    /** Prints one line on the output of this interface. */
    fun say(text: String) {
        fprintln(writer(), text)
    }

    /**
     * Builds a form from the groups declared in [init], runs it and returns what [init] returned (usually the [Answer] holders of the fields).
     * Under `--yes`, without a terminal and in plain mode nothing is shown and every holder keeps its default; `--plain` on a terminal asks numbered line prompts.
     * Throws [TuiException] when the user cancels.
     */
    fun <R> form(init: FormBuilder.() -> R): R {
        val builder = FormBuilder()
        val result = builder.init()
        if (ui.yes || (ui.kind == UiKind.PLAIN && !ui.linePrompts)) {
            val line = builder.defaultLine
            if (line != null) say(line)
        } else if (ui.kind == UiKind.PLAIN) {
            for (g in builder.groups) {
                if (g.title.isNotEmpty()) lines.say(g.title)
                for (item in g.items) item.ask(lines)
            }
        } else {
            runForm(builder)
        }
        return result
    }

    private fun runForm(builder: FormBuilder) {
        val groups = ArrayList<Group>()
        for (g in builder.groups) {
            val fields = ArrayList<Field>()
            for (item in g.items) fields.add(item.field())
            groups.add(newGroup(*fields.toTypedArray()).title(g.title).description(g.description))
        }
        var form = newForm(*groups.toTypedArray()).withTheme(theme()).withAccessible(ui.kind == UiKind.ACCESSIBLE) // Q463
        if (input != null) form = form.withInput(input)
        if (output != null) form = form.withOutput(output)
        try {
            form.run()
            for (g in builder.groups) for (item in g.items) item.finish()
        } catch (e: Exception) {
            throw TuiException(abortMessage(e))
        }
    }

    /** One question: the chosen value. [onDefault] is printed when the default was taken because nobody could answer. */
    fun <T> select(title: String, onDefault: String? = null, init: SelectBuilder<T>.() -> Unit): T {
        val answer = form {
            if (onDefault != null) onDefault(onDefault)
            group { select(title, "", init) }
        }
        return answer.value
    }

    /** One yes / no question. */
    fun confirm(title: String, default: Boolean = true, onDefault: String? = null): Boolean {
        val answer = form {
            if (onDefault != null) onDefault(onDefault)
            group { confirm(title, default) }
        }
        return answer.value
    }

    /** One line of text. */
    fun input(title: String, default: String = "", onDefault: String? = null, init: InputBuilder.() -> Unit = {}): String {
        val answer = form {
            if (onDefault != null) onDefault(onDefault)
            group { input(title, default, "", init) }
        }
        return answer.value
    }

    /**
     * Runs [work] behind a spinner titled [label] (huh spinner). In plain mode [plainLine] is printed instead (null: nothing). An exception of [work] ends the
     * spinner cleanly and is thrown again afterwards.
     */
    fun withSpinner(label: String, plainLine: String? = label, work: () -> Unit) {
        if (ui.kind == UiKind.PLAIN) {
            if (plainLine != null) say(plainLine)
            work()
            return
        }
        var failure: Throwable? = null
        var spinner = newSpinner().title(label).type(dots).withTheme(SpinnerTheme(ui.colors, darkOverride())).withAccessible(ui.kind == UiKind.ACCESSIBLE) // Q463
        if (output != null) spinner = spinner.withOutput(output)
        spinner = spinner.action {
            try {
                work()
            } catch (e: Throwable) {
                failure = e
            }
        }
        try {
            spinner.run()
        } catch (e: Exception) {
            throw TuiException(abortMessage(e)) // Ctrl+C: the same end as in a form
        }
        val failed = failure
        if (failed != null) throw failed
    }

    /** [withSpinner] for a [work] that returns a value. (Q466: `Unit` as a type argument of a function type is unsupported, so this is a second function.) */
    fun <T> withSpinnerResult(label: String, plainLine: String? = label, work: () -> T): T {
        val box = ArrayList<T>()
        withSpinner(label, plainLine) { box.add(work()) }
        return box[0]
    }

    /**
     * Runs [work] with a progress line of [total] units: [Progress.set] / [Progress.advance] redraw `label  [bar] 42%` on one line (a `\r` line, no Bubble
     * Tea program, Q462). Plain and accessible mode print [plainLine] once (null: nothing) and draw nothing.
     */
    fun progress(total: Long, label: String, plainLine: String? = label, work: (Progress) -> Unit) {
        if (ui.kind != UiKind.FULL) {
            if (plainLine != null) say(plainLine)
            work(Progress(false, null, total, label, writer()))
            return
        }
        val bar = if (ui.colors) {
            val pick = lightDark(darkOverride() ?: true)!!
            newBar(withWidth(30)!!, withColors(pick(color(Palette.IRIS_DAWN)!!, color(Palette.IRIS_MAIN)!!), pick(color(Palette.FOAM_DAWN)!!, color(Palette.FOAM_MAIN)!!))!!)
        } else {
            null
        }
        val p = Progress(true, bar, total, label, writer())
        try {
            work(p)
        } finally {
            p.finish()
        }
    }

    /** [progress] for a [work] that returns a value (Q466). */
    fun <T> progressResult(total: Long, label: String, plainLine: String? = label, work: (Progress) -> T): T {
        val box = ArrayList<T>()
        progress(total, label, plainLine) { box.add(work(it)) }
        return box[0]
    }
}

/** The handle of a [Tui.progress] block. [draw] is false in plain and accessible mode: the calls only count. */
class Progress(
    private val draw: Boolean,
    private val bar: go.charm.land.bubbles.v2.progress.Model?,
    private val total: Long,
    private val label: String,
    private val out: Writer?,
) {
    private var done = 0L
    private var drawn = -1
    private var active = false

    /** Sets the number of finished units (clamped to the total) and redraws the line when the percentage changed. */
    fun set(units: Long) {
        done = if (units > total) total else units
        if (!draw) return
        val percent = if (total <= 0L) 100 else (done * 100L / total).toInt()
        if (percent == drawn) return
        drawn = percent
        active = true
        fprint(out, "\r" + label + "  " + view(percent))
    }

    /** Adds [units] to the finished ones. */
    fun advance(units: Long) {
        set(done + units)
    }

    /** The bar as text: the Bubbles bar with colours, `[####----]` without. */
    private fun view(percent: Int): String {
        if (bar != null) return bar.viewAs(percent / 100.0)
        val filled = percent * 30 / 100
        return "[" + "#".repeat(filled) + "-".repeat(30 - filled) + "] " + percent + "%"
    }

    /** Ends the line after the last redraw. */
    fun finish() {
        if (active) fprintln(out)
    }
}

/** The spinner's styles in the Rose Pine colours (or none). */
class SpinnerTheme(private val colors: Boolean, private val dark: Boolean?) : go.charm.land.huh.v2.spinner.Theme {
    /** The styles of the spinner glyph and its title. */
    override fun theme(isDark: Boolean): go.charm.land.huh.v2.spinner.Styles? {
        val s = go.charm.land.huh.v2.spinner.Styles()
        if (colors) {
            val pick = lightDark(dark ?: isDark)!!
            s.spinner = newStyle().foreground(pick(color(Palette.IRIS_DAWN)!!, color(Palette.IRIS_MAIN)!!))
            s.title = newStyle().foreground(pick(color(Palette.TEXT_DAWN)!!, color(Palette.TEXT_MAIN)!!))
        }
        return s
    }
}
