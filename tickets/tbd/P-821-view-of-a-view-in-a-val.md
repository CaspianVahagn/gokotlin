# P-821 · `withIndex()` of a `val` that holds a map view is an internal error

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.1 or later |
| Depends on | P-814 |
| Route | major |
| Spec | ADR-0064, docs/dialect.md (map views) |

## Goal
The program compiles and prints what the JVM prints.

```kotlin
fun main() { val m = mapOf(1 to 2); val vs = m.values; val ws = vs.withIndex(); println(ws.fold(0) { a, (_, x) -> a + x }) } // JVM 2
```

Today: `internal error ... in call to rt.IndexedIterable, type []int of vs does not match rt.Iterable[T]`.

## Scope
- in: the same for `m.keys` and `m.entries`, for a `Set` and an `Array` in a `val`, and for `ws` passed on or walked twice
- out: `withIndex()` of a list as a lazy value (P-815)

## Acceptance criteria
- [ ] Goldens with the forms above, same output as the JVM, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-814 (2026-12-29); the same with 0.22.0-alpha.

## Completion note
