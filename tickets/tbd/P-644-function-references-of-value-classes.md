# P-644 · `V::dot` and `v::dot` of a value class

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), after 0.20.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
A reference to a member of a value class is a function value, as it is for a data class.

## Evidence
GG-002 (`~/development/gokotlin/gokt-gg/ray-trace/docs/gokotlin-findings.md`): `vs.zip(vs, V::dot)` and `v::dot` are refused with a diagnostic. GG-003 beside it: `listOf(1.0, 4.0).map(::sqrt)` is refused with a clear message, the limit is not in `docs/dialect.md`.

## Scope
- in: unbound and bound references to members of value classes; the limit of references to intrinsic stdlib functions in `docs/dialect.md`, or references to those that are one Go function (`math.Sqrt`)

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied
