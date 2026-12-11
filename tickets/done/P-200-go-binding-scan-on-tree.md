# P-200 · Go binding and extension discovery from the parsed import directives, not from regexes over source lines

| Field | Value |
|---|---|
| Stage / WP | hardening (owner principle "tree, not text", 2026-12-11; found in P-199) |
| Depends on | P-199 |
| Route | major |
| Spec | ADR-0001 (compiler internals only in `frontend-bridge`); P-199's `ImportDiagnostics.kt` reads the same import forms from FIR |

## Goal
The Go packages a program binds and the `gokotlin.*` extensions it uses are read from the parsed import directives and qualified names (LightTree / FIR in `frontend-bridge`), so every import form the frontend accepts binds its package.

## Background
`GoBindings.importedPackages` (`compiler/driver/.../GoBindings.kt`) finds the Go packages of a source with `IMPORT = ^import\s+go\.([\w.`]+?)(?:\.\*)?(?:\s+as\s+[\w`]+)?\s*$` and, on the lines that do not start with `import `, `QUALIFIED`. Found in P-199 (golden `go_package_import_formatting` had to name its packages qualified in the body to get them bound):
- `import go.fmt.println // print` and `import go.fmt.println;` bind nothing (the regex wants the end of the line), so the import is unresolved;
- `import go.crypto.`md5`.sum` keeps the backticks in the segment (`crypto/`md5``), which is no package;
- `import go.compress\n    .gzip.newReader` (one directive over two lines) binds nothing.
`ExtSources.usedBy` selects the extensions with `(?<![\w.`])gokotlin\.<name>(?![\w`])` over the whole text (comments and strings count; a directive over two lines does not).

## Scope
- in: read the `go.*` import directives (path, `.*`, alias) and the qualified `go.` names from a parse of the sources (the scan runs before the analysis, which needs the stubs: a LightTree parse without resolution is enough), in the bridge; same for the `gokotlin.<extension>` names.
- in: goldens for the forms above that build and run (a trailing comment, `;`, backticks, a directive over several lines).
- out: Q384 (a `go.x` name in a string binds its package) unless it falls out.

## Acceptance criteria
- [x] no regex over source lines left for binding discovery and extension selection; `GoImportScanTest` cases (in `GoCallsTest.kt`) kept
- [x] goldens for the import forms above build and run
- [x] ADR-0001 lists any new parser API used
- [x] Definition of Done (CLAUDE.md)

## Completion note
- Date: 2026-12-11
- Summary: new `compiler/frontend-bridge/.../frontend/SourceNames.kt` parses a source with `KotlinLightParser.buildLightTree` (the parser of `LightTree2Fir`, no FIR session, no resolution) and walks the light tree without recursion: the path of each import directive (names with backticks removed, without `.*` and alias, as `convertImportDirective` collects it), the selectors of each outermost qualified expression on a receiver-less `go` / `gokotlin` (up to the first call with its callee, or any other selector: the regex's cut), and the names of each outermost user type (up to a name with type arguments). `GoBindings.request` / `importedPackages` resolve those (`IMPORT`, `QUALIFIED` removed) and parse each text once per `GoBindings` (the build asks for the request up to five times); `ExtSources.usedBy(SourceNames)` selects the extensions by the second name of a `gokotlin.*` name (the regex over the whole text removed). `Pipeline.environmentReady` is `internal` (the parser needs the IntelliJ application). Golden `go_package_import_formatting` now binds through its imports (the qualified workaround line removed; `.err` unchanged); new golden `go_import_formatting` (trailing line and block comment, `;`, backticked names, a directive over two lines, an indented one, two on one line, aliases, a qualified name over three lines) builds and runs.
- Bound set before/after (throwaway comparison of the old regexes and the parse over all 590 `.kt` below `tests/` plus a `/tmp` copy of genki, resolved against `go list std`, per case/project; deleted afterwards): identical for every e2e, interop and debug project and every golden except names that only a comment matched: `ctx_http` (`context`, bound transitively by `net/http` anyway), `embed_errors` (`embed`), `go_package_import_qualifier` (`crypto`, from a comment's `` `go.crypto.sha256` `` with its backtick), `destructuring_unresolved_extension` (extension `concurrent` from a comment), `ext_moved_names` (`context` from a comment, bound by the `concurrent` extension header anyway), genki (`crypto`, from a comment in `StageScope.kt`); plus `go_package_import_formatting` (now `crypto/md5`, `crypto/sha256`, `crypto/sha512` instead of `crypto`) and the unbound names of `go_import_unbound_formatting` (now read, still unbound). Every one of these goldens passes unchanged.
- Scan timing (warm JVM, after the IntelliJ application, which costs ~410 ms once and which the analysis creates anyway): genki 53 files / 222 kB: parse 100-105 ms (258 ms on the first round), the old regexes 27-98 ms per request; `bubbletea_showcase` 7 files: 8 ms vs 3 ms. A build parsed nothing twice: the old code ran the regexes up to five times per build. `gokt stubs` (IDE sync, no analysis) now creates the IntelliJ application (~0.4 s).
- Deviations from ticket/spec (+ ADR link): ADR-0001 amended (P-200 section + `SourceNames` row); ADR-0009 (binding scan) and ADR-0038 (#2) got one sentence. Q384 falls out (a `go.x` name in a comment, KDoc or string binds nothing) and is resolved. A `package go.x` directive is not read (the regex counted it).
- Findings / open questions added to docs/open-questions.md: Q384 resolved. New ticket P-205 (the remaining regexes over source text: `ProjectLayout` `PACKAGE` / `MAIN` / `QUALIFIED_GO`, `GoBindings.BLANK_IMPORT`).
- Verification: `./gradlew :compiler:frontend-bridge:test` (all 6 classes, `SourceNamesTest` 6 tests) green; `./gradlew :compiler:driver:test --tests '*GoImportScan*' --tests '*GoCallsTest*' --tests '*StdlibExtCheck*' --tests '*BindingCache*' --tests '*BindClosureKeys*'` green (`GoImportScanTest` 3 tests, the P-60 case kept); `goldenTest -Pcase=` each of go_import_formatting (new, `-PupdateGolden` for its `.go`), go_package_import_formatting, go_import_unbound_formatting, chan_named_import_formatting, go_transitive, ctx_http, destructuring_unresolved_extension, embed_errors, ext_moved_names, go_package_import_qualifier, go_nil_slice, import_alias_go, go_import_unbound, go_iface_object, go_func_values, go_arrays, concurrent_select, go_struct_embedding, go_generics_mixed: all PASS; `e2eTest -Pcase=bubbletea_showcase` PASS. Full gate not run (owner rule: the sentinel runs it).
