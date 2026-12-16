# P-353 · **Silently wrong.** Constants lose their Go type where Kotlin's type is `Comparable<*>` (Q826)

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-352 |
| Depends on | — |
| Route | drone (one-line rule change + golden) |
| Spec | docs/dialect.md (Casts, `Any`), ADR-0019 not involved |

## Goal
A `Long`, `Float`, `Short`, `Byte` or unsigned constant stored where Kotlin's type is `Comparable<*>` (Go `any`) keeps its Go type, as it already does for `Any`.

## Scope
- in: the typed-constant rule of `exprAs` in `compiler/backend/src/main/kotlin/gokotlin/backend/IrToGo.kt` ("an untyped constant ... keeps its type in an `any`"): test `TypeMapper.isGoAny(expected)` (or the `anyType` predicate) instead of `isAny || isNumber`.
- out: Q827 (static `Double.toShort()` conversion, with Q209).

## Deliverables
- `IrToGo.kt` rule fix
- golden case (new or extended) with `val v: List<Any?> = listOf(4L, 5.5f, 7u, null)` style inference, plus `mapOf("a" to 1L, "b" to "x")`

## Acceptance criteria
- [ ] `listOf(4L, 5.5f, 7u, null)` gives `v[0] is Long == true`, `v[2] is Int == false`, `v[1] is Float == true`
- [ ] no existing golden output changes (Go diffs only where a constant gains its type)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-352 (Q826). The golden `is_number_type` writes `listOf<Any?>` to avoid it; it can switch back to inference once fixed.

## Completion note (2026-12-16)
- `IrToGo.kt` `exprAs` (typed-constant rule, "an untyped constant ... keeps its type in an `any`"): the condition is `TypeMapper.isGoAny(expected) || TypeMapper.isNumber(expected)` instead of `isAny || isNumber`. `isGoAny` is `isAny` or Go's `any` (`map(type) == any`, which `Comparable<*>` and `Comparable<*>?` map to), so a constant into `Comparable<*>` / `Comparable<*>?` keeps its type. `isNumber` stays for `Number`.
- Golden `comparable_typed_constants` (new): `listOf(4L, 5.5f, 7u, null)` gives `[]any{int64(4), float32(5.5), uint(7), nil}`, `v[0] is Long` true, `v[1] is Float` true, `v[2] is Int` false, `v[2] is UInt` true; `mapOf("a" to 1L, "b" to "x")` gives `map[string]any{"a": int64(1), "b": "x"}`, `is Long` on `"a"` true, on `"b"` false. Output is deterministic (no map iteration printed).
- Golden `is_number_type.kt`: `listOf<Any?>(...)` is back to the inferred `listOf(...)`; its `.go` and `.out` are unchanged.
- Golden `numeric_edges.go` changed (the only other golden): `anys := []any{1.5, 'c', 2.0, 3, "s"}` is now `float32(2.0)` for the `2.0f` of `val anys: List<Any> = listOf(1.5, 'c', 2.0f, 3, "s")`, a `Float` constant that gains its type. `numeric_edges.out` is unchanged.
- Found, not fixed (out of scope): `v[0] == 4L` with `v: List<Any?>` inferred `Comparable<*>?` fails to compile with `unsupported: operator EQEQ on kotlin.Comparable?, kotlin.Long`. Not part of this ticket; the golden omits that line. Needs a follow-up ticket.
- Docs: `docs/dialect.md` not changed (no user-visible rule change beyond the existing `Any` behaviour); docs site not touched (per the brief).
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=comparable_typed_constants -PupdateGolden` then without update: pass; `-Pcase=is_number_type` pass; full `mise exec -- ./gradlew goldenTest` 578 passed, 1 failed (`numeric_edges`, the Float constant above), after `-Pcase=numeric_edges -PupdateGolden` re-run: pass. Final full `mise exec -- ./gradlew goldenTest` after that update: 579 passed, 0 failed (EXIT 0).
