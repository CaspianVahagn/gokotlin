# P-795 · A report of the collection chains that do not fuse, on request

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | ADR-0044 |

## Goal
A developer can ask the compiler which chains keep one loop per stage and which call is the reason.

## Scope
- in: an option (not a warning by default) that lists each chain of two or more stages that stays unfused, with `.kt:line:col` and the call that stopped it
- in: what helps, where the gate knows it: `inline` on the called function (`vip` in `filter { it.active && vip(it) }`), or a `val` before the chain
- in: name of the option and form of the output as the other diagnostics of `gokt build`; a text for the performance part of the guide
- out: a wider gate; a warning by default (ADR-0044: no warning)

## Deliverables
- `CollectionChainFusion.kt` / `FusionGate.kt` – the reason instead of a plain no
- option in `gokt` and the Gradle plugin, docs

## Acceptance criteria
- [ ] `rows.filter { it.active && vip(it) }.map { }` is reported with `vip`; after `inline` it is not
- [ ] No report and no change of the generated Go without the option
- [ ] Deterministic order of the lines
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the viability review of 0.21.0-alpha (owner, 2026-12-28).
- The review measured 1.49 µs against 0.59 µs for 1000 rows with `inline`.

## Completion note
