# P-766 · The message for a data class as a generic key names `*Point`, a class that the program does not have

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | - |
| Route | drone |
| Spec | P-743 (style of the messages) |

## Goal
The older messages of `TypeMapper.argumentProblem` / `keyArgumentProblem` follow the style of P-743 / P-755: Kotlin's spelling, the names of the program, a way out that works, no ticket or ADR numbers.

## Evidence
Review of P-764 (2026-12-27): `index(ps) { it }` with `data class P` reports "type argument P for K of index, which uses it as a map key or set element: a data class or Pair key is a key struct in a Set / Map but `*Point` as a plain K, so one Go type could not serve both (P-129, ADR-002...". P-741 noted `kotlin.Exception` in the same messages.

## Acceptance criteria
- [ ] Every message of the two functions read and corrected; the ways out run against the JVM; diagnostic goldens updated
- [ ] Definition of Done (CLAUDE.md) satisfied
