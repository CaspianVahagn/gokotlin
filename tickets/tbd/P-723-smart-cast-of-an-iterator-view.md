# P-723 · Go that does not compile: the smart cast of a `var` of a wider `Iterator` type

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The smart cast reads the class behind the view.

## Evidence
Found by P-722, 2026-12-27; the same code path as P-213, without `iterator()` results.

```kotlin
class It(val n: Int) : Iterator<Int> { var i = 0; override fun next() = i++; override fun hasNext() = i < n }
fun main() { var v: Iterator<Number> = It(1); v = It(2); println(v.next()) }
```

`impossible type assertion: v.(*It)`: `v` holds `rt.WidenIterator[any, int](NewIt(2))`, and Kotlin smart-casts `v` to `It` after the assignment.

## Scope
- in: the smart cast of an `Iterator` view (`rt.Unview`, as for an `Iterable`, P-208; also that the result of the call is the wider element type where Kotlin reads it as such)

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, or a diagnostic
- [ ] Definition of Done (CLAUDE.md) satisfied
