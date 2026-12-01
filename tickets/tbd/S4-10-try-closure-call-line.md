# S4-10 · `//line` of the call that closes a try closure

| Field | Value |
|---|---|
| Stage / WP | S4.10 (follow-up of S4-06) |
| Depends on | S4-06, S0-07 |
| Route | drone |
| Spec | docs/spec/02-line-emission.md (line directives), docs/spec/05-exceptions.md#constraints |

## Goal
A frame of a `try` in a stack trace reports the Kotlin line of the statement that follows the try closure (or of the `catch` clause), not the `try` line: the `}()` that calls the closure has no `//line` of its own.

## Scope
- in: the Go printer (or the try lowering) emits a `//line` directive for the call of a function literal that carries a position, before its closing `}()`; the try closure call of `try` / `catch` / `finally` gets the `try` line.
- out: directives of other multi-line expressions (func literals passed as arguments); the frame names (S4-06 done).

## Deliverables
- `compiler/goast/src/main/kotlin/gokotlin/goast/Printer.kt` (or the try lowering in `IrToGo.kt`) – the directive for the closing call
- goldens regenerated: `tests/golden/try_catch*.go`, `exceptions_*.go`, `stacktrace.go`, `use.go`, `result.go` (only the `//line` lines change)

## Acceptance criteria
- [ ] the outer `main.Rethrowing` frame of `tests/golden/stacktrace` reports the `try` line (32), not the `catch` line (38); add that frame to `stacktrace.panic`
- [ ] `LineCoverageTest` still green; every try closure call has a directive
- [ ] `./gradlew goldenTest` green; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by S4-06: the Go line of `}()` after `return _t1` is the line after the last directive (the printer writes a directive only where a statement starts; a `//line` applies to the next physical line only). The Go call instruction of the closure is the frame that a trace shows.
- Q147 in docs/open-questions.md.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
