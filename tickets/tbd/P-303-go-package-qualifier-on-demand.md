# P-303 · Go package qualifiers generated on demand only (P-295 cost)

| Field | Value |
|---|---|
| Stage / WP | Genki findings (GK-028 follow-up) |
| Depends on | P-295 |
| Route | major (stub generation + bind request + caches, touches ADR-0051) |
| Spec | docs/spec/06-go-interop.md (P-295 qualifier section), docs/adr/0051-go-package-qualifier.md |

## Goal
A project pays for the `` `package` `` qualifier object of a Go package only when one of its sources imports that package as a qualifier (`import go.crypto.sha256`, `import go.encoding.json as js`).

## Background
P-295 generates the qualifier object and the `go/<path>@qualifier.kt` typealias for every bound package with functions, vars or consts. Measured on a project binding 36 packages (30 get a qualifier), `gokt-jvm build --no-cache`, warm daemon, median of 5: stubs 1.71 MB to 2.54 MB (+49 %), public declarations 7871 to 11782, build 11.47 s to 12.82 s (+1.35 s, about 12 %). Projects that never write a package import pay this too. Owner decision 2026-12-13: generate only on demand (Q-P295-3 of P-295, renumbered on merge).

## Scope
- in: detect qualifier imports (`import go.<path>` whose target is a bound package, with or without alias) from the source scan the launcher/driver already does for binding requests (tree-based per [[tree-not-text]]: the import list, not regex over bodies); pass the set of qualifier packages in the bind/stub request; generate the object + `@qualifier.kt` only for those packages.
- in: the stub cache key and the up-to-date checks (launcher `Readiness`, workspace bind cache, Gradle plugin inputs) include the qualifier set, so adding or removing `import go.crypto.sha256` regenerates exactly what is needed and an unchanged set stays a no-op build.
- in: IDE: after adding a qualifier import, the next `gokt build` / sync makes it resolve; document this in `docs/ide.md` (before that it is "Unresolved reference" in the IDE).
- in: the launcher's own sources (`launcher/`) keep building (`launcherSync`, `launcherCheck`).
- in: re-measure with the P-295 setup: a project without qualifier imports must be back at the pre-P-295 stub size and build time (within noise); one with a single qualifier import pays only for that package.
- out: types through a qualifier (`json.Decoder`, Q-P295-1); qualifier name for `v3`-style paths (Q-P295-2).

## Deliverables
- launcher `StubGen.kt` / bind request model: the qualifier package set
- source scan: qualifier import detection
- cache key / readiness / Gradle plugin input changes
- ADR-0051 amendment P-303 (on-demand generation; the rejected "uniform" alternative now records the measured cost)
- `docs/dialect.md`, `docs/ide.md`, docs site page for the qualifier import

## Acceptance criteria
- [ ] goldens `go_package_qualifier`, `go_package_qualifier_unsupported`, `go_package_import_qualifier`, `go_package_import_formatting` pass unchanged in Go output
- [ ] a stub test: a request without qualifier imports generates no `` `package` `` object and no `@qualifier.kt`; with `import go.crypto.sha256` only `crypto/sha256` gets them
- [ ] a launcher/CLI test: adding the import to a built project regenerates the stub and the build succeeds; removing it again drops the qualifier; an unchanged project is a no-op build
- [ ] measurement table (before P-295 / P-295 uniform / P-303) in the Completion note
- [ ] `launcherCheck`, `:compiler:driver:test`, Gradle plugin check if its inputs changed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Implement on top of the P-295 work (P-295 and P-303 merge into main together, so main never carries the uniform cost).
- Bootstrap trap from P-295: a launcherSync with broken stub output cannot rebuild the launcher; recover with `git checkout -- gokt/` and sync again.
- `Readiness.stubbedPackages` lists `go.x.y@qualifier` entries (harmless, noted in P-295); keep or filter consistently.
