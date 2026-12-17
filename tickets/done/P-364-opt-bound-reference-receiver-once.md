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

## Completion note

- Date: 2026-12-17
- Summary: reproduced first with `tests/golden/opt_bound_reference_receiver` (a `value class Segment`, `Finder.find(k): Segment?` is `rt.Opt[Segment]`, `next()::find` called twice and `holder.current::find` with a reassigned `var`). The generated adapter was `func(p0 int) *Segment { return Next().Find(p0).Ptr() }`: `next()` ran on each call (printed `next 2`, `next 3`), and the `var` receiver was read at each call. The bug reproduced for a call receiver and for a `var` property receiver. A `val` receiver stays as it was.
- Fix: `IrToGo.kt` `optAdapter`: the receiver binding (`func(m func(...) ...) ... { ... }(recv.Find)`) was only made for pair adapters (`pairs != null`); it is now made for every bound method value whose receiver is not stable (`stableBoundReceiver`: a parameter, a `val`, `this`, an object, a constant). No other code changed.
- Deviations: none. No ADR (no dialect change, it is the Kotlin semantics the dialect already states).
- Findings added: none.
- Verification:
  - `mise exec -- ./gradlew goldenTest -Pcase=opt_bound_reference_receiver` (after `-PupdateGolden` for the `.go`; the `.out` is written by hand: `next 1`, `5`, `7`, `3`, `null`) -> pass
  - `mise exec -- ./gradlew goldenTest` -> 609 passed, 1 failed: `coroutines_papercuts` (stdout diff) passes when run alone (`-Pcase=coroutines_papercuts`); it has a `.race` file, so it looks timing-sensitive under load. Not a change of this fix (no other `.go` golden changed).
  - `mise exec -- ./gradlew :compiler:backend:test :compiler:driver:test` -> BUILD SUCCESSFUL
- Changed goldens (`.go`): only the new `tests/golden/opt_bound_reference_receiver/opt_bound_reference_receiver.go`. No existing `.go` or `.out` changed.
