package gokotlin.tui

import go.github.com.charmbracelet.x.term.isTerminal
import go.os.File
import go.os.environ

/**
 * The switches of the command line (`gokt --plain`, `--yes`, `--accessible`), before the command. The environment variables `GOKT_PLAIN=1`, `GOKT_YES=1` and
 * `GOKT_ACCESSIBLE=1` set the same switches ([uiMode] reads both).
 */
class UiFlags(
    /** No huh, no spinner, no colours: the plain line output. */
    val plain: Boolean = false,
    /** Take the default of every prompt, show no prompt. Separate from [plain]: on a terminal the spinner and the progress bar are still shown. */
    val yes: Boolean = false,
    /** Plain numbered / line prompts for screen readers (huh accessible mode), no cursor movement. */
    val accessible: Boolean = false,
)

/** How the user interface looks. */
enum class UiKind {
    /** huh forms, spinner and progress bar with colours. */
    FULL,

    /** huh accessible mode: line prompts without cursor movement and without colours. Also works on a piped stdin. */
    ACCESSIBLE,

    /** No library at all: today's plain lines. Prompts take their defaults (see [Ui.linePrompts]). */
    PLAIN,
}

/**
 * The decision of [uiMode].
 */
class Ui(
    /** FULL, ACCESSIBLE or PLAIN. */
    val kind: UiKind,
    /** True under `--yes` / `GOKT_YES=1`: every prompt takes its default and shows nothing. */
    val yes: Boolean,
    /** False for `NO_COLOR` and for every kind but FULL. */
    val colors: Boolean,
    /** True when the user asked for `--plain` on a terminal: prompts are asked as numbered lines (by this package, not by huh) instead of taking the default. */
    val linePrompts: Boolean,
)

/** What [uiMode] needs to know about one standard stream: whether it is a terminal. The only place that looks is [processStream]. */
class Stream(
    /** True when the stream is attached to a terminal. */
    val isTerminal: Boolean,
)

/** Looks at [file] once: a [Stream] that is a terminal or not. The only call of the terminal check of this package. */
fun processStream(file: File?): Stream = Stream(file != null && isTerminal(file.fd()))

/** The process environment as a map (`KEY=value` lines split at the first `=`). */
fun processEnv(): Map<String, String> {
    val env = HashMap<String, String>()
    for (line in environ()) {
        val i = line.indexOf('=')
        if (i > 0) env[line.substring(0, i)] = line.substring(i + 1)
    }
    return env
}

private fun Map<String, String>.text(key: String): String = this[key] ?: ""

/**
 * The one decision of the package: which user interface to use. Nothing else inspects the terminal or the environment.
 *
 * Order: `--plain` (`GOKT_PLAIN=1`) is [UiKind.PLAIN]; `--accessible` (`GOKT_ACCESSIBLE=1`) is [UiKind.ACCESSIBLE]; `CI` set and not `false` / `0` is PLAIN;
 * `TERM=dumb` is ACCESSIBLE with a terminal stdin and PLAIN without; a stdin or stdout that is not a terminal is PLAIN; everything else is [UiKind.FULL].
 * `NO_COLOR` (non-empty) switches the colours off. `--yes` (`GOKT_YES=1`) is independent of the kind.
 */
fun uiMode(env: Map<String, String>, stdin: Stream, stdout: Stream, flags: UiFlags): Ui {
    val yes = flags.yes || env.text("GOKT_YES") == "1"
    val plain = flags.plain || env.text("GOKT_PLAIN") == "1"
    val accessible = flags.accessible || env.text("GOKT_ACCESSIBLE") == "1"
    val ci = env.text("CI") != "" && env.text("CI") != "false" && env.text("CI") != "0"
    val kind = if (plain) {
        UiKind.PLAIN
    } else if (accessible) {
        UiKind.ACCESSIBLE
    } else if (ci) {
        UiKind.PLAIN
    } else if (env.text("TERM") == "dumb") {
        if (stdin.isTerminal) UiKind.ACCESSIBLE else UiKind.PLAIN
    } else if (!stdin.isTerminal || !stdout.isTerminal) {
        UiKind.PLAIN
    } else {
        UiKind.FULL
    }
    val colors = kind == UiKind.FULL && env.text("NO_COLOR") == ""
    return Ui(kind, yes, colors, plain && stdin.isTerminal && !yes)
}
