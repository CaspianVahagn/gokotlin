# P-832 · `xs.sumOf { 2 }` is refused as ambiguous

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | P-797 |
| Route | major |
| Spec | docs/research/2026-12-compare-with-jvm.md, docs/dialect.md |

## Goal
```kotlin
listOf(1).sumOf { 2 }                       // 2
xs.sumOf { if (it > 0) 1 else 0 }
listOf(1, 2).mapNotNull { null }            // []
```
compile. Today the overloads for `Int` and `Long` are an "Overload resolution ambiguity"; `mapNotNull { null }` is refused too.

## Scope
- in: why Kotlin picks `Int` (`@OverloadResolutionByLambdaReturnType`) and what our stdlib or session lacks
- in: the other functions with overloads by the result of the lambda (`maxOf { }`, `minOf { }`, `sumOf` of `Double`, `UInt`)

## Acceptance criteria
- [ ] The small programs as golden cases, same output as the JVM, normal and `--prod`
- [ ] The lines of the causes are gone from `tests/compare/known.txt` and `causes.txt`, and `./gradlew compareJvm` finds nothing new
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-797 (2026-12-29) with generated programs, not caused by 0.22.0-alpha as far as known.
- Cause `sumof-literal`: 35 of 990 programs, the most frequent finding of all. Common Kotlin: do it first.

## Completion note
