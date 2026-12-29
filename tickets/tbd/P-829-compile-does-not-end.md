# P-829 · The compiler does not end for nested `map` with `?.let`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | P-797 |
| Route | major |
| Spec | docs/research/2026-12-compare-with-jvm.md, docs/dialect.md |

## Goal
This program compiles in a normal time:

```kotlin
fun main() { println(listOf<List<List<Int>?>?>(null).map { xs -> xs?.let { it.map { v -> v?.let { it.map { 1 } } } } }) }
```
Today the compiler was stopped after 165 s.

## Scope
- in: find the pass whose time grows with the depth (stack dumps show `SelectValueLowering`); measure depth 1, 2, 3, 4, before and after
- in: a test that fails when the time grows exponentially again

## Acceptance criteria
- [ ] The small programs as golden cases, same output as the JVM, normal and `--prod`
- [ ] The lines of the causes are gone from `tests/compare/known.txt` and `causes.txt`, and `./gradlew compareJvm` finds nothing new
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-797 (2026-12-29) with generated programs, not caused by 0.22.0-alpha as far as known.
- Cause in `causes.txt`: `endless-compile`. Seed 2, program 11.

## Completion note
