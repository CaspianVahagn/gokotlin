# P-671 · An object argument of an `inline fun` is initialised at the first read, not at the call

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; Q1420 |

## Goal
An object with an initialiser that has an effect is initialised where JVM Kotlin initialises it.

## Evidence
`inline fun early(skip: Boolean, c: Any): Int { if (skip) return 0; println("body"); println(c === Late); return 1 }` with `object Late { init { println("Late") } }`: `early(true, Late)` never prints `Late`; `early(false, Late)` prints `body` before `Late`. The JVM prints `Late` first in both. Found by P-680, and so before it.

## Acceptance criteria
- [x] A golden with the output of JVM Kotlin, normal and `--prod`; no temporary for an object whose first use runs nothing
- [x] Q1420 closed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: `ReturnableBlocks` keeps an object whose first use runs something as a value of the call: it is moved to the read, or into a vararg, only when `isInertObject`, which now also sees through the constructors of superclasses of the program (`object Dot : Shape()`). Golden `object_argument_order`.
- Review fix: a companion has no Go type for a temporary, so its trigger is a statement at the call and the companion itself stands at the reads; a companion of a library header counts as inert.
- Deviations: none
- Findings / open questions: Q1424 (P-675).
- Verification: see the scout report; the programs of the goldens print what JVM Kotlin prints, built normally and with `--prod`.

