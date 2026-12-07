# gokotlin.tui

A small Kotlin DSL over [`charm.land/huh/v2`](https://github.com/charmbracelet/huh): forms with select / multi-select / confirm / input / note, a spinner, a progress line, a Rose Pine theme, and a plain-mode fallback inside every helper. It is the setup UI of the native `gokt` launcher (P-102a, ADR-0040) and the example of how a gokotlin program uses a large Go library.

The package imports nothing of the launcher: only `kotlin.*`, `gokotlin.*` and the `go.*` stubs of `charm.land/huh/v2` (+ `huh/spinner`), `charm.land/lipgloss/v2`, `charm.land/bubbles/v2/progress` and `github.com/charmbracelet/x/term`. The launcher generates it next to its program (`gen/gokotlin/tui`), and `scripts/launcher-sync.sh` copies the Go to `gokt/tui/`.

## Use

```kotlin
val tui = Tui.process(UiFlags(plain = false, yes = false, accessible = false), out = stderr)

val a = tui.form {
    onDefault("gokt: using JDK 25 (non-interactive)")        // printed when nobody can answer
    group("JDK", "which one builds your project") {
        note("gokt", "No JDK 25 on PATH")
        val jdk = select<Jdk>("Which JDK?") {                 // a Kotlin class as T
            for (j in found) option(j.label, j)
            option("Download Temurin 25", Jdk.download, default = true)
        }
        val ok = confirm("Download 190 MB?", default = true)
        val name = input("Project name") { validate { if (it.isEmpty()) "required" else null } }
        Triple(jdk, ok, name)                                 // the holders: .value after the form ran
    }
}
tui.withSpinner("Unpacking", "gokt: unpacking") { unpack() }
tui.progress(total, "Downloading", "gokt: downloading") { p -> download { done -> p.set(done) } }
```

| Call | Result |
|---|---|
| `tui.form { group { ... } }` | runs the form, returns what the block returned (usually the `Answer` holders) |
| `select<T>(title) { option(label, value, default) }` | `Answer<T>`; `filtering()` for long lists, `limit(n)` for a multi-select |
| `multiSelect<T>(title) { ... }` | `Answer<List<T>>` |
| `confirm(title, default)` / `input(title, default) { validate { } }` | `Answer<Boolean>` / `Answer<String>`; a validator returns a message or null |
| `tui.select / confirm / input` | one question outside a form, returns the value |
| `tui.paint(role, text)` | `text` in the colour of `Role.OK / WARNING / ERROR / INFO / ACCENT / MUTED` (Rose Pine); unchanged without colours |
| `tui.withSpinner(label, plainLine) { }` / `withSpinnerResult` | huh spinner; an exception of the work is thrown again after the spinner ended |
| `tui.progress(total, label, plainLine) { p -> p.set(n) }` / `progressResult` | a `\r` line with the Bubbles bar (`viewAs`), not a Bubble Tea program |

`uiMode(env, stdin, stdout, flags)` is the only place that looks at the terminal and the environment (`CI`, `TERM`, `NO_COLOR`, `GOKT_PLAIN`, `GOKT_YES`, `GOKT_ACCESSIBLE`, `GOKT_THEME`). The table, and what each kind does, is in ADR-0040 section 2 and `docs/dev-setup.md`:

| Kind | Chosen when | Prompts | Colours |
|---|---|---|---|
| FULL | terminals on stdin and stdout, no `CI` | huh forms | Rose Pine (`GOKT_THEME=dark\|light`), none with `NO_COLOR` |
| ACCESSIBLE | `--accessible`; `TERM=dumb` with a terminal stdin | huh accessible mode (numbered lines, no cursor movement) | none |
| PLAIN | `--plain`, `CI`, a pipe | the default; numbered lines when `--plain` was given on a terminal | none |

`--yes` is separate: every prompt takes its default and shows nothing, whatever the kind.

## Limits that carry a Q number

What stays after the gap tickets (P-103..P-120) fixed the rest: each one is a won't-fix of the compiler or a limit of huh (`docs/open-questions.md`). The builder chains, `Answer<T>`, `&answer.value`, the option spread and the value-receiver style chains of this package are written the way a Go user writes them.

| Q | Where | What |
|---|---|---|
| Q461 | `goError` in `Fields.kt` | a validator returns Go's `errors.New(message)`; a thrown exception would be a panic of the form |
| Q462 | `progress` in `Tui.kt` | huh has no progress bar: a `\r` line with the Bubbles bar instead of a Bubble Tea program |
| Q463 | `runForm`, `withSpinner` | accessible mode: one line per read, and huh writes its theme's colours even there, hence the colourless theme |
| Q466 | `withSpinnerResult`, `progressResult` | `Unit` as a type argument of a function type is unsupported, so a second function |

## Export

The DSL has classes (holders, `RosePine : Theme`), so it is not an ADR-0038 extension source (all-inline). Publishing it as a library is a follow-up (`gokt export`, S6): copy `tui/` into a gokotlin library module, keep the `require`s of `launcher/go.mod`.
