# P-674 · `for (x in iterator)` and `Iterator.asSequence()` are missing

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; Q1423 |

## Goal
Both compile and give the result of Kotlin.

## Evidence
`val it = xs.iterator(); for (x in it) println(x)`: `For-loop range must have an 'iterator()' method` (Kotlin has `operator fun <T> Iterator<T>.iterator()`); `it.asSequence()`: `Unresolved reference`. Also of a list, so not one of arrays. Found by P-672.

## Acceptance criteria
- [x] Goldens with the output of JVM Kotlin, normal and `--prod`
- [x] Q1423 closed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: `for` over an `Iterator<T>` already worked (S3-19, the identity `Iterator<T>.iterator()`); what failed was the iterator of a range or a string, typed `IntIterator` / `CharIterator`, of which no Go type exists. `iterator()` of the progressions and of `CharSequence` now returns `Iterator<T>` (the string one has an intrinsic, `rt.SliceIterable[rune]([]rune(s)).Iterator()`, and was not usable as a value before). `Iterator<T>.asSequence()` in `Sequences.kt`, once only as in Kotlin. `ForLoopsLowering.kt` needed no change.
- Deviations from ticket/spec: none. A loop over an iterator kept in a `val` still copies it to `_t<n>` (as before).
- Findings: none
- Verification: golden `for_over_iterator` (output of JVM Kotlin), goldenTest and goldenProdTest of the sequence / iterator / range cases, `:stdlib:checkStdlib`, `:compiler:backend:test`

