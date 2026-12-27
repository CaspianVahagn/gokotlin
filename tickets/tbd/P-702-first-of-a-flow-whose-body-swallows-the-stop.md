# P-702 · `first()` of a flow whose body catches `Exception` around `emit` returns the last value

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`first()` returns the first value also when the flow body swallows the stop.

## Evidence
Found by the triage of Q275, 2026-12-27. **Silently wrong.**

```kotlin
val f = flow { for (i in 1..4) try { emit(i) } catch (e: Exception) { println("swallowed") } ; println("body end") }
println(f.first()) // JVM 1, gokt 4
```

The lines `swallowed` are as on the JVM; each later `emit` sets the result of `first` again.

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin: `first()`, and `take(n)` with such a body (right today)
- [ ] Definition of Done (CLAUDE.md) satisfied
