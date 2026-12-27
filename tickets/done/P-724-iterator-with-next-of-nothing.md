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
- [x] Golden with the output of JVM Kotlin, or a diagnostic
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: New `NothingOverrideLowering` (first lowering): a member of the result type `Nothing` that overrides one with a result, `Any`'s three excepted, is declared with that result (`Unit`, Go `struct{}`, where a type argument makes it `Nothing` or `Unit`); calls keep the type `Nothing`. `userIterableWidens` / `userIterableConv` take `Nothing` elements (`Iterator<Nothing>` as `Iterator<Int>`). A reference to such a member is a diagnostic. This also builds the override for the program's own interfaces and open classes, which was reported as covariant. A program that compiled before and had such a member of a stdlib interface that it never used as the interface now has the result in the Go signature.
- Deviations from ticket/spec: none
- Findings / open questions added to docs/open-questions.md: P-734, P-735, Q1450.
- Verification: probes against JVM Kotlin, normal and `--prod`; goldens `nothing_override`, `nothing_override_reference`.
- 2026-12-27, sentinel: golden `nothing_override` updated for P-728 (one byte in classes without fields; nothing else changed).
