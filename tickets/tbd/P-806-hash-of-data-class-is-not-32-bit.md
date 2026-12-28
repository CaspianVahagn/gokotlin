# P-806 · `hashCode()` of a data class or value class is not cut to 32 bits

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | docs/dialect.md (width of `hashCode`), Q118 |

## Goal
The generated `hashCode()` gives the number that Kotlin gives, as the documentation promises.

## Scope
- in: `data class D(val a: Double, val b: Double)`: `D(1.0, 2.0).hashCode()` is 34327232512, while `(1.0 to 2.0).hashCode()` is -32505856, the value of the JVM: `result*31 + h` runs in 64 bits
- in: data classes, value classes with several properties, a user `hashCode` that calls `super` or a generated one, nested and generic ones
- in: first look for the reason in Q118 and the golden files; if it was decided, correct `docs/dialect.md` instead
- in: cost: maps with such keys and the size of the generated code, before and after
- out: a user's own `hashCode` with `31 * x + y` (P-794)

## Deliverables
- `compiler/backend` or `rt/hash.go`; goldens

## Acceptance criteria
- [ ] Equal to the JVM for the cases above, normal and `--prod`
- [ ] No slowdown beyond ±0.05 in goktmark and gokt-1brc
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found while checking value classes (2026-12-28).

## Completion note
