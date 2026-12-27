# P-699 · An `iterator()` with its own iterator class as result is Go that does not compile as an `Iterable`

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
Such a class is an `rt.Iterable`, or the use of it as one is a diagnostic.

## Evidence
Found by P-697, 2026-12-27.

```kotlin
class It : Iterator<Int> { var i = 0; override fun next() = i++; override fun hasNext() = i < 2 }
class R : Iterable<Int> { override fun iterator(): It = It() }
fun main() { val i: Iterable<Int> = R(); for (x in i) println(x) }
```

`*R does not implement rt.Iterable[int] (wrong type for method Iterator): have Iterator() *It, want Iterator() rt.Iterator[int]`. A covariant result of a member of the program's own interfaces is a diagnostic already. `for (x in R())` alone compiles today and has to keep compiling.

## Scope
- in: covariant results of `Iterable.iterator`

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
