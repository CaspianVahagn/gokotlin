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
- [x] An e2e or golden case of a `dependencies:` library with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: the package of a lazy companion gets the exported `func StartLCompanion() { lClassInit.Run(initLCompanion) }` where another Go package reads the companion as a value or a statement; the program calls it at the read. For a library it is a fifth kind of demand (`companionStarts`, key = the class), the header records the name (role `start`); an inert companion gets nothing. It also serves the packages of one project (found here: since P-675 `take(L)` of another package was Go that does not type-check, `undefined: lClassInit`), external tests and `@file:GoBuild` variants.
- Deviations: ADR-0045 "Amended in P-654"; no change of its rules.
- Verification: golden `companion_value_library` (`.packages` + `.header`; output of JVM Kotlin), `library_mode_demand`, `library_mode_demand_unknown` extended; unit tests in `LibraryBuildTest` (chain of two libraries, cache hits), `BuildVariantsTest`, `ExternalTestPackagesTest`; the e2e of a real `dependencies:` project compared by hand with JVM Kotlin, normal and `--prod`.
