# P-199 · Import diagnostics from the FIR tree, not from regexes over source lines and messages

| Field | Value |
|---|---|
| Stage / WP | hardening (owner principle "tree, not text", 2026-12-11; found in P-193) |
| Depends on | P-193 |
| Route | major |
| Spec | ADR-0001 (compiler internals only in `frontend-bridge`); P-193's `DestructuringCascade.kt` as the pattern |

## Goal
The import-related diagnostic rewrites in `compiler/driver/.../Driver.kt` read imports, packages and names from the FIR tree (in `frontend-bridge`), not by re-reading the source line of a diagnostic with a regex or by parsing the diagnostic's message text.

## Background
After P-193 removed the brace-counting scan, `Driver.kt` still has (2026-12-11, around lines 48-160):
- `unboundGoPackage` / `unboundGoPackages` (P-60): reads the source line at the diagnostic and matches `^go\.(...)` to name the Go package
- `goPackageImports` (P-165): reads the source line, matches `^\s*import\s+(go(\.[\w`]+)+)\s*$`
- `unresolvedLibraryName` (P-162, P-187): matches the diagnostic **message** `^Unresolved reference '(\w+)'( on receiver of type '([^']+)')?\.$`
- `defaultImportedName` (P-180): reads the source line and matches an `import` directive regex

The source-line regexes break on formatting the frontend accepts (an import split across lines, comments, backticked segments in other places, `;`). The message regexes depend on English diagnostic text that changes between Kotlin versions.

## Scope
- in: move each decision into `frontend-bridge` where the FIR file (`FirImport`s with their `importedFqName`, alias and source ranges) and the diagnostic's factory and parameters (e.g. `UNRESOLVED_REFERENCE`'s reference name, `UNRESOLVED_REFERENCE_WRONG_RECEIVER`'s receiver type) are available; hand structured results to the driver, or rewrite the diagnostic in the bridge, as P-193 does.
- in: keep every existing message and import hint byte-identical: the goldens `go_import_unbound`, `go_package_import_qualifier`, `chan_named_import`, `concurrent_named_imports`, `unresolved_gokotlin_annotation`, `destructuring_unresolved_extension` and the `UnresolvedLibraryNameTest` cases stay green unchanged.
- in: new cases that the regexes get wrong today (an import with a trailing comment, with `;`, with backticked segments, a diagnostic inside a multi-line import if the frontend allows it). Each is a golden with a hand-written `.err`.
- out: Q538 (the receiver-less `withCancel(x)` hint names the wrong import): fix it only if it falls out of having the call's FIR.

## Acceptance criteria
- [x] no regex over Kotlin source lines and no regex over diagnostic messages left in `Driver.kt` (or anywhere in `driver` / `frontend-bridge`) for these rules; `grep` for the old helpers is empty
- [x] existing goldens and unit tests unchanged; new goldens for the formatting cases
- [x] ADR-0001 lists any new FIR / diagnostic API used
- [x] Definition of Done (CLAUDE.md)

## Completion note
- Date: 2026-12-11
- Summary: new `compiler/frontend-bridge/.../frontend/ImportDiagnostics.kt`, called from `Pipeline.collect` after `DestructuringCascade` (not for `<stdlib>/` files), makes every import message and hint the driver made with regexes; `Driver.kt` loses `unboundGoPackage(s)`, `goPackageImports`, `unresolvedLibraryName`, `defaultImportedName` and passes the bridge's diagnostics through. Decisions read the diagnostic's factory and typed parameters (`UNRESOLVED_REFERENCE`: name, operator, receiver `ConeClassLikeType`, shown only when it has no error as `FOR_OPTIONAL_RECEIVER` does; `UNRESOLVED_IMPORT` / `FUNCTION_CALL_EXPECTED`: name; `PACKAGE_CANNOT_BE_IMPORTED`) and the FIR of the file: `FirImport` (`importedFqName`, `aliasName`, `isAllUnder`, segment ranges via `getSourceForImportSegment`), the receiver chain of qualified accesses (`.name` selectors on a receiver-less `go`, a call ends the chain), user type qualifiers (also the `delegatedTypeRef` of an error type), and the receiver-less unresolved accesses / first type qualifiers by name. Diagnostics are matched by `firstRange`. P-60: the trigger is an error with parameter `go` at the `go` of an import / chain / type of two or more names; dropped: other errors at a name of that chain (`NO_VALUE_FOR_PARAMETER 'block'`, `'nosuch' on receiver of type 'Unit'`). P-165: the import containing the error, `go.` and two or more names, not `.*`; dropped: `UNRESOLVED_REFERENCE` of the alias or last name at a receiver-less access or a type's first name. Hints: P-187 extension on the receiver's class name, else P-180 (an `UNRESOLVED_IMPORT` at the last segment of a non-star import of two or more names), else P-148 / P-162. Fail-safe: an exception while reading the tree leaves Kotlin's messages (the parameter-only library hints stay).
- Tests: `ImportDiagnosticsTest` (bridge, 6 tests on real analysis: import forms, chains/types/arguments for P-60, a resolving `go`, P-165 forms incl. alias, `x.sha256` and `sha256.Digest`, P-180 forms, hints incl. operator); `UnresolvedLibraryNameTest` and `GoPackageImportTest` (driver) keep their cases with the same expected messages but compile real sources through `FrontendBridge` (the old helpers no longer exist; the synthetic message shapes "no trailing period" / "a warning with that text" cannot reach a factory-based rule and are replaced by real other errors). New diagnostic goldens with hand-written `.err`: `go_import_unbound_formatting` (trailing comment, `;`, backticks, `import go` + next-line `.nosuchsplit.y`, a type, a chain over three lines), `go_package_import_formatting` (comment, backticks + `;`, alias, two-line import; packages bound by qualified names in the body, see P-200), `chan_named_import_formatting` (comment, backticked `go` + alias + `;`, two-line import).
- Deviations from ticket/spec (+ ADR link): ADR-0001 amended (P-199 section + `ImportDiagnostics` row). Rendered names use Kotlin's `Name.render` (backticks only where Kotlin needs them): `go.`nosuch`.x` is named `go.nosuch.x` where the regex kept the backticks. Behaviour on inputs no golden covered: an error in an argument of an unbound chain (`go.nosuch.f(undefinedArg)`) and other errors later on the same line are kept (the line rule dropped them); an aliased Go package import (`import go.crypto.sha1 as s1`) gets the P-165 message and its uses of `s1` are dropped (the regex required the line to end after the path); `x.sha256` with a receiver is no longer dropped as a P-165 consequence. No message text changed, so `docs/dialect.md` and the docs site are unchanged.
- Findings / open questions added to docs/open-questions.md: Q547 (P-60's message only when no Go package is bound). New ticket P-200 (binding and extension discovery still regex the import lines: `import go.fmt.println // x` binds nothing). Q538 does not fall out (the receiver-less call has no receiver type to choose with) and stays open.
- Verification: `goldenTest -Pcase=` each of go_import_unbound, go_package_import_qualifier, chan_named_import, concurrent_named_imports, unresolved_gokotlin_annotation, destructuring_unresolved_extension, destructuring_unresolved_scopes, destructuring_unresolved_for, collections_hidden_helper, ext_moved_names, function_type_unsupported (every other `.err` with an unresolved reference), go_import_unbound_formatting, go_package_import_formatting, chan_named_import_formatting: PASS (goldens unchanged); `:compiler:frontend-bridge:test` 33/33 PASS; `:compiler:driver:test --tests '*UnresolvedLibraryName*' --tests '*GoPackageImport*'` 10 + 2 PASS. Full gate not run (owner rule for this wave).
