# P-198e · Library cache: key, demand set, relocating copy, byte-identical `gen/`

| Field | Value |
|---|---|
| Stage / WP | P-198 (ADR-0045 B') |
| Depends on | P-198c, P-198d |
| Route | major |
| Spec | ADR-0045 amendment "Amended for P-198 (2026-12-14)"; docs/research/2026-12-p198-header-spike.md (decision #3, #4, #5); ADR-0045 P-183 amendment (cache location) |

## Goal
The second program that uses an unchanged library skips the library's frontend and backend work and gets a `gen/` byte-identical to an uncached build.

## Scope
- in: entries `libs/<key>/{header/,gen/,manifest}` in the shared `build/gokt/cache` (P-183), written with a rename; key = library sources, resources, `gokt.yaml`, compiler identity, binding closure keys, tags, line policy, demand set; copy into the program's `gen/` with a Go-AST rewrite of the import prefix and `//line` paths; `--no-cache` runs the same path without reading; B' replaces A's library generation (no fallback).
- out: parity items (P-198f).

## Acceptance criteria
- [x] tests: a hit skips the library compile; each key part changed (source, resource, `gokt.yaml`, compiler, binding, tag, line policy, demand set) is a miss
- [x] cached and uncached `gen/` byte-identical (test); two programs of one workspace share one entry
- [x] measured gain on genki `app/` (cold + warm) recorded in the ADR-0045 P-198 amendment
- [ ] `docs/dialect.md` and docs site updated (library build caching)
- [x] Definition of Done (CLAUDE.md) satisfied

## Input from P-198c / P-198d (sentinel, 2026-12-19)
- `CompileResult.demands` exposes the backend type `LibraryDemand`: the cli needs a dependency on `:compiler:backend` (Q911); merge the library's `.gokt-marks` into the program's (Q911, Q916).
- Relocating copy: rewrite import paths in the Go AST (placeholder `gokt-library.invalid`), then re-sort the import block; `//line @gokt-library/...` base; a module path without a dot groups imports differently from A (Q916).
- Check: an `inline` function of a **companion** (header role `func`) referenced from a program (`::Companion.f`) is demanded as `lib.F`, but `LibraryMode` makes Go only for top-level inline functions (`f.parent is IrFile`): untested; add a case to the round trip (`HeaderLibraryRoundTripTest`) and fix if it fails.

## Completion note (2026-12-19)

**Summary.** B' replaces A's library generation for `gokt build` / `run` / `test`, `gokt serve` and the Gradle plugin. `Gokt.compile` (cli) hands the project's libraries (`LibraryInput`: sources, resources, `gokt.yaml`, the stubs they reach, the libraries they list) to `LibraryBuild.compile` (driver), which:
- orders the libraries by their own `dependencies:`;
- reads or makes one cache entry per library (`LibraryCache`: `<cache>/libs/<sha>/{header/, gen/, key.txt, manifest}`, written in `tmp-*` and renamed into place);
- compiles the program against the headers, merging the libraries' `.gokt-marks`;
- iterates the demand to its fixpoint. The first guess is `build/gokt/library-demands`; a library that needs more from a dependency's entry rebuilds that entry; a stale memo falls back to no demand. Library-to-library dependencies are covered.
- copies the library Go into `gen/` with `gokt-relocate`. This is a Go tool (`compiler/driver/src/main/go/relocate`, go/parser + go/format, built into `<cache>/tools/` on first use). It rewrites import paths, the import block grouping and `//line` paths, and refuses a placeholder anywhere else.

The key: format, compiler identity, gofmt fingerprint, line policy, tags, the library's sources, resources and `gokt.yaml`, the stub closure (`StubClosure` over `SourceFacts`, which now also records `gokotlin.<ext>` names: `SourceFactsCache` FORMAT 2), dependency entry keys, and the demand. `--no-cache` of the native `gokt` is now sent in the compile request (`noCache`) and means "compile the libraries without reading the cache". The orchestration sits in the driver, so the CLI needs no backend type (Q911 closed). Q916 is closed by the tool. The companion case of the input list is covered in `HeaderLibraryRoundTripTest` (Q930).

**Deviations.**
- `gokt export` stays on A (Q934).
- A library with `@file:GoBuild` files is refused. This is the P-198b header writer's error, and it regresses against A (Q931, P-198f).
- Library-to-library: a library sees only the libraries it lists, and not their `internal` declarations (Q932: errors now).
- Output of `gen/` differs from A by library mode's nil guards (documented: CHANGELOG, `docs/dialect.md`, ADR).
- Docs site not edited (brief): pages to update are `start/libraries.mdx` (line 137 "compiled with your project", line 144 "Every project that uses a library compiles its Kotlin again"), `start/commands.md` (`--no-cache`, `gokt clean` and the shared cache), `reference/agents.mdx` (dependencies), `decisions/tooling.md` / `decisions/go-interop.mdx` (ADR-0045 B').

**Measured** (ADR-0045 "Amended in P-198e", genki `app/`, A = master 624c620f, paired medians):

| | A − B' hit | A − B' miss |
|---|---|---|
| cold | 2.54 s (17 %) | −4.20 s |
| warm (`gokt serve`) | 1.58 s (21 %) | −3.45 s |

**Findings.** Q930..Q937 added; Q911 and Q916 closed (`docs/close_questions.md`).

**Goldens.** None changed: goldens compile without `LibraryBuild`, and marks merging only applies with library marks.

**Verification.**
- `:compiler:driver:test :cli:test` on the final code: 434 tests, 0 failures, 2 skipped (the benches). Includes `LibraryBuildTest` 7/7, `HeaderLibraryRoundTripTest`, `SourceFactsCacheTest`, `LibraryModeTest`, `LibraryDemandTest`, `NativeDigestTest`, `DependenciesTest`, `ExportTest` and `WorkspaceBindCacheTest`.
- `goldenTest -Pcase=` header_consumer, header_consumer_classes, header_consumer_differences, header_cuts, header_library, library_mode_demand, library_mode_demand_unknown, library_mode_empty: 8 passed.
- `e2eTest -Pcase=` library_dependency, library_dependency_tests, library_embed: passed.
- `launcherCheck`: OK (after `launcherSync`: `gokt/CompileRequest.go`, `NativeBuild.go`, `NativeExport.go`).
- `-p gradle-plugin check`: green (GokotlinPluginTest 36/36, MavenVersionTest, ProgramFileTest).
- `(cd compiler/driver/src/main/go/relocate && GOWORK=off go vet ./... && go test ./...)`: ok; `gofmt -l` empty.
- genki `app/` with B': `go vet ./gen/...` clean.
