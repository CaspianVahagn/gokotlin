# S8-04 · IDE: analyse golden and debug cases one by one

| Field | Value |
|---|---|
| Stage / WP | S8.4 (plan) |
| Depends on | S8-03 |
| Route | research, then scout |
| Spec | docs/adr/0010-ide-analysis-model.md; docs/ide.md |

## Goal
A file of `tests/golden` / `tests/debug` highlights without red code in IntelliJ (S8-03 acceptance criterion that the Gradle-model route could not meet).

## Problem
All 140 golden cases are in the default package and one IDE module (`:ide-golden`): `main` and the helper classes clash across files (`Redeclaration`, `Conflicting overloads`; 895 errors in the probe). A Gradle source directory cannot select single files for the IDE.

## Scope
- in: choose and implement one: (a) a module per case with its own directory (move the cases to `tests/golden/<case>/<case>.kt`, runner adapted); (b) a generated per-case module whose content root holds the case; (c) an IntelliJ plugin / Kotlin LSP project model with per-file modules.
- out: changing the dialect, the golden file content.

## Acceptance criteria
- [ ] `tests/golden/go_iface_writer.kt` and `tests/golden/args.kt` open without red code, next to each other
- [ ] `goldenTest` and the S0-06 case naming unchanged for users (`-Pcase=<name>`)
- [ ] `docs/ide.md` updated; ADR-0010 amended

## Completion note
- Date:
- Summary:
- Deviations:
- Findings:
- Verification:
