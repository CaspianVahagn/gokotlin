# P-722 · Go that does not compile: an `iterator()` result that is a narrower element type or a stdlib iterator

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | P-699 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
Such a class is an `rt.Iterable`, or its use as one is a diagnostic.

## Evidence
Left by P-699, 2026-12-27.

```kotlin
class It : Iterator<Int> { var i = 0; override fun next() = i++; override fun hasNext() = i < 2 }
class R : Iterable<Number> { override fun iterator(): It = It() }
class L : Iterable<Int> { override fun iterator(): ListIterator<Int> = listOf(1).listIterator() }
fun main() { val a: Iterable<Number> = R(); val b: Iterable<Int> = L() }
```

`*R does not implement rt.Iterable[any] (wrong type for method Iterator)`. `for (x in R())` alone compiles and has to keep compiling.

## Scope
- in: `CovariantIteratorLowering`: the two cases (a view `rt.WidenIterator`, or a diagnostic where the value is used as the `Iterable`)

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, or the diagnostic
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `CovariantIteratorLowering` also declares `Iterator<E>` for a stdlib iterator result and for a result with elements of a subtype of `E`. The latter returns the view `rt.WidenIterator` (the conversion of the return value), and a call peels it with `rt.Unwiden` (new, `gokotlin.internal.unwiden`). No cost per element in a `for` over the class; one view per `iterator()` call.
- Deviations from ticket/spec: none
- Findings / open questions added to docs/open-questions.md: tickets P-723, P-724.
- Verification: probes against JVM Kotlin, normal and `--prod`; goldens `iterator_narrower_result`, `iterator_narrower_result_reference`; `rt` `TestUnwiden`.
