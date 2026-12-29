# P-831 · Constants that Go computes itself: wrong type, overflow, index

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | P-797 |
| Route | major |
| Spec | docs/research/2026-12-compare-with-jvm.md, docs/dialect.md |

## Goal
These programs do what the JVM does:

```kotlin
val x: Long = maxOf(1L, -3L); println("x=${x}")                  // x=1; ours: int given as int64
println(maxOf(Long.MAX_VALUE, Long.MAX_VALUE) shl 3)              // -8; ours: constant overflows int64
("" + 'b' + 0).substring(5)                                       // an exception at run time; ours: invalid argument: index out of bounds
```

## Scope
- in: the causes `constant-max`, `constant-overflow`, `constant-index`
- in: `when (maxOf(-3L, 4000000000L)) { .. }` (int against int64, from seed 2)

## Acceptance criteria
- [ ] The small programs as golden cases, same output as the JVM, normal and `--prod`
- [ ] The lines of the causes are gone from `tests/compare/known.txt` and `causes.txt`, and `./gradlew compareJvm` finds nothing new
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-797 (2026-12-29) with generated programs, not caused by 0.22.0-alpha as far as known.

## Completion note
