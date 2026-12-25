# P-521 · A reading `vararg` function sees a write to the spread array that happens during the call

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-507 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`f(*arr)` reads the elements that `arr` had at the call, as in Kotlin.

## Evidence (reproduced with 0.19.0-alpha, and after P-507)
**Silently wrong.**
```kotlin
val glob = intArrayOf(1, 2)
fun read(vararg xs: Int): Int { glob[0] = 42; return xs[0] }
fun main() { println(read(*glob)) }   // 42, Kotlin 1
```
P-507 copies the array when the called function (any override) writes to its `vararg` or keeps it. A function that only reads it gets the array itself, so a write through another name of the same array while
the function runs is seen: by the body, by a function or lambda it calls, by another goroutine.

## Scope
- in: decide what a reading body may do for the call to stay `f(arr...)`: no write to any array of the element type, no call that could make one (a call of a function value, of an open member), as
  `VarargWrites.keeps` already walks the body; the spread array may also be known to have no other name (a local that is never stored or captured)
- in: measure how many calls of the sample projects get a copy again (`slices.Clone` before / after); the rule must keep `logLine("AUDIT", *fields)` without one
- out: writes of another goroutine without synchronisation (a data race in Kotlin too)

## Acceptance criteria
- [ ] a golden with the output of JVM Kotlin: a global array, an array of a field of the receiver, a lambda parameter that writes; no copy where the body calls nothing that can write
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
