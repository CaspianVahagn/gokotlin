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
- Date: 2026-12-01
- Summary: `rt/throwable.go`: the trace prints only the frames of the program (`main.` package: runtime and rt frames dropped), a closure (`main.F.func1`, the body of a try) is shown as its enclosing function (`closureSuffix`), and `InitThrowable` drops the leading constructor frames of the exception's own class (`main.NewBoom`, `main.initBoom`, `constructorFrames`) at capture. `rt/stack_test.go` (table-driven: `kotlinFunction`, the no-frame trace text). `rt/throwable_test.go`: the text assertion of `TestStackIsCapturedAtConstruction` now expects the header alone for a test-binary exception (the raw stack check is unchanged). `tests/golden/stacktrace.kt` + `.out` + `.panic` + `.go`: a three-level chain, a try body that rethrows (closure frame shown as `main.Rethrowing`), and a `Caused by:` trace checked through `contains` (absolute paths are not in stdout). `tests/debug/exception_trace.kt` + `.out` + `.panic` (the debug case, no Delve script). `docs/dialect.md`: "Stack traces (S4-06)".
- Deviations from ticket/spec (+ ADR link): (1) the golden does not print the trace to stdout (the path in it is the golden's absolute directory); it checks the text with `contains` (`stacktrace.kt:26)` etc.), and the uncaught trace is asserted on `.panic` as `function (` and `file:line)` pairs (basename, Q3). (2) The ticket named `rt.StackTraceString`; the existing `StackTraceToString` is kept. (3) The `rt.` marker of the ticket is not printed (nothing needs it). (4) A `try` caller frame reports the line after the try (the closing `}()` has no directive): Q147, filed as S4-10 instead of changed here. (5) Constructor frames of a superclass init stay in a subclass trace (Q148).
- Findings / open questions added to docs/open-questions.md: Q147, Q148. Follow-up ticket: tickets/tbd/S4-10-try-closure-call-line.md (in the index).
- Verification: `./gradlew check :stdlib:checkStdlib` pass (125 golden/debug cases); `cd rt && gofmt -l . && go vet ./... && go test -race ./...` pass.
