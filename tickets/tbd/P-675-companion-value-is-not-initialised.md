# P-675 · A companion that is used as a value is not initialised

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (objects and companions); Q1424 |

## Goal
A companion object with an initialiser that runs code is initialised where JVM Kotlin initialises it, also when it is used as a value.

## Evidence
`class H { companion object : Named { init { println("H") }; override val name = "h" } }` and `fun take(x: Named)`: `take(H)` never prints `H`, neither does `va(H)` of an `inline fun va(vararg x: Named)`. The Go is the variable `HCompanion` without `hClassInit.Run(initHCompanion)`. The JVM prints `H` before the call. So in 0.20.0 too; found by the review of P-671, which handles only an argument of an `inline fun` that is no vararg.

Review of P-671, refused with a diagnostic, also in 0.20.0-alpha: `o === c` of two companions in an inlined body (`identity comparison === of C.Companion, H.Companion`), a companion captured by a nested lambda (`H.pipe { h -> listOf(1, 2).map { x -> x + h.f() } }`: `type H.Companion`), a lambda whose value is a companion (`val f = { C.apply { } }`: `type kotlin.Function0`). Do them here when a companion as a value gets a Go type, else write them down as a limit.

## Acceptance criteria
- [ ] Goldens with the output of JVM Kotlin, normal and `--prod`
- [ ] Q1424 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
