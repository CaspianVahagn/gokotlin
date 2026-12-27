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
- [x] Goldens with the output of JVM Kotlin, normal and `--prod`
- [x] Q1424 closed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `lower/CompanionValueLowering.kt` (last before `ExpressionToStatementLowering`) rewrites a value read of a lazy companion into `{ H; H }`: `hClassInit.Run(initHCompanion)` in front of the statement, then `HCompanion`. No trigger for an inert companion, for the receiver of a member the companion declares, inside the companion, or where one already stands (`IrGetObjectValue.startedBefore`, set by `ReturnableBlocks` and `BoundReferenceLowering`). With it: `Iterator<T>.withIndex()` (`rt.IteratorWithIndex`), the dead `IntIterator` entry of `VarargWrites` is gone. Goldens `companion_value_initialised`, `iterator_with_index` (output of JVM Kotlin).
- Deviations: the three refused forms stay refused and are written down as a limit (docs/dialect.md, Q1401). A companion of a library of `dependencies:` used as a value is still not started: P-654.
- Findings: Q1401, P-654; Q1424 closed.
