# P-746 · **Silently wrong.** Data that a Go `Read` returns together with `io.EOF` is lost

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The rule of ADR-0054 (`rt.EOFLater`) holds for every receiver, whatever the nullability of the stub's parameter.

## Evidence
Found by the docs check of 2026-12-27.

Confirmed by the sentinel (`/var/tmp/sentinel/docrev/e`, also with 0.20.0-alpha). A Go module whose API does not name `io`:

```go
type R struct{ done bool }
func (r *R) Read(p []byte) (int, error) { if r.done { return 0, io.EOF }; r.done = true; p[0] = 'd'; return 1, io.EOF }
```

`R().read(ByteArray(4))` throws `GoError: EOF` instead of giving 1. The stub is `read(p: ByteArray?)`; `eofLater` in `codegen/GoCalls.kt` maps a nullable parameter to null, so it never equals the shape in `EOF_LATER`. With `import go.io.Reader` the stub has `ByteArray` and it works.

## Scope
- in: every method of `EOF_LATER`, each with nullable and non-null parameters; the `fResult` twin; the result type if it can be nullable
- out: package functions (ADR-0054)

## Acceptance criteria
- [x] Golden or interop case with a Go module of its own; data and the later EOF both seen
- [x] Unit test over all entries of `EOF_LATER`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `hasEofLaterShape` (codegen/GoCalls.kt): a `ByteArray` of the `EOF_LATER` shape may be nullable, parameter or result; a nullable `Int` / `Long` / `UByte` / `String` is a Go pointer and no match. ADR-0054, docs/dialect.md and CHANGELOG updated. Checked the other places that compare stub types (`stringMethod`, `rangeKind`, `GoNames`): no other silent miss of a nullable form on stubs; one in the naming of user members (`GoNameRules.pickedUpByGo`): P-751.
- Deviations from ticket/spec: the case is an e2e app (`tests/e2e/go_eof_later`, a Go module of its own), not a golden: goldens bind the standard library only
- Findings / open questions added: P-751
- Verification: EofLaterShapeTest; e2e go_eof_later; goldens go_read_n_with_error, go_package_qualifier: pass
