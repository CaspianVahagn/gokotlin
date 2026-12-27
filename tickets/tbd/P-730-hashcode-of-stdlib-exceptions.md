# P-730 · `hashCode()` and `equals` of an exception of the standard library are refused

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md (exceptions) |

## Goal
`ex.hashCode()` compiles for every exception.

## Evidence
Found by P-715, 2026-12-27 (probe `/var/tmp/sentinel/p730/a`): `val ex = RuntimeException("x"); println(ex.hashCode())` is `call to kotlin.RuntimeException.hashCode has no Go mapping`; `val a: Any = ex; a.hashCode()` works.

## Scope
- in: `hashCode`, `equals` of an exception typed as a class of the stdlib
- out: —

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
