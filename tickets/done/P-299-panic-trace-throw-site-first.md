# P-299 · Trace of a Go runtime panic caught by `try`: throw site first, each Kotlin function once (GK-108)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, re-verified v0.7.1-alpha) |
| Depends on | — |
| Route | scout |
| Spec | docs/adr (exceptions, ADR-0006); rt/ Throwable stack capture |

## Goal
`stackTraceToString()` of a converted Go runtime panic has the JVM shape: the throw site first, every Kotlin function once.

## Scope
- in: `rt`: a panic converted in the `recover` of a `try` captures the stack at the catching frame; drop the leading frames up to and including `runtime.gopanic` (the deferred recover function); fold a Go closure frame (`.funcN`, a `try` body) into the next frame of the same function
- in: a Kotlin `throw` keeps its current (correct) shape
- out: GK-107 (file paths)

## Acceptance criteria
- [x] rt table test of the frame filter
- [x] golden: an index panic in `pick` caught in `main` prints `at main.Pick (..:1)` first, then `at main.main (..:3)` once
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
GK-108 (minor). Today: `at main.main (:3)`, `at main.Pick (:1)`, `at main.main (:4)`, `at main.main (:3)`.

## Completion note (2026-12-13)

`rt/convert.go`: `ToThrowable` now passes a converted panic (runtime error, other error, other value) through `fromPanic`: the stack drops everything up to and including `runtime.gopanic` (`panicSite`, so the recover closure goes) and the exception is marked `folded`. `rt/throwable.go`: `StackTraceToString` uses `traceFrames`, which for a folded exception drops the frames of a function that follow a closure frame of the same function (the innermost position is kept; plain recursion is kept; a lambda is folded like a try body). A Kotlin `throw` is not touched (byte-identical).

GK-108 example, before: `at main.main (:3)`, `at main.Pick (:1)`, `at main.main (:4)`, `at main.main (:3)`. After (golden `panic_trace_order`): `at main.Pick (panic_trace_order.kt:4)`, `at main.main (panic_trace_order.kt:26)`.

Deviations: the golden's third panic is a division by zero, not a nil dereference (not reachable from Kotlin, Q733; the nil case is an rt test). docs/dialect.md "Stack traces" updated. No existing golden or e2e output changed (traces are printed in try_error_checks, exception_subclass_trace, coroutine_exceptions, stacktrace, exceptions_more, exceptions_basic, coroutine_trace: all pass unchanged).

Verification: `(cd rt && go vet ./... && go test ./...)` pass; `goldenTest -Pcase=panic_trace_order` and the seven cases above pass.
