# P-205 · Project layout checks and `@GoBlankImport` read from the parsed sources, not from regexes over source lines

| Field | Value |
|---|---|
| Stage / WP | hardening (owner principle "tree, not text", 2026-12-11; found in P-200) |
| Depends on | P-200 |
| Route | major |
| Spec | ADR-0001 (compiler internals only in `frontend-bridge`); P-200's `frontend/SourceNames.kt` (LightTree parse without resolution) as the pattern |

## Goal
The remaining source-text scans that decide something about a program read the parsed file (LightTree in `frontend-bridge`), so every formatting the frontend accepts behaves the same.

## Background
After P-200 the binder reads the `go.*` / `gokotlin.*` names from the tree. Still regexes over the source text (2026-12-11):
- `cli/.../ProjectLayout.kt` `PACKAGE` (`^package\s+([\w.`]+)`: the Kotlin package of a file, keeps backticks, misses a package after a file annotation on the same line or a comment between), `MAIN` (`^fun\s+main\s*\(`: misses `public fun main(`, `suspend fun main(`, an indented one; counts one in a block comment) and `QUALIFIED_GO` (`Dependencies.boundaryProblems`: an `import go.<library module>` of a dependency, counted in comments and strings too, with the line computed from the match).
- `compiler/driver/.../GoBindings.kt` `BLANK_IMPORT` (`^\s*@file:GoBlankImport\(\s*"([^"]*)"\s*\)`: misses the annotation with a named argument, a raw string, several on one line, `@file:[GoBlankImport(...)]`).

## Scope
- in: read these from a parse of the file in the bridge (extend `SourceNames` or a sibling: package directive, top-level `fun main`, `@file:` annotations with a string-literal argument and their positions for the messages).
- out: the binder (P-200, done).

## Acceptance criteria
- [x] no regex over Kotlin source text left in `ProjectLayout` / `Dependencies.boundaryProblems` / `GoBindings.blankImportProblems`; their existing tests kept
- [x] tests for the formats above (comment, `;`, backticks, modifiers on `main`, a named annotation argument)
- [x] ADR-0001 lists any new parser API used
- [x] Definition of Done (CLAUDE.md)

## Completion note
- Date: 2026-12-11
- Summary: `frontend/SourceNames.kt` (P-200) also reads the package directive, a top-level `fun main(...)` (a `FUN` child of the file named `main`, no receiver, no type parameters; any modifiers and parameters), the `@file:` annotations (also `@file:[...]`) with their type as written and their string-literal arguments (plain and raw, escapes decoded), and the 1-based position of every name (an import at its directive, a qualified name at its `go`). New `compiler/driver/.../SourceFacts.kt` hands package, `fun main` and the `go.*` names to the CLI in plain types (the CLI does not see the bridge). `ProjectLayout.load` parses each file once (`PACKAGE`, `MAIN`, `QUALIFIED_GO` removed); `Dependencies.boundaryProblems` takes the facts instead of the text and two regexes; `GoBindings.blankImportProblems` reads the annotations (`BLANK_IMPORT` removed): the type `GoBlankImport`, `gokotlin.GoBlankImport` or the alias of `import gokotlin.GoBlankImport as X`, the `path =` or first positional argument. `Pipeline.parserReady` creates the IntelliJ application alone for the parser (the analysis reuses it). `Session.kt`'s stale KDoc ("All FIR/CLI/IntelliJ types stay in this file") now says what the file holds and where the other bridge files read the tree.
- Behaviour: identical on every form the regexes read (comparison of the old regexes and the parse over all 591 `.kt` below `tests/` and a genki copy, throwaway, deleted: package names and `@GoBlankImport` paths identical everywhere; `fun main` differs only in the goldens `suspend_main` and `main_args_suspend`, whose `suspend fun main` the regex missed; goldens do not use the layout). New: `suspend` / `public` / annotated / indented `fun main`, a package directive after a file annotation or a header comment that mentions `package`, `go.*` names over several lines; not counted any more: `fun main` / `package` / `go.<module>` in comments, KDoc and strings. Messages: the boundary error of an import directive and the `@GoBlankImport` error are unchanged for the usual formatting (an import at column 1, an annotation at column 1); the position is now the directive's / annotation's (an indented annotation was reported at column 1). A qualified `go.<module>...` name in the code, which the regex reported as `'import go.<name>' is a Go import of ...` at column 1, is now `'go.<name>' names a Go package of <module>, which is a gokotlin dependency (<lib>): use its Kotlin API (import its Kotlin packages), a Go name would be a second copy of its types` at the `go`.
- Timing (genki copy, 49 files, no dependencies): `ProjectLayout.load` 462 ms in a fresh JVM (688 ms with the project environment, before `parserReady`), 65-71 ms warm; the IntelliJ application alone is about 220 ms (the project environment another 130 ms). Q552.
- Deviations from ticket/spec (+ ADR link): ADR-0001 amended (P-205 section, `SourceNames` row extended, `parserReady` row); ADR-0013 #1 and ADR-0045 #5 got one sentence each. `gokt add`'s `mainFile` (mirrored by the native launcher, launcherCheck parity) and the Gradle plugin's `programFile` keep their text check (no JVM parser there): Q553.
- Findings / open questions added to docs/open-questions.md: Q552 (layout parse cost on the no-op path), Q553 (the three `fun main` detectors outside the CLI's layout).
- Verification: `./gradlew :compiler:frontend-bridge:test` (6 classes, `SourceNamesTest` 10 tests) green; `./gradlew :compiler:driver:test --tests '*BlankImportProblems*' --tests '*GoImportScan*' --tests '*GoCallsTest*' --tests '*StdlibExtCheck*' --tests '*BindingCache*' --tests '*BindClosureKeys*'` green (`BlankImportProblemsTest` new, 2 tests); `./gradlew :cli:test --tests '*CliTest*' --tests '*ProgramNameTest*' --tests '*DependenciesTest*' --tests '*WorkspaceBindCacheTest*'` green (41 + 3 + 33 + 3, two new P-205 tests); `goldenTest -Pcase=` go_import_formatting, blank_import, go_package_import_formatting, go_import_unbound_formatting, chan_named_import_formatting, go_transitive: PASS; `e2eTest -Pcase=` bubbletea_showcase, library_dependency, library_dependency_tests, gin_sqlite: PASS. Full gate not run (owner rule).
