# P-724 · Go that does not compile: an iterator whose `next()` returns `Nothing`, used as an `Iterator<T>`

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
Such a class is an `rt.Iterator` of the element type it is used as, or its use is a diagnostic.

## Evidence
Found by P-722, 2026-12-27.

```kotlin
fun f(i: Iterator<Int>) = println(i.hasNext())
fun main() { f(object : Iterator<Int> { override fun hasNext() = false; override fun next(): Nothing = throw NoSuchElementException() }) }
```

`*mainObj1 does not implement rt.Iterator[int] (wrong type for method Next)`: `have Next()`, `want Next() int`. The same for `object : Iterator<Nothing>` as the `iterator()` of an `Iterable<Int>`.

## Scope
- in: a `next()` of the result type `Nothing`

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, or a diagnostic
- [ ] Definition of Done (CLAUDE.md) satisfied
