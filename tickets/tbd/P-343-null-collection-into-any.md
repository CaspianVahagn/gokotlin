# P-343 · A null nullable collection given to `Any?` stays null (Q806, silently wrong)

| Field | Value |
|---|---|
| Stage / WP | post-POC (found in P-334) |
| Depends on | P-340 |
| Route | major (codegen of the conversion to `any`) |
| Spec | docs/dialect.md (null safety), ADR-0019 (nil = empty or null) and its P-340 amendment |

## Goal
`val l: List<Int>? = null; val a: Any? = l; println(a == null)` prints `true`, as in Kotlin.

## Scope
- in: a value of static type `List<E>?`, `MutableList<E>?`, `Map<K, V>?`, `MutableMap<K, V>?`, `Set<E>?`, `MutableSet<E>?` and nullable primitive arrays (`ByteArray?`, ...) that reaches a Go `any` (assignment, argument, result, element of a `List<Any?>`, string template / `println`): a nil collection becomes a nil interface (an `rt.IfaceOrNil`-like helper or an inline `if x == nil`), so `== null`, `?:`, `as T?` and `as T` (NPE) behave as in Kotlin. Only for a **nullable** static type: a non-null `List` that is a nil slice is an empty list (ADR-0019, P-340) and must stay a non-nil `any`.
- out: nils inside Go collections and callbacks (Q799).

## Acceptance criteria
- [ ] golden `null_collection_into_any` (new): every type above, each path (local, argument, result, list element), `== null`, `?:`, `as List<Int>?` gives null, `as List<Int>` throws `NullPointerException`; a non-null empty list from Go (`bytes.TrimSpace` of spaces) into `Any` is not null.
- [ ] No extra allocation where the value is not nil (`-gcflags=-m` / `.escape` where it applies); common code that does not reach `any` is unchanged (golden diffs reviewed).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Found 2026-12-16 while writing golden `cast_generic_collection` (P-334). P-331's `rt.NotNilSlice` / P-340's `rt.OrEmpty` sit at the same boundary: keep the rules consistent. Q806.
