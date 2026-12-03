# S8-05 · v0.2 tooling scope, identifiers and release model (ADR)

| Field | Value |
|---|---|
| Stage / WP | S8 (plan), v0.2 tooling |
| Depends on | R-01 |
| Route | research |
| Spec | docs/spec/00-decisions.md (T1, T6, T8, T9); gokotlin-implementation-plan.md §S8 |

## Goal
Open the v0.2 tooling work with a recorded decision: what is in scope beyond the 0.1.0 POC, and the identifiers every later ticket depends on.

## Scope
- in: an ADR (next free number) amending T1 (scope: Gradle plugin, `gokt init`, `gokt debug`, IntelliJ plugin, publishing; still out: S6 export, S7 coroutines, S9 hardening)
- in: decisions that need the owner's input (record them as DECIDED in 00-decisions.md):
  - Go module path (T8, placeholder `github.com/gokotlin/gokotlin`): the real GitHub org/repo
  - Gradle plugin ID (`io.github.<user>.gokotlin` vs a domain the owner controls) and Maven group ID
  - version model: one version for compiler, stdlib, rt, bind, Gradle plugin, IntelliJ plugin (lockstep with the pinned Kotlin version)
  - CI (T6): GitHub Actions as the release gate from v0.2 on, or still local
- out: implementing any of it (S8-06..S8-10)

## Deliverables
- `docs/adr/NNNN-v02-tooling-scope.md` (new), row in `docs/adr/README.md`
- `docs/spec/00-decisions.md` – T1 amended, T6/T8/T9 updated, new rows for plugin ID / group ID / version model
- `tickets/README.md` – dependencies of S8-06..S8-10 adjusted if the decisions change them

## Acceptance criteria
- [ ] every decision above is DECIDED (with the owner's answer) or explicitly ASSUMED with a reason
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Ask the owner for the org and the plugin ID; do not guess them.

## Completion note
- Date: 2026-12-03
- Summary: owner decisions recorded in `docs/adr/0022-v02-tooling-scope-and-identifiers.md` and `docs/spec/00-decisions.md`:
  - T1 amended (v0.2 tooling in scope);
  - T6 changed to Woodpecker CI on the owner's Raspberry Pis (linux/arm64), no GitHub Actions;
  - T8 module path `github.com/caspian/gokotlin`; T9 repo GitHub `caspian/gokotlin`;
  - new rows: T22 Maven group `io.github.caspian`, T23 plugin IDs `io.github.caspian.gokotlin`, T24 lockstep versions.
- Deviations from ticket/spec: none; every decision is DECIDED by the owner (2026-12-03).
- New work: S8-14 (rename the module path everywhere, before any tag). P-05 is retargeted to Woodpecker.
- Verification: docs only.
