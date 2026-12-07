import go.fmt.fprint
import go.io.Reader
import go.io.pipe
import go.strings.Builder
import go.strings.newReader
import gokotlin.tui.Stream
import gokotlin.tui.Tui
import gokotlin.tui.Ui
import gokotlin.tui.UiFlags
import gokotlin.tui.UiKind
import gokotlin.tui.abortMessage
import gokotlin.tui.uiMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** P-102a: the decision table of `uiMode`, the defaults under `--yes`, no escape sequence in plain output, and the answers of a huh form in the holders. */
class TuiTest {
    private val tty = Stream(true)
    private val pipe = Stream(false)

    private fun ui(env: Map<String, String>, input: Stream, output: Stream, flags: UiFlags = UiFlags()): Ui = uiMode(env, input, output, flags)

    private fun check(what: String, u: Ui, kind: UiKind, yes: Boolean = false, colors: Boolean = false, linePrompts: Boolean = false) {
        assertEquals(kind, u.kind, "$what: kind")
        assertEquals(yes, u.yes, "$what: yes")
        assertEquals(colors, u.colors, "$what: colors")
        assertEquals(linePrompts, u.linePrompts, "$what: linePrompts")
    }

    @Test
    fun `uiMode table, the terminal and the environment`() {
        check("terminal", ui(emptyMap(), tty, tty), UiKind.FULL, colors = true)
        check("NO_COLOR keeps the UI without colours", ui(mapOf("NO_COLOR" to "1"), tty, tty), UiKind.FULL)
        check("empty NO_COLOR is not set", ui(mapOf("NO_COLOR" to ""), tty, tty), UiKind.FULL, colors = true)
        check("stdout is a pipe", ui(emptyMap(), tty, pipe), UiKind.PLAIN)
        check("stdin is a pipe", ui(emptyMap(), pipe, tty), UiKind.PLAIN)
        check("both pipes", ui(emptyMap(), pipe, pipe), UiKind.PLAIN)
        check("CI", ui(mapOf("CI" to "true"), tty, tty), UiKind.PLAIN)
        check("CI=1", ui(mapOf("CI" to "1"), tty, tty), UiKind.PLAIN)
        check("CI=false is not CI", ui(mapOf("CI" to "false"), tty, tty), UiKind.FULL, colors = true)
        check("CI=0 is not CI", ui(mapOf("CI" to "0"), tty, tty), UiKind.FULL, colors = true)
        check("empty CI is not CI", ui(mapOf("CI" to ""), tty, tty), UiKind.FULL, colors = true)
        check("TERM=dumb with a terminal stdin", ui(mapOf("TERM" to "dumb"), tty, tty), UiKind.ACCESSIBLE)
        check("TERM=dumb without a terminal stdin", ui(mapOf("TERM" to "dumb"), pipe, tty), UiKind.PLAIN)
    }

    @Test
    fun `uiMode table, the switches`() {
        check("--plain on a terminal asks line prompts", ui(emptyMap(), tty, tty, UiFlags(plain = true)), UiKind.PLAIN, linePrompts = true)
        check("--plain without a terminal stdin asks nothing", ui(emptyMap(), pipe, pipe, UiFlags(plain = true)), UiKind.PLAIN)
        check("GOKT_PLAIN=1", ui(mapOf("GOKT_PLAIN" to "1"), tty, tty), UiKind.PLAIN, linePrompts = true)
        check("--accessible on pipes", ui(emptyMap(), pipe, pipe, UiFlags(accessible = true)), UiKind.ACCESSIBLE)
        check("GOKT_ACCESSIBLE=1 beats CI", ui(mapOf("GOKT_ACCESSIBLE" to "1", "CI" to "true"), pipe, pipe), UiKind.ACCESSIBLE)
        check("--plain beats --accessible", ui(emptyMap(), tty, tty, UiFlags(plain = true, accessible = true)), UiKind.PLAIN, linePrompts = true)
        check("--yes keeps the UI", ui(emptyMap(), tty, tty, UiFlags(yes = true)), UiKind.FULL, yes = true, colors = true)
        check("GOKT_YES=1", ui(mapOf("GOKT_YES" to "1"), tty, tty), UiKind.FULL, yes = true, colors = true)
        check("--yes on a pipe", ui(emptyMap(), pipe, pipe, UiFlags(yes = true)), UiKind.PLAIN, yes = true)
        check("--yes with --plain asks nothing", ui(emptyMap(), tty, tty, UiFlags(plain = true, yes = true)), UiKind.PLAIN, yes = true)
        check("GOKT_YES=0 is not --yes", ui(mapOf("GOKT_YES" to "0"), tty, tty), UiKind.FULL, colors = true)
    }

    private class Run(val tui: Tui, val out: Builder)

    private fun run(u: Ui, input: String): Run {
        val out = Builder()
        return Run(Tui(u, emptyMap(), newReader(input), out), out)
    }

    /**
     * One line per read, like a terminal delivers them. huh's accessible prompts each make a new `bufio.Scanner` over the reader, which reads (and keeps) all it gets:
     * a reader that returns every line at once answers the first prompt only (Q463).
     */
    private fun lineReader(lines: List<String>): Reader {
        val p = pipe()
        val reader = p.first!!
        val writer = p.second!!
        go {
            for (line in lines) fprint(writer, line + "\n")
            writer.close()
        }
        return reader
    }

    private fun accessible(lines: List<String>): Run {
        val out = Builder()
        val u = ui(emptyMap(), pipe, pipe, UiFlags(accessible = true))
        return Run(Tui(u, emptyMap(), lineReader(lines), out), out)
    }

    /** The answers of the demo-shaped form of the tests: a class-typed select, a String select, a multi-select, a confirm and a validated input. */
    private class Answers(
        val jdk: gokotlin.tui.Answer<Pick>,
        val shell: gokotlin.tui.Answer<String>,
        val tools: gokotlin.tui.Answer<List<String>>,
        val ok: gokotlin.tui.Answer<Boolean>,
        val name: gokotlin.tui.Answer<String>,
    )

    private fun form(t: Tui, notice: String? = null): Answers = t.form {
        if (notice != null) onDefault(notice)
        group("Setup", "") {
            note("Hello", "a note")
            val jdk = select<Pick>("Which JDK?") {
                option("Temurin 25", Pick("temurin", 25))
                option("System 21", Pick("system", 21), default = true)
            }
            val shell = select<String>("Which shell?") {
                option("bash", "bash")
                option("zsh", "zsh")
                option("fish", "fish", default = true)
            }
            val tools = multiSelect<String>("Which tools?") {
                option("Go", "go", default = true)
                option("Delve", "dlv")
                option("Gradle", "gradle")
            }
            val ok = confirm("Go on?", default = false)
            val name = input("Name", "demo") { validate { if (it == "bad") "not that name" else null } }
            Answers(jdk, shell, tools, ok, name)
        }
    }

    private class Pick(val name: String, val version: Int)

    @Test
    fun `--yes takes every default and shows nothing but the one line`() {
        for (flags in listOf(UiFlags(yes = true), UiFlags(yes = true, plain = true))) {
            val r = run(ui(emptyMap(), tty, tty, flags), "")
            val a = form(r.tui, "gokt: took the defaults (non-interactive)")
            assertEquals("system", a.jdk.value.name)
            assertEquals("fish", a.shell.value)
            assertEquals(listOf("go"), a.tools.value)
            assertFalse(a.ok.value)
            assertEquals("demo", a.name.value)
            assertEquals("gokt: took the defaults (non-interactive)\n", r.out.string())
        }
    }

    @Test
    fun `a plain run without a terminal never blocks and takes the defaults`() {
        val r = run(ui(emptyMap(), pipe, pipe), "")
        val a = form(r.tui)
        assertEquals("system", a.jdk.value.name)
        assertEquals("fish", a.shell.value)
        assertEquals("", r.out.string())
        assertEquals(7, r.tui.input("n", "7", null) { }.toInt())
        assertEquals(42, r.tui.select<Int>("x") { option("a", 1); option("b", 42, default = true) })
        assertFalse(r.tui.confirm("c", false))
    }

    @Test
    fun `--plain on a terminal asks numbered lines, no escape sequence`() {
        // JDK 1, shell 2, tools "1,3", confirm yes, name: "bad" is refused, then "bob"
        val r = run(ui(emptyMap(), tty, tty, UiFlags(plain = true)), "1\n2\n1,3\ny\nbad\nbob\n")
        val a = form(r.tui)
        assertEquals("temurin", a.jdk.value.name)
        assertEquals(25, a.jdk.value.version)
        assertEquals("zsh", a.shell.value)
        assertEquals(listOf("go", "gradle"), a.tools.value)
        assertTrue(a.ok.value)
        assertEquals("bob", a.name.value)
        val text = r.out.string()
        assertTrue(text.contains("not that name"), text)
        assertTrue(text.contains("1) Temurin 25"), text)
        assertFalse(text.contains("\u001b"), "an escape sequence in plain output")
    }

    @Test
    fun `plain line prompts take the default at the end of the input`() {
        val r = run(ui(emptyMap(), tty, tty, UiFlags(plain = true)), "")
        val a = form(r.tui)
        assertEquals("system", a.jdk.value.name)
        assertEquals("demo", a.name.value)
    }

    @Test
    fun `plain spinner and progress print their line and no escape sequence`() {
        val r = run(ui(emptyMap(), pipe, pipe), "")
        var worked = 0
        r.tui.withSpinner("Unpacking", "gokt: unpacking") { worked++ }
        r.tui.progress(10L, "Downloading", "gokt: downloading") { p ->
            for (i in 1..10) p.set(i.toLong())
            worked++
        }
        assertEquals(2, worked)
        assertEquals("gokt: unpacking\ngokt: downloading\n", r.out.string())
        assertEquals(5, r.tui.withSpinnerResult("x", null) { 5 })
    }

    @Test
    fun `an action that throws ends the spinner and is thrown again`() {
        for (u in listOf(ui(emptyMap(), pipe, pipe), ui(emptyMap(), pipe, pipe, UiFlags(accessible = true)))) {
            val r = run(u, "")
            val e = assertFailsWith<IllegalStateException> { r.tui.withSpinner("Working") { throw IllegalStateException("boom") } }
            assertEquals("boom", e.message)
        }
    }

    @Test
    fun `Ctrl+C in a spinner or a form is the same user aborted`() {
        assertEquals("user aborted", abortMessage(RuntimeException("program was killed: program was interrupted")))
        assertEquals("user aborted", abortMessage(RuntimeException("user aborted")))
        assertEquals("other", abortMessage(RuntimeException("other")))
        assertEquals("the form was cancelled", abortMessage(RuntimeException()))
    }

    @Test
    fun `huh in accessible mode writes the typed values into the holders`() {
        // a headless run of the real huh fields: accessible mode reads lines from the reader. A copy of the holder would leave the defaults.
        val r = accessible(listOf("1", "3", "1", "3", "0", "y", "bad", "bob"))
        val a = form(r.tui)
        val text = r.out.string()
        assertEquals("temurin", a.jdk.value.name, text)
        assertEquals(25, a.jdk.value.version, text)
        assertEquals("fish", a.shell.value, text)
        assertTrue(a.ok.value, text)
        assertEquals("bob", a.name.value, text)
        assertEquals(listOf("gradle"), a.tools.value, text)
        assertTrue(text.contains("not that name"), text)
        assertFalse(text.contains("\u001b"), "accessible mode must not write colour sequences: " + text)
    }

    @Test
    fun `the one-call helpers answer through the same fields`() {
        val r = accessible(listOf("2", "y", "alice"))
        assertEquals("b", r.tui.select<String>("Pick") { option("a", "a"); option("b", "b") })
        assertTrue(r.tui.confirm("Sure?", false))
        assertEquals("alice", r.tui.input("Who?"))
    }
}
