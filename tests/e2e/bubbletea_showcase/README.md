# bubbletea_showcase

A full Bubble Tea v2 application written in gokotlin, with a small Kotlin DSL on top of it (P-109). It is the sandbox for a large third-party Go
library (Bubble Tea, Bubbles, Lip Gloss, Ultraviolet) and the regression gate for the interop features that it needed: package aliases (`tea`, `uv`),
`tea.Cmd` in overrides, `is KeyPressMsg` on value structs, `Tick` with a struct callback, `lipgloss.Top`, `Millisecond * 100`.

## What is in it

| File | What |
|---|---|
| `src/main/kotlin/showcase/tui/Palette.kt` | Rose Pine (main on dark, Dawn on light) as `lightDark` colours; copied from the launcher's `Theme.kt` on purpose (the launcher must not import the showcase) |
| `src/main/kotlin/showcase/tui/Dsl.kt` | layer 1: `TuiModel` (`start`, `onKey`, `onMessage`, `render`), `quitCmd()`, `noCmd()`, `after(d) { msg }`, `cmds(vararg)`, `style { }`; layer 2: `tuiApp(initial) { onKey { s, k -> }; render { s -> } }` over the generic `StateModel<S>` (Q474) |
| `src/main/kotlin/showcase/tui/Views.kt` | component views: `SpinnerView`, `ProgressView` (Bubbles), `SelectView` (a key-driven list) |
| `src/main/kotlin/showcase/app/Board.kt` | the task board: list, spinner, progress bar, a Lip Gloss layout; layer 1 |
| `src/main/kotlin/showcase/app/Counter.kt` | the same idea in layer 2: a state object and two lambdas |
| `src/main/kotlin/showcase/app/Headless.kt` | the check: drives the models without a terminal and prints frames |

Not in it: Bubbles text input and viewport (the huh-based launcher has forms; here the point is the message loop). The gaps that the showcase found (Q474 to Q477) are fixed by P-120, so no workaround is left; the one `rt.Ptr` that remains in the Go of `style { }` is the Go struct `Style` that a Kotlin class holds as a pointer (ADR-0009).

## The check

`./gradlew e2eTest -Pcase=bubbletea_showcase` builds the project and runs it without arguments. `Headless.kt` sends the messages Bubble Tea would deliver
straight to `update` (`board.update(msg)`, called from another package: Q476) and prints plain-text frames (`TuiModel.plain` strips the Lip Gloss escape sequences) and `ok:` lines;
the output is compared with `expected.out`:

- `KeyPressMsg` (`j`, `j`, `k`, `enter`, `q`): the cursor moves, the task starts, `q` returns the quit command. On the compiler before P-105 these never matched.
- the arrow keys `KeyUp` / `KeyDown` (runes 1114113 / 1114114, above `unicode.MaxRune`): bound as `val`s that read the Go constants (P-182, GK-046), matched by a `when` on `KeyPressMsg.code`, and they move the cursor.
- `spinner.TickMsg`: the real tick of the spinner advances its frame.
- `progress.FrameMsg`: the bar animates to 100 percent; each `update` returns the next frame command until the spring settles.
- the real loop: `newProgram(m, withInput(newReader("++-+q")), withOutput(buffer))` with scripted input, no terminal.

## By hand

```
cd tests/e2e/bubbletea_showcase
gokt run -- --tui          # j / k move, enter runs the selected task, q quits
gokt run -- --tui --light  # Rose Pine Dawn
gokt run                   # the headless check
```
