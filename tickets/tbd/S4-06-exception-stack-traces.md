# S4-06 · Exception stack traces at `.kt` lines (debug test)

| Field | Value |
|---|---|
| Stage / WP | S4.6 (plan) |
| Depends on | S4-02, S0-07 |
| Route | drone |
| Spec | docs/spec/05-exceptions.md#constraints |

## Goal
Prove that uncaught and printed exception stack traces reference `.kt` file and line via `//line` directives.

## Scope
- in: `printStackTrace()`/`stackTraceToString()` formatting `at pkg.func(File.kt:LINE)` from `runtime.CallersFrames`; filtering of `rt` and lowering-synthesised frames (try closures show as the enclosing function); uncaught trace via `.panic` golden check; `tests/debug/exception_trace.kt` case through the S0-07 debug harness.
- out: Delve breakpoint tests (S0-07); column info; suppressed/cause chain pretty printing beyond `Caused by:` line.

## Deliverables
- `tests/debug/exception_trace.kt` (+ expected frames file per S0-07 convention) (new)
- `tests/golden/stacktrace.kt` + `.out` + `.panic` (new) – three-level call chain throwing from a known line
- `rt/throwable.go` – `StackTraceString`, frame filter; `rt/stack_test.go`
- `docs/dialect.md` – "Stack traces"

## Acceptance criteria
- [ ] `.panic` asserts trace contains `exception_trace.kt:<line>` of the `throw` and each caller frame
- [ ] frames show Kotlin function names (not `func1.1` closure names) for try bodies
- [ ] no frames of generated helpers (`_t`, `rt.`) appear except one rt marker if unavoidable
- [ ] `Caused by:` section printed for `cause`
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Depends on `//line` correctness of every statement (DoD item 4); a wrong line here is a S0-07/codegen bug, file it there.
- Q3 (relative vs absolute `//line` paths) affects the printed path form; assert on basename + line.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
