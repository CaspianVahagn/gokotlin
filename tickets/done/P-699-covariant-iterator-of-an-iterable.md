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
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `lower/CovariantIteratorLowering.kt` declares such an `iterator()` with `Iterator<E>` and casts each call back (`IrToGo`: `x.(*It)`), so the class is an `rt.Iterable` also for type tests and conversions; a reference to it is a diagnostic.
- Deviations from ticket/spec: the Go of a program with such a class that compiled before (`for (x in R())`) has the interface result and a type assertion at calls.
- Findings / open questions added to docs/open-questions.md: ticket P-722.
- Verification: probes against JVM Kotlin, normal and `--prod`; goldens `covariant_iterator`, `covariant_iterator_reference`.
