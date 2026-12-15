# P-340 · **Silently wrong.** A nil slice returned by a Go function becomes `null` in a nullable place (Q793)

| Field | Value |
|---|---|
| Stage / WP | post-POC (found in P-325, goktmark index P-324) |
| Depends on | P-325 |
| Route | major (interop codegen) |
| Spec | ADR-0019 (arrays never nil), ADR-0048 (non-null Go results), docs/dialect.md (Bytes, nullable collections) |

## Goal
A Go function result bound as a non-null `ByteArray` / `List<T>` / `Map<K, V>` stays non-null when stored in a nullable place: `val b: ByteArray? = bytes.trimSpace("   ".toByteArray())` is an empty array, `b == null` is false.

## Scope
- in: where a non-null slice / map result of a Go call (or a Go field / variable read) widens to a nullable Kotlin type (assignment, argument, return, collection element, `?:`), normalise nil to the empty value (`rt.NonNilSlice(x)` or an inline `if x == nil { x = []T{} }`), only at those widenings, so the common non-null path stays a plain call. Also `rt.WidenList` / `rt.PtrList` / `rt.WidenStructList` keeping nil (noted in P-325).
- out: Kotlin-made arrays (P-325 done).

## Acceptance criteria
- [ ] golden `go_nil_slice_into_nullable` (new): `bytes.TrimSpace`, `strings.Fields("")` (non-nil in Go, check), a Go map result, a Go struct field slice, each widened four ways.
- [ ] Definition of Done (CLAUDE.md) satisfied.
