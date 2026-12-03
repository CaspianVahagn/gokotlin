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
- [x] `tests/golden/go_iface_writer/go_iface_writer.kt` and `tests/golden/args/args.kt` open without red code, next to each other (Gradle probe: done, 0 errors; IntelliJ editor: verified by the owner 2026-12-03, no red code)
- [x] `goldenTest` and the S0-06 case naming unchanged for users (`-Pcase=<name>`)
- [x] `docs/ide.md` updated; ADR-0010 amended

## Progress note (2026-12-02) -- ticket stays in tbd/: the IntelliJ GUI check is pending user verification
- Option (a): every case is a directory (`git mv tests/golden/<case>.* tests/golden/<case>/`, 424 renames incl. `tests/debug`, `break.dlv*` next to `fib.kt`); one Gradle module `:ide-golden-<case>` / `:ide-debug-<case>` per case (`settings.gradle.kts`), shared stubs per kind (`ideStubsGolden`, `ideStubsDebug`); runner: `Driver.compile(root = case.dir)` so diagnostics and `//line` stay `<case>.kt` and no expected file changed. Option (b) rejected, reasons in ADR-0010 (amendment).
- Evidence: `-PideProbe :ide-golden-go_iface_writer:compileKotlin :ide-golden-args:compileKotlin` -> 0 `e: file:` lines; an injected type error in `args.kt` is reported at its line; all 143 case modules probed: only the two negative cases (`go_iface_missing`, `sealed_missing`) report errors, as their `.err` files expect; `-XXLanguage:+FullValueClasses` added so that `value_class*` cases are clean.
- Cost: `./gradlew help --no-configuration-cache` (warm daemon) before: configuring 0.065 s / total 0.5 s with 14 IDE modules; after: 0.42-0.48 s / about 1.0 s with 157 (first run after the settings change 1.4 s / 2.3 s). Gradle sync in the IDE not measurable here (Q176).
- Left for the user: the manual steps of docs/ide.md "Manual verification of the golden / debug modules"; then add the Completion note, `git mv` to tickets/done/ and tick `[x]` in tickets/README.md.

## Completion note
- Date:
- Summary:
- Deviations:
- Findings:
- Verification:

## Completion note
- Date: 2026-12-03
- Summary: option (a) of the progress note (2026-12-02): every golden / debug case is a directory with its own Gradle IDE module (`:ide-golden-<case>`, `:ide-debug-<case>`), shared stubs per kind; runner reads `case.dir`, `-Pcase=<name>` unchanged. ADR-0010 amended, docs/ide.md updated.
- Deviations from ticket/spec: none (option (b) rejected, ADR-0010 amendment).
- Findings: Q176 (sync time not measurable headless); Gradle configuration about 1.0 s with 157 IDE modules.
- Verification: Gradle probe 0 errors on all case modules except the two negative cases; IntelliJ GUI check by the owner on 2026-12-03: no red code.
