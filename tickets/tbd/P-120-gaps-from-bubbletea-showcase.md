# P-120 · Gaps from the Bubble Tea showcase: generic class implementing a Go interface, vararg of a defined func type, cross-package calls of Go-method members

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by P-109 (Q474..Q477) |
| Depends on | P-109 |
| Route | scout |
| Spec | ADR-0009 (P-104, P-108, P-113, P-115 amendments), ADR-0021 |

## Goal
The workarounds of `tests/e2e/bubbletea_showcase` (marked `// Q474`..`// Q477`) are unnecessary, and no construct of the showcase yields Go that does not compile.

## Scope
- in:
  - **Q476 (bug, wrong Go):** a call from another Kotlin package to a member that implements a Go interface method (`board.update(...)`, Go name `Update`) emits the unexported Kotlin name; it must call the Go method (or the exported wrapper) and compile
  - **Q475 (wrong Go):** `vararg c: Cmd` (a defined Go func type) spread into a Go variadic `...tea.Cmd` (`batch(*c)`) is `[]func() uv.Event`; convert or type the slice as `[]tea.Cmd`
  - **Q474:** a generic class implementing a Go interface through an abstract base (`class TuiApp<S> : TuiModel()`, `TuiModel : tea.Model`): lift where the Go method set does not depend on the type parameter, else a clear diagnostic
  - **Q477 (small):** nullability of `Cmd` / `Pair<Model, Cmd>` results in stubs (nil is possible), `Array<out T?>.filterNotNull()`, `rt.Ptr` left in `style { }` over a `Style` held in a Kotlin class
  - showcase cleanup: remove the `// Q474`..`// Q477` workarounds in `tests/e2e/bubbletea_showcase` (layer 2 as generic `TuiModel<S>`, `cmds(vararg)`, direct `board.update`), README updated
- out: the launcher (P-118)

## Acceptance criteria
- [ ] goldens / e2e for Q474, Q475, Q476 (each fails on the old compiler with a Go compile error or diagnostic), Q477 items covered
- [ ] `bubbletea_showcase` without the Q474..Q477 workarounds, `e2eTest` green, `expected.out` unchanged or explained
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
