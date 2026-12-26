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
- [ ] A golden with the output of JVM Kotlin, normal and `--prod`; no temporary for an object whose first use runs nothing
- [ ] Q1420 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
