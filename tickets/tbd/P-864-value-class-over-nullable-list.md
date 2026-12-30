# P-864 · A value class over a nullable list is null in a `T`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.5 |
| Depends on | P-854 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`Ids(null)` is a value, not null, wherever its static type is lost.

## Scope
- in: **silently wrong**; the JVM prints `false` and `[Ids(xs=null)]`, gokt `true` and `[null]`
- in: the same for a map, a set and a function type in the value class, in an `Any?`, a `T`, a list, a map, `==`, `toString()`

```kotlin
@JvmInline value class Ids(val xs: List<Int>?)
fun <T> isNull(t: T) = t == null
fun main() { println(isNull(Ids(null))); println(listOf(Ids(null))) }
```

## Acceptance criteria
- [ ] golden, the output of the JVM, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-854 (2026-12-30), older than that work. Rare; a known limit in the notes of 0.22.4.
