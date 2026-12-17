# P-364 · A bound reference to an `rt.Opt` member evaluates its receiver once (Q863)

| Field | Value |
|---|---|
| Stage / WP | post-POC (P-348 follow-up) |
| Depends on | P-348, P-349 |
| Route | drone (copy the P-349 pair adapter pattern) |
| Spec | ADR-0055 §2 (phase 2), `docs/dialect.md` (callable references) |

## Goal
`next()::find` or `holder.current::find` (a `var`) of a member with an `rt.Opt` result (P-348) evaluates the receiver when the reference is made, as Kotlin does, not at every call of the adapter func.

## Scope
- in: the `rt.Opt` reference adapter in the backend (bind an unstable receiver once: `func(m func(...) ...) ... { ... }(recv.Find)`, as P-349's pair adapters do, `PairResults.kt`).
- out: pair adapters (P-349 does it already).

## Acceptance criteria
- [ ] golden `opt_bound_reference_receiver` (receiver with a side effect, called twice: one effect; a `var` receiver changed after the reference is made: the old receiver is called); `.out` matches Kotlin/JVM semantics.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Silently wrong today when the receiver has effects or the `var` changes (Q863, found in P-349).
