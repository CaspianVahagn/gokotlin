# P-654 · A companion of a library used as a value is not initialised

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | P-675 |
| Route | scout |
| Spec | docs/dialect.md (objects and companions, libraries) |

## Goal
A lazy companion of a library of `dependencies:` that the project uses as a value starts where JVM Kotlin starts it.

## Evidence
Library `lib`: `interface Named { val name: String }`, `class L { companion object : Named { init { println("L") }; override val name = "l" } }`. Project: `fun take(x: Named) { println("take"); println(x.name) }`, `take(L)`. JVM Kotlin prints `L`, `take`, `l`; the Go prints `take`, `L`, `l`. The call is `Take(store.LCompanion)`: `lClassInit` is unexported and the header does not say whether the companion is lazy (`objectStatement` returns null for a header companion). A statement `L` and an `init` that is only observed by its effect are lost the same way.

## Scope
- in: the library exports what the project needs to start the companion (a demand of the project, as for other helpers, P-198), or the value itself is started behind `LCompanion`.
- out: companions compiled with the project (P-675).

## Acceptance criteria
- [ ] An e2e or golden case of a `dependencies:` library with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
