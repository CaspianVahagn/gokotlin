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
- [ ] Goldens with the output of JVM Kotlin, normal and `--prod`
- [ ] Q1423 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
