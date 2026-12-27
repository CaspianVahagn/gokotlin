# P-738 · A `Set` or `Map` key of a class of the standard library exception is refused

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
`setOf(RuntimeException("x"))` compiles, by identity.

## Evidence
Found by P-730, 2026-12-27 (probe `/var/tmp/sentinel/p730/b`): `setOf(ex, ex2)` and `mapOf(ex to 1)` of `RuntimeException` are
`set element type kotlin.RuntimeException: only primitive integers, ...` (the Go form is the interface `rt.Exception`).

## Scope
- in: stdlib exception types (and `Throwable`) as set elements and map keys; identity, or the `equals` a subclass of the program declares; `GoError` by its Go error
- out: —

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
