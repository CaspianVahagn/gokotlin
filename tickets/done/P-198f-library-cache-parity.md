# P-198f · Library cache parity: `@file:GoBuild`, `@GoEmbed`/resources, `internal`, `module:` libraries

| Field | Value |
|---|---|
| Stage / WP | P-198 (ADR-0045 B') |
| Depends on | P-198e |
| Route | major |
| Spec | ADR-0045 amendment "Amended for P-198 (2026-12-14)"; docs/research/2026-12-p198-header-spike.md (rough size, parity); ADR-0045 rules 5, P-175 |

## Goal
Everything a library could do under A works the same through the header and the cache.

## Scope
- in: `@file:GoBuild` selection (P-126) on header files and copied Go; `@GoEmbed` and library resources (P-175) copied with the Go; the "internal of a dependency" error with `.kt:line:col` of the program; `module:` libraries whose sources sit in the read-only module cache; e2e on a genki copy.
- out: —

## Acceptance criteria
- [x] golden / e2e case per item; the internal-use diagnostic text unchanged from A
- [ ] `./gradlew check` and `e2eTest` green
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: pages listed in the completion note)

## Completion note (2026-12-19)

**Summary.** Under the library cache (B') a library can now do everything it could do under A (ADR-0045 "Amended in P-198f").

- **`@file:GoBuild` (Q931).** Each source gets one header file, and that file keeps the source's `@file:GoBuild`. The library is compiled selection by selection, and in each pass the header of a source is written only by the pass that writes its Go (`Driver.writeHeader` with the pass's `emit`). `Driver.compile` reads the constraints of the program's sources and of the header files (`BuildTags.read`), then compiles each selection of program files together with the matching header files, as A did with the library's sources. A demand key may name a declaration of one variant only. In that case `LibraryMode(selection = true)` keeps its problem in `unserved`, and the driver reports only the keys that no pass served. The relocation keeps `//go:build`, with no change needed. The refusal `a library header of a project with @file:GoBuild files is not supported yet (P-198f)` is removed.
- **`@GoEmbed` / resources.** These already worked. New: e2e `library_embed_tests`, where `gokt test` of a program uses the embedded string and directory of `tests/e2e/library_embed/lib`.
- **`internal` of a dependency.** The text is unchanged. `LibraryParityTest` compiles one program under A (`libraryFiles`) and under B' (`LibraryBuild`) and requires the same error lines, at the program's `.kt:line:col`, in the same order. It covers about ten kinds of use, plus an `internal` of one `@GoBuild` variant together with the selection note. A parity gap turned up along the way: a warning in a library `inline` body was printed twice, the second time at the header's path in the cache with the header's line. The frontend now drops non-error diagnostics of library header files (`Session.collect`), and the library's compile still reports the warning at its source. Errors inside a header still name the header: Q965, which only happens on an internal inconsistency.
- **`module:` libraries.** New `DependenciesTest` test. A module library with `@GoBuild` files comes from the read-only Go module cache, and the test builds it with and without `--no-cache`. Results:
  - The snapshot of the module directory (paths, sizes, times) is unchanged.
  - The headers sit in the program's cache, and keep `@file:GoBuild`.
  - `//go:build` is kept in `gen/`.
  - `//line` paths are absolute, which is A's rule.
- **genki e2e.** Run on a fresh copy of P-198e's B' genki, `/tmp/p198f/genki` (the originals were not modified), using this tree's `gokt-jvm` and native `gokt` with `GOKT_SERVE=off`. Results in `app/`:
  - `gokt build`: exit 0, 36 s cold.
  - `gen/` is byte-identical to P-198e's build, apart from the copy directory in absolute `//line` paths.
  - `go vet ./gen/genki/...` (the library) is clean.
  - `go vet ./gen/...` reports 2 `lostcancel` findings in the program's own `Local.kt:224/229`. genki returns before calling `cancelRun()` / `stopAsking()`. A's `Local.go` is byte-identical, so this is not B'.
  - `gokt test`: exit 0, package `gen/cmd/genki` ok.
  - `gokt build --no-cache`: `gen/` is byte-identical to the cached build.
- **`gokt export` (Q934).** Decided: export stays on A. It compiles once per export. Its `--export-check` covers the library's packages too, which library mode does not do. Its tree has no `gen/` in the import paths. Recorded in the ADR and in `docs/dialect.md`; Q934 is closed.

**Deviations.**
- Item 4 asked for an e2e or golden for `module:` libraries. It is a `DependenciesTest` (CLI) test instead: an e2e case would need the library module in the developer's Go module cache, and e2e runs are offline (`GOPROXY=off`). The test uses the local file proxy that the other module tests use.
- Two output differences from A, both documented:
  - `gen/.gokt-marks` lists the `internal` exports of every `@GoBuild` variant of a library. A's file was the last pass's (ADR-0042 #5).
  - A library warning is printed once.
- `GoldenRunner`: for a `.header` + `.packages` case whose headers carry `@file:GoBuild`, the runner skips the one-shot frontend analysis of program plus headers, because excluding variants cannot be analysed together. The program stage then compiles the program against the headers selection by selection (new `Driver.constrainedFiles`).

**Findings.**
- Q965: an error inside a library header names the cache path.
- Q966: an unconstrained file's Go and header come from the first selection, the same as A's limit.
- Q931 and Q934 are closed (`docs/close_questions.md`).

**Docs.** `docs/dialect.md` ("Build constraints": a bullet on libraries; "How a library is built": what works as before), ADR-0045 "Amended in P-198f", CHANGELOG `## Unreleased`. The docs site was not edited, per the brief. Pages to update:
- `interop/build-constraints.mdx`
- `start/libraries.mdx`
- `interop/embedding-files.mdx`
- `reference/agents.mdx`
- `decisions/go-interop.mdx`

**Verification.**
- `goldenTest -Pcase=` passed for header_go_build, library_mode_go_build, library_mode_go_build_unknown, header_library, header_cuts, header_consumer, header_consumer_classes, header_consumer_differences, library_mode_demand, library_mode_demand_unknown, library_mode_empty, go_build_constraint and go_build_constraint_unsupported: 13 passed.
- `e2eTest -Pcase=` passed for library_build_tags, library_embed_tests, library_dependency, library_dependency_tests, library_embed, build_tags and build_tags_binder: 7 passed. `library_build_tags` ran its cgo variant on this machine.
- `:compiler:driver:test :cli:test`: 439 tests, 0 failures, 2 skipped (the benches). This includes `LibraryParityTest` (4 tests), `DependenciesTest` (31 tests) and `LibraryBuildTest`.
- `launcherCheck` and `-p gradle-plugin check` were not run: neither the launcher nor the plugin path changed.
- `./gradlew check` and the full `e2eTest` are the sentinel's gate.
