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
- [ ] the program builds with `gokt build` and `go vet`, no patch step; `e2eTest` runs the headless test green
- [ ] the type switch on `KeyPressMsg` / `TickMsg` / `FrameMsg` matches (Q446 regression: the test moves the cursor and the bar by messages)
- [ ] generated Go readable; gaps that remain (Q451, Q452) are noted next to the code with their Q number
- [ ] README in the test directory (what it shows, how to run it by hand)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Findings of the first spike (Q444..Q455): scratch path `${CLAUDE_JOB_DIR}/tmp/p102-spike`, projects `tui` (program + probe), `tui2` (DSL library `gokotlin.tui` + demo), helper `patch-and-build.sh` (the three hand patches that P-103, P-104, P-105 replace), `pty-run.py` (pty harness for a manual check). The base class compiled and ran; `val a: Any = msg; when (a) { is KeyPressMsg -> }` is the workaround until P-105. The DSL stays out of the launcher; it is kept here as a showcase of a complex interop target.

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
