# P-833 · Small findings of the comparison with JVM Kotlin

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | P-797 |
| Route | major |
| Spec | docs/research/2026-12-compare-with-jvm.md, docs/dialect.md |

## Goal
These programs run as on the JVM:

```kotlin
val s: String? = "b"; s.orEmpty().padStart(3, 'x')               // invalid Go: *string given as string; also "b".orEmpty().drop(5)
if (true.takeIf { e -> e } ?: run { x = 2; false }) println(x)    // non-boolean condition
mapOf(1 to 2).entries.fold(mapOf(3 to 4).mapValues { (a, b) -> a + b }) { acc, (k, v) -> acc.mapValues { (c, d) -> d + v } } // name <destruct>
listOf<Int>().subList(3, 1)                                       // JVM IndexOutOfBoundsException, ours IllegalArgumentException
```

## Scope
- in: `orEmpty` first, then the causes `elvis-condition`, `destruct-name`
- in: `empty-sublist` copies a detail of the JVM's `EmptyList`: fix it if it is one line, else propose won't fix
- in: a refused `run { ..; (-4) as Any? } is String` inside a lambda (seed 2, not made small)

## Acceptance criteria
- [ ] The small programs as golden cases, same output as the JVM, normal and `--prod`
- [ ] The lines of the causes are gone from `tests/compare/known.txt` and `causes.txt`, and `./gradlew compareJvm` finds nothing new
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-797 (2026-12-29) with generated programs, not caused by 0.22.0-alpha as far as known.
- One generated program made the Go compiler itself panic (nil dereference in `ssagen`); it was lost and could not be repeated.

## Completion note
