# P-19 · Go generics and wider conversions in interop (from P-11)

| Field | Value |
|---|---|
| Stage / WP | S5 (plan), post-POC; split from P-11 on 2026-12-02 |
| Depends on | R-01, P-11 |
| Route | research → scout |
| Spec | docs/open-questions.md Q156 Q157 Q158 Q159 Q160 Q162 Q164; docs/adr/0009 |

## Goal
Generic Go functions and types are callable, conversions cover multiple results and nested shapes, and the binding model handles transitive packages and nilability.

## Scope
- in: Q159 generic Go functions / types (`f[T](...)`, `atomic.Pointer[T]`), Q157 generic interfaces and constraints, `fResult` twins on interfaces; Q160 multi-result and nested conversions; Q156 transitive packages (depth 1); Q158 nilability annotations; Q162 stable `GoError` wrapper per value; Q164 open classes / objects implementing Go interfaces

## Owner decisions (2026-12-03)
- Q156: **bind transitive packages one level deep by default**: the packages named in the exported signatures of the imported packages get full stubs; their own dependencies stay opaque. The rule depends on the imported packages' public API, not on which members the program uses (stable cache). Later `gokt.yaml` knobs (P-03): `bind.transitive: 0` to switch off, `bind.extra: [...]` for deeper packages; P-19 does not wait for P-03.
- Q158: **pointer parameters of Go functions and methods that Kotlin calls are nullable (`T?`)**; this reverses the ADR-0009 §4 rejection "nullable pointer parameters everywhere" for called functions (a non-null argument needs no check; `f(g())` with a `T?` result no longer needs `!!`; a nil Go dereference is a run-time panic converted to a Kotlin exception, P-11). Parameters of interface methods and callbacks that Kotlin implements stay non-null; results and fields unchanged. Overrides that tighten a parameter are optional (P-03), nothing depends on them.

## Acceptance criteria
- [ ] ADR for the generics instantiation and the transitive-binding rule
- [ ] interop / e2e cases per Q (e.g. `atomic.Pointer[T]`, `slices.SortFunc`, `net.Conn` implemented in Kotlin)
- [ ] the Q rows dispositioned; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
