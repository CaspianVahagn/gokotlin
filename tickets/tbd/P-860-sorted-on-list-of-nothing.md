# P-860 · `sorted()` on a list of `Nothing`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`sorted()` and its siblings resolve for a `List<Nothing>`.

## Scope
- in: the program below and its sibling forms, compared with JVM Kotlin
- in: every function of our stdlib with extra overloads for `Double` and `Float` (`max`, `min`, `sortedDescending`, ..)

```kotlin
println(listOf(1, 2).mapNotNull { null }.sorted())
```

Now refused: "Overload resolution ambiguity", probably from the extra overloads for `Double` and `Float`.

## Acceptance criteria
- [ ] The program and its sibling forms give the output of JVM Kotlin, in normal and `--prod` builds; golden `sorted_of_nothing`
- [ ] A form that stays unsupported is a diagnostic with a way out
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-849 (2026-12-30), older than that work. Not silently wrong: the build stops.
