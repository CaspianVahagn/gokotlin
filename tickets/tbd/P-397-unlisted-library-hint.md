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
