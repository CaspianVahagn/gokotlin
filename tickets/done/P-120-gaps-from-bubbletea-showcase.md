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
- [x] goldens / e2e for Q474, Q475, Q476 (each fails on the old compiler with a Go compile error or diagnostic), Q477 items covered
- [x] `bubbletea_showcase` without the Q474..Q477 workarounds, `e2eTest` green, `expected.out` unchanged or explained
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-07
- Summary: (1) Q476: `ClassCodegen.call` calls the Go method (`GoCalls.call` of the stub method, `GoImplements.isWrapped`) when the member has a wrapper and the caller's Go package differs from the one that declares it (`ClassHost.inThisPackage`, `GoNaming.samePackage(file, d)`; a fake override is resolved first). Before: Go compile error `board.update undefined (cannot refer to unexported method update)`. (2) Q475: a spread into a variadic of a defined Go func type is `rt.ConvertAll[tea.Cmd](xs)...` (`GoCalls.arguments`, new `rt.ConvertAll` with a unit test). Before: Go compile error (`[]func() uv.Event` as `[]tea.Cmd`). (3) Q474: `ClassCodegen.genericOnlyInherits` lifts the diagnostic for a generic class whose Go interface comes only from a non-generic open superclass and that implements no Go method itself. Before: the diagnostic "generic class ... that implements a Go interface". (4) Q477: `Array<out T?>.filterNotNull()` in the stdlib (golden `array_filter_not_null`). Decided and not changed: `Cmd` / `Pair<Model, Cmd>` stay non-null in stubs (nil is the legal "no command"; a nullable Cmd would put `!!` on every `batch` argument, P-111 rule); the `rt.Ptr` in `style { }` stays (a Kotlin class holds a Go struct by pointer, ADR-0009). Showcase cleanup: `StateModel<S>` generic, `cmds(vararg)`, direct `board.update`, `send` removed; `expected.out` unchanged.
- Tests: golden `go_iface_packages` (`.packages`: generic `Tagged<T>` over an open `Sink : io.Writer`, called from package `app`), golden `array_filter_not_null`, `rt` `TestConvertAll`, e2e `bubbletea_showcase` (all three on the real Bubble Tea types).
- Deviations from ticket/spec (+ ADR link): none; no ADR (dialect.md and the interop page describe the rules).
- Findings / open questions added to docs/open-questions.md: Q474, Q475, Q476 resolved, Q477 partly resolved with the decisions above.
- Verification: see the scout report.
