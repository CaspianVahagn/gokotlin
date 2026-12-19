# P-397 · Hint for a library that uses a library it does not list (Q932)

| Field | Value |
|---|---|
| Stage / WP | P-198 follow-up (ADR-0045 B') |
| Depends on | P-198f |
| Route | scout |
| Spec | docs/adr/0045-gokotlin-library-dependency.md "Amended in P-198e" (Library-to-library); CHANGELOG won't-fix Q932 |

## Goal
When a library's compile fails because it uses a library its own `gokt.yaml` does not list, the error names the fix instead of only `unresolved reference`.

## Scope
- in: in `LibraryBuild` (compiler/driver), when a library compile reports an unresolved reference (or unresolved import) that a declaration of another library of the same build provides, add one line: `path: ../top uses path: ../base (base.shout) but does not list it: add "path: ../base" to ../top/gokt.yaml dependencies` (exact wording to settle; name the library as written in the app's `gokt.yaml`, `path:` or `module:`). Match by the header declarations of the other entries (package + name), not by text search over sources.
- out: making it work (Q932 is by design: no implicit dependencies); `internal` use (its error is already clear).

## Deliverables
- `compiler/driver/src/main/kotlin/gokotlin/driver/LibraryBuild.kt`: the hint
- `compiler/driver/src/test/kotlin/gokotlin/driver/LibraryBuildTest.kt`: extend `a library sees only the libraries it lists...` to assert the hint; a case with an unresolved name no library provides gets no hint

## Acceptance criteria
- [ ] unlisted use of an existing library: original diagnostic plus the hint, with the library's `.kt:line:col`
- [ ] typo / name nobody provides: no hint
- [ ] `:compiler:driver:test` green; Definition of Done (CLAUDE.md) satisfied, docs site `start/libraries.mdx` mentions the rule and the hint

## Completion note (2026-12-19)
- Summary: `UnlistedLibraryHint` (driver) adds one line per (library, missing library) on the final failure path of `LibraryBuild.compile` (after the demand/guess retries, so once): `path: ../top uses path: ../base (base.shout) but does not list it: add "path: ../base" to the dependencies of ../top/gokt.yaml` (`its gokt.yaml` for a `module:` library), sorted by library name, after the original diagnostics. Approach: the unresolved name is the quoted name of Kotlin's `Unresolved reference '<name>'` (compiler output); it is matched against the other libraries' Kotlin sources read as LightTrees (new `SourceNames.declared`: public top-level names; `private`/`internal` are skipped so `internal` keeps its own error), by `package.name`, or by the first name of a package (Kotlin reports `import base.shout` as `Unresolved reference 'base'`). Sources, not headers: the failing library's entry for the others may not be built yet (build order), and the sources are what the build has for every library. No regex over source text.
- Deviations: none from the ticket; `frontend-bridge` `SourceNames` gained `declared`.
- Findings added: none.
- Verification: `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `e2eTest -Pcase=library_dependency` (see scout report).
