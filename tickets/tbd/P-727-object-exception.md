# P-727 · An `object` that extends a stdlib exception is refused, at line 1:1

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
`object Err : Exception("obj")` compiles and behaves as on the JVM.

## Evidence
Found by P-726 (before and after it): `object Err : Exception("obj")` with `fun main() { println(Err) }` is `Main.kt:1:1: error: unsupported: constructor delegation to another class (S3-06)`; JVM Kotlin prints `Err: obj`
(without the package). An `object` that extends a class of the program which is an exception works.

## Scope
- in: `object` and `data object` with a stdlib exception as superclass
- out: —

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, normal and `--prod` (or a diagnostic with the line and column of the object and a way out)
- [ ] Definition of Done (CLAUDE.md) satisfied
