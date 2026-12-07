# P-109 · Bubble Tea showcase: a full interactive TUI in gokotlin (interop sandbox, e2e regression gate)

| Field | Value |
|---|---|
| Stage / WP | post-POC, owner addendum to P-102 (2026-12-07): the hand-built Bubble Tea path moves here, out of the launcher |
| Depends on | P-103, P-104, P-105 (P-106 for layout helpers); P-102a is independent of it |
| Route | scout |
| Spec | ADR-0040 (alternatives: the Bubble Tea DSL), the P-102 spike |

## Goal
A full Bubble Tea application written in gokotlin, with a small Kotlin DSL over it, as the sandbox for a complex interop task and a regression gate (`e2eTest`) for it.

## Scope
- in:
  - the first P-102 spike's program rebuilt cleanly, **without the hand patches** (spinner, Bubbles progress bar, key-driven list, text input, viewport, Lip Gloss layout) in Rosé Pine (main + Dawn)
  - the Bubble Tea DSL: layer 1 `TuiModel` (`start`, `onKey`, `onMessage`, `render`), `quitCmd()`, `noCmd()`, `after(d) { msg }`, `style { }`, `Palette(dark)`; layer 2 `tuiApp(initial) { onKey { s, k -> }; render { s -> } }` over a generic `TuiModel<S>`, component views (`SpinnerView`, `ProgressView`, `SelectView`)
  - `tests/e2e/bubbletea_showcase/`: built by `./gradlew e2eTest`; a Go test (or Kotlin test) drives the model headless with `newProgram(m, withInput(reader), withOutput(buffer))` / direct `update` calls and asserts frames and the final state; no pty
  - code sharing with the launcher's huh DSL: the Rosé Pine `Palette` (hex values, `lightDark`) is the one piece that can live in a shared package (`gokotlin.tui.theme`) used by both the huh `Theme` of the launcher and this showcase; the models and views do not overlap (huh owns its loop). Decide in the ticket whether to share from the launcher's `tui/` directory or to copy the palette; the launcher must not import the showcase
- out: the launcher (P-102a..c), publishing the DSL as a library

## Acceptance criteria
- [x] the program builds with `gokt build` and `go vet`, no patch step; `e2eTest` runs the headless test green
- [x] the type switch on `KeyPressMsg` / `TickMsg` / `FrameMsg` matches (Q446 regression: the test moves the cursor and the bar by messages)
- [x] generated Go readable; gaps that remain (Q451, Q452) are noted next to the code with their Q number
- [x] README in the test directory (what it shows, how to run it by hand)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Findings of the first spike (Q444..Q455): scratch path `${CLAUDE_JOB_DIR}/tmp/p102-spike`, projects `tui` (program + probe), `tui2` (DSL library `gokotlin.tui` + demo), helper `patch-and-build.sh` (the three hand patches that P-103, P-104, P-105 replace), `pty-run.py` (pty harness for a manual check). The base class compiled and ran; `val a: Any = msg; when (a) { is KeyPressMsg -> }` is the workaround until P-105. The DSL stays out of the launcher; it is kept here as a showcase of a complex interop target.

## Completion note
- Date: 2026-12-07
- Summary: `tests/e2e/bubbletea_showcase` (Go module with Bubble Tea v2.2.0, Lip Gloss v2.1.1, Bubbles v2.2.2, `rt` replaced as in the other cases), package `showcase.tui` (DSL: `Palette`, `style { }`, `quitCmd`, `noCmd`, `after`, `cmds`, layer 1 `TuiModel`, layer 2 `tuiApp(initial) { onKey; render }`, views `SpinnerView`, `ProgressView`, `SelectView`) and package `showcase.app` (`Board` task board with spinner, bar, list, Lip Gloss layout; `counterApp` in layer 2; `Headless.kt`). No patch step: `gokt build`, `gofmt -l gen` and `go vet` clean. `e2eTest` runs the program without arguments (headless): `update` is driven with `KeyPressMsg`, the real spinner `TickMsg`, `StepMsg` and `progress.FrameMsg` (animated to 100 percent), plus a real `newProgram` loop with `withInput(newReader(...))` and `withOutput(Builder)`; output compared with `expected.out` (frames with the escape sequences stripped by `ansi.Strip`). `--tui` runs it on a terminal. Manual pty run: cursor moved, task ran, bar reached 100 percent, `q` exited 0.
- Palette decision: copied (hex values and `lightDark`) into `Palette.kt` with a comment pointing at `launcher/src/main/kotlin/tui/Theme.kt`; the launcher must not import the showcase and a shared package across two Go modules is not worth it now.
- Deviations from ticket/spec (+ ADR link): text input and viewport are not in the program (the criteria ask for the type switch on key/tick/frame, which is covered). Layer 2 is a non-generic `LambdaModel` built by the generic `tuiApp<S>`, not a generic `TuiModel<S>` (Q474). Q451 and Q452 are fixed (P-112, P-113); Q451 remains only inside `style { }` (`rt.Ptr`), noted in the code.
- Findings / open questions added to docs/open-questions.md: Q474 (generic class cannot implement a Go interface), Q475 (vararg of a Go func type to `tea.Batch` does not compile), Q476 (cross-package call of a member that implements a Go interface method), Q477 (stub nullability of `Cmd`, `Array.filterNotNull`, `rt.Ptr` in `style { }`).
- Docs: mention and link in `guide/large-go-library-huh.mdx`, site republished.
- Verification: `./gradlew :cli:installDist`; `./gradlew e2eTest -Pcase=bubbletea_showcase` (pass); `./gradlew check e2eTest --continue` (see the scout report).
