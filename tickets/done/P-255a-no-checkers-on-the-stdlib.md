# P-255a · A build does not check the stdlib

| Field | Value |
|---|---|
| Stage / WP | compiler runtime (owner 2026-12-26: before 0.20.0-alpha) |
| Depends on | P-253 |
| Route | sentinel |
| Spec | tickets/revisit_refine/P-255-less-frontend-input.md, ADR-0001 |

## Goal
The FIR checkers do not run over the stdlib in a build.

## Scope
- in: the common checkers on the stdlib files
- out: stubs (`StubRepair` needs their errors); pruned compile stubs (P-255b, parked in P-255); lowerings of stdlib functions that the program does not use

## Completion note
- Date: 2026-12-26
- Summary: `Session.kt` runs the three steps of `buildResolveAndCheckFirViaLightTree` and gives the checkers every file but the stdlib's; `FrontendOptions.checkStdlib` (used by `:stdlib:checkStdlib`) turns them on.
- Measured (cold `gokt-jvm build` after an edit, with the start-up cache, median of 3 or 4, 0.19.0-alpha / before / after): hello 3.86 / 5.30 / 4.32 s, goktmark 10.31 / 12.00 / 11.26 s, genki 14.80 / 16.36 / 15.68 s. CPU and live heap were not measured.
- Verification: `gen/` of goktmark and genki byte-identical; a type error put into the stdlib fails `checkStdlib` with its line; bridge tests and `checkStdlibExt` pass; full gate of 0.20.0-alpha.
