# P-388 · `e.err == eof` of a caught `GoError` is never true (Q776, silently wrong)

| Field | Value |
|---|---|
| Stage / WP | pre-beta bug fix (owner 2026-12-19: fix before beta) |
| Depends on | — |
| Route | major (equality codegen of Go errors, rt) |
| Spec | Q776 in `docs/open-questions.md`; ADR on Go errors / `GoError` (grep `docs/adr` for GoError, `rt.WrapError`); `docs/dialect.md` "Errors" |

## Goal
`catch (e: GoError) { if (e.err == eof) ... }` is true when the Go error is `io.EOF`, as Kotlin's `==` on the same Go error value reads.

## Scope
- in: `==` / `!=` / `equals` between Go error values and between a Go error and a Go error sentinel (`io.EOF`, `go.os.errNotExist`, ...), the generated `rt.Equals(e.Err(), rt.WrapError(io.EOF))` compares the raw error with a wrapped one. Find every place an operand is wrapped on one side only (the Kotlin type of `e.err` vs the type of the stub constant), make both sides the same representation, or compare Go errors by Go `==` (identity, as Go code does; `errors.Is` stays the explicit `` `is`(e, eof) ``). Also `when (e.err) { eof -> }`.
- out: `errors.Is` semantics for `==` (Go code uses `==` for sentinels, so `==` stays identity).

## Acceptance criteria
- [x] golden `go_error_sentinel_equality` (`.kt`, `.go`, `.out`): `e.err == eof` true for `io.EOF`, false for another error, `!=`, `when` subject, a sentinel from another package, a nullable `GoError?`
- [x] Q776 moved to `docs/close_questions.md`, CHANGELOG `### Fixed`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in gokt-1brc. Workaround today: `` `is`(e, eof) ``.

## Completion note
- Date: 2026-12-19
- Summary: the operands were two representations of one Go error: `e.err` (`GoError.err: Any`, `$0.Err()`) is the raw Go `error`, a stub sentinel (`eof: GoError?`) is read as `rt.WrapError(io.EOF)`, and every `==` that involves them is `rt.Equals` (also `when` subjects, `contains` / `in` / `indexOf` / `lastIndexOf` through `rt.ListIndexOf`, list `==`). The fix is in rt, so every one of these paths gets it, including an `Any` that holds the Go error:
  - `GoErrorBase.Equals(other)` (`rt/throwable.go`): a `GoError` compares the wrapped errors as before; a Kotlin exception (`Throwable`) is never equal; any other `error` is the raw Go error, compared with Go's `==` (`sameError`, false instead of Go's panic for an uncomparable dynamic type).
  - `rt.Equals(a, b)` (`rt/equals.go`): after `a`'s own `Equals`, a `GoError` `b` decides (`e.err == eof`, raw on the left); symmetric with the case above.
  - Identity semantics as Go's `err == io.EOF`: a `*fs.PathError` is not `== errNotExist`; `errors.Is` stays `` `is`(e, eof) ``. `===` stays reported (Q162).
  - `x.equals(y)` of a stdlib exception (`eof!!.equals(e.err)`) was `call to kotlin.GoError.equals has no Go mapping`; it is now its `==` (`IrToGo`, next to P-318's `toString`: `anyCall`, `rt.Equals`). `hashCode()` of a stdlib exception stays reported (Q904).
  - Not needed: a compile-time rewrite. Hash sets and map keys of `GoError` / `Any` are reported at compile time (P-18), so no Go map compares wrappers by pointer.
  - Golden `go_error_sentinel_equality`: `e.err == eof` true for `io.EOF` (a caught `strings.Reader.ReadByte` EOF), false for another error (`strconv.Atoi`), both orders, `!=`, `equals` both receivers, a sentinel of `io/fs` (`throw errNotExist!!` caught), `when (e.err)` and a `when` over `Any` with three sentinels, a nullable `GoError?` (`maybe?.err == eof`, `none?.err == eof`, `maybe == eof`), wrapper against wrapper, raw against its own wrapper, two raw reads of `io.EOF`, `contains` / `in` / `indexOf` of a `List<Any?>`, and a Kotlin exception against a Go error (false both ways). Before the rt change 14 of its 28 lines printed the wrong value (rt of master with this compiler).
  - rt test `TestGoErrorEqualsRawError` (13 rows: raw / wrapper both orders, null, same text but another error, Kotlin exception both orders and wrapped, raw vs string).
- Deviations from ticket/spec (+ ADR link): none. No ADR: the representation of Go errors (ADR-0009, P-19) is unchanged, only `==` between its two forms.
- Findings / open questions added to docs/open-questions.md: Q904 (hashCode of a raw Go error vs its `GoError` differ although they are now `==`; `hashCode()` of a stdlib exception reported).
- Docs: `docs/dialect.md` "Calling Go" / Errors bullet and the exceptions bullet (P-318 line). Docs site pages to update: `interop/calling-go.mdx` (the `GoError` paragraph near "`e.err` is the Go error itself", and the `===` line in the limits list), `guide/exceptions.mdx` (the `GoError` / `e.err` rows).

- Verification: `goldenTest -Pcase=go_error_sentinel_equality` PASS (gofmt, vet, golden `.go`, stdout); `goldenTest -Pcase=<c>` for the 64 goldens whose name mentions error / catch / throw / eof / equal or whose `.kt` uses `GoError`, `eof`, `errNotExist`, `errUnexpectedEOF` (incl. `go_error_identity`, `go_error_identity_ref`, `go_errors`, `go_bridge_catch`, `go_read_n_with_error`, `go_reader_impl_eof`, `try_catch`, `try_catch_more`, `try_error_checks`): 64 PASS, 0 SKIP; `:compiler:backend:test` green; `(cd rt && go vet ./... && go test ./...)` green. Full gate by the sentinel.
