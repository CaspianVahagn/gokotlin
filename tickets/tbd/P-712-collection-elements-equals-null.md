# P-712 · **Silently wrong.** Elements of a collection compared with null do not reach the program's `equals`

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | P-704 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A comparison of elements calls the `equals` of the program where the JVM does, or the difference is decided by the owner.

## Evidence
Left by P-704, 2026-12-27. With `class Yes { override fun equals(other: Any?) = other == null }`:

1. `listOf(Yes()) == listOf<Yes?>(null)`, `listOf<Yes?>(null).contains(Yes())`, `indexOf`: the JVM calls `equals(null)` and answers `true`, gokt `false` (`rt.EqualsRef`, `rt.Equals` inside `rt`).
2. A class of a precompiled library whose `equals` does something for null: the program that uses it does not see the body and keeps the plain comparison; the other way round, `a == b` of two `Any` inside a precompiled library does not call the `equals` of a class of the program for a null `b`.

## Scope
- in: both, only for programs that have such a class; the Go of all other programs must stay
- out: data classes and the usual `equals` (harmless for null, P-704)

## Acceptance criteria
- [ ] Goldens with the output of JVM Kotlin for what is fixed
- [ ] Definition of Done (CLAUDE.md) satisfied
