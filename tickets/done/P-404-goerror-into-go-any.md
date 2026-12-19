# P-404 · GoError passed to a Go any parameter is the Go error, not the rt wrapper (Q797)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong, open-questions triage 2026-12-19) |
| Depends on | — |
| Route | major |
| Spec | row Q797 in docs/open-questions.md; docs/research/2026-12-open-questions-triage.md (class B) |

## Goal
`sprintf("read: %v", io.EOF)` prints `read: EOF` and `%w` wraps the Go error itself (today `read: GoError: EOF` and `%!w(*rt.GoErrorBase=...)`): a `GoError` (and a Kotlin exception wrapping a Go error) that goes into a Go parameter of type `any` is unwrapped as for a parameter typed `error` (`rt.ErrorOf`). Decide what a non-Go Kotlin exception becomes there (it is not an `error` value unless it implements one).

## Acceptance criteria
- [x] golden reproducing the triage case prints Kotlin's result (repro was `/tmp/triage/r/q797.kt`; copy it into the golden)
- [x] Q797 moved to docs/close_questions.md; CHANGELOG `## Unreleased` / `### Fixed`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-19)

**Summary.** A Kotlin value that goes into a Go call's parameter of type `any` (a single parameter or an element of a `...any`, declared `Any` / `Any?` in the stub, not a type parameter) is converted by its static type (`GoCalls.errorIntoAny`):
- `GoError` / `GoError?` (a smart cast included): `rt.ErrorOf(e)`, as for a parameter of type `error`; a Go error read straight from Go (`rt.WrapError(io.EOF)`) is passed as `io.EOF`.
- `Throwable` / `Exception` (nullable or not; the only classes a GoError can hide behind besides `Any`): the new `rt.ErrorOfThrowable(t) error`, the Go error inside a GoError, the exception itself otherwise, nil for null. It returns `error`, not `any`, because `go vet` rejects an `any` operand of `%w`.
- anything else unchanged: a Kotlin exception class is already a Go `error` (`Error()` is Kotlin's `toString`, `%w` wraps the object); an `Any` holding a GoError stays the Kotlin object (decision, Q1015 for the owner).

`sprintf("read: %v", eof)` is `read: EOF`, `errorf("x: %w", errUnexpectedEOF)` wraps the sentinel itself (`errors.Unwrap` gives it, `%T` is `*errors.errorString`), `catch (e: Exception) { fmt.println("caught:", e) }` prints the Go text. Kotlin's own `println(e)` / `"$e"` keep `GoError: EOF`.

**Deviations.** The triage repro's `sprintf("read: %w", e)` is not in the golden as written: `go vet` rejects `%w` in `fmt.Sprintf` (it is for `fmt.Errorf`); the golden uses `errorfResult("read: %w", e)` for the same case. The golden `go_reader_impl_eof` now prints the full wrapped message instead of a prefix check (`wrapped: truncated after 0 bytes: unexpected EOF`).

**Findings.** Q1015 (an `Any` holding a GoError stays the wrapper: by design or a run-time unwrap, owner), Q1016 (other places where a value becomes a Go `any`: Go struct field writes, `any` results of Kotlin members / `(T, error)` lambdas, a GoError inside a collection or a spread array).

**Docs.** `docs/dialect.md` *Go interop, Errors* (new bullet); CHANGELOG `## Unreleased` / `### Fixed`; Q797 moved to `docs/close_questions.md`. Docs site pages to update (not edited in this tree): `interop/calling-go.mdx` (errors paragraph), `guide/exceptions.mdx` (GoError list), `reference/agents.mdx` (Go errors bullet).

**Verification.**
- `./gradlew goldenTest -Pcase=go_error_into_any` (new) -> PASS
- `./gradlew goldenTest -Pcase=<n> -PupdateGolden` for the 57 goldens that import `go.*` and mention an exception or Go error (`go_error_sentinel_equality`, `go_reader_impl_eof` among them), plus 8 more that hold one through `Result` / `err()` -> all PASS; the only `.go` change is `go_reader_impl_eof` (`fmt.Errorf(..., rt.WrapError(io.ErrUnexpectedEOF))` -> `io.ErrUnexpectedEOF`, plus its tightened print)
- `./gradlew :compiler:backend:test` -> pass
- `(cd rt && go vet ./... && go test ./...)` -> pass (new `TestErrorOfThrowable`)
- `./gradlew launcherSync` -> `gokt/` unchanged
