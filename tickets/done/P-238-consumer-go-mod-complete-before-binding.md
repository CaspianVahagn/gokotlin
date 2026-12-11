# P-238 · A consumer's first build: `go.mod` / `go.sum` completed for the libraries' Go modules **before** binding (GK-059, GK-080)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | P-179 |
| Route | major |
| Spec | ADR-0045 #5, `cli/.../Dependencies.kt` (`syncGoMod`, `completeGoMod`), `cli/.../Main.kt` `bindStubs` |

## Goal
`gokt build` of a fresh consumer of a gokotlin library (go.mod with only `rt`, no go.sum, empty module cache) succeeds on the first try.

## Scope
- in: `syncGoMod` today only runs `go mod edit -require=m@v` for the libraries' direct requirements (skipping their `// indirect` ones), and `completeGoMod` (P-179) runs only **after** a successful compile. So the binder loads packages from an incomplete graph: `missing go.sum entry ...` (empty cache, GK-080) or packages bound from the wrong versions (cascades like `Unresolved reference 'newStyle'`, `Return type mismatch ... Cmd?`). Fix: when `syncGoMod` changed `go.mod`, or `go.sum` lacks entries, complete the module graph and checksums before binding (e.g. `go mod download` of the added modules + `go list -mod=mod -deps` of the bound packages, or `go get m@v`); also add the library's new direct requirement's `go.sum` entry (GK-059 P5-02 note: robfig/cron). When completion fails (offline), stop with one line: `go.mod and go.sum are incomplete for the dependencies: run go mod tidy` instead of a Kotlin error cascade.
- out: `gokt add`; a GOPROXY-less mode beyond the one-line message.

## Acceptance criteria
- [x] integration test (CLI test with a temp GOMODCACHE or the e2e `library_dependency` case): a consumer with only the `rt` requirement and no `go.sum` builds on the first `gokt build`, with a library that requires a module the consumer has never seen
- [x] the offline case prints one line and no Kotlin diagnostics
- [x] no extra `go` process on a warm build whose go.mod/go.sum are complete (measure: count of go invocations, like P-229)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Verified by reading the code (order of `syncGoMod` → bind → compile → `completeGoMod`); genki's builder container retries and copies go.sum as a workaround (GK-080).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Reproduction: three causes, each reproduced. (1) `syncGoMod` took only a library's direct requirements, so the consumer selected the version of a module below the library's
  imports that the imported module asks for, not the library's `// indirect` pin, and bound another API: offline fixture (`pen` returns an `ink.Style`, the library pins ink v1.1.0
  `// indirect`, which has `Bold`): `Unresolved reference 'bold'` on the first and every later build. (2) `Gokt.build` called `testsBindMore` (P-173, resolves the `go.*` names of
  sources and tests, memoised per build, and caches `go list -m all`) **before** `bindStubs` ran `syncGoMod`: a fresh consumer with a Kotlin test resolved the library's names against
  the old `go.mod` (`Unresolved reference 'style'` in the fixture; a fresh consumer of a genki copy on master: `DockerRunner.kt:6:11: error: Unresolved reference 'github'` and dozens
  more, GK-059's cascade). (3) `BindRunner` sets `GOFLAGS=-mod=mod` only when `GOFLAGS` is unset; genki's builder image has `GOFLAGS=-buildvcs=false`, so the binder's `go list` is
  `-mod=readonly` (GK-080's `missing go.sum entry`; in the fixture `transitive binding skipped` and `Unresolved reference 's'`).
- Summary: `cli/.../Dependencies.kt`: `syncGoMod` takes every `require` line of the libraries, `// indirect` included (Go's own semantics for a required module's `require` list;
  `rt`, other gokotlin libraries and modules the project `replace`s excluded as before); a new module that every library marks `// indirect` is appended as an `// indirect` line,
  new direct ones and raised versions go through **one** `go mod edit -require=... -require=...` (was one process per module); returns `GoModSync(direct, indirect)`. New
  `completeSums`: when `go.mod` was just written or `go.sum` lacks the `go.mod` checksum (required version) or a code checksum (that version or higher) of one of those modules
  (`sumsComplete`, reads the files only), `go mod download <module paths>` (build-list versions; with explicit arguments it writes the code and `go.mod` checksums and those of the
  graph's `go.mod` files); on failure a `ProjectException` of one line. `cli/.../Main.kt`: `Gokt.prepareGoMod` (sync, then checksums; prints
  `gokt: go.mod now requires a@v, ... (needed by the dependencies) and N modules that they require indirectly` after a successful download, `gokt: go.sum now lists the checksums
  of the dependencies' Go modules` when only `go.sum` was filled; on failure only the one line, exit 1). `Gokt.build` calls it before `testsBindMore`, `bindStubs` (export) and
  `gokt stubs` call it before any name resolution. P-179's `completeGoMod` after the compile is unchanged.
- Command choice: `go mod download <modules>` rather than `go list -mod=mod -deps <bound packages>` (the bound packages are known only after the name resolution, whose probes load
  packages themselves) or `go get m@v` (full resolver, may upgrade pinned modules, marks every new module indirect, fetches only root packages' code). Only modules the libraries list
  are downloaded; the cost is on the build that changes `go.mod` or finds `go.sum` incomplete only.
- Measurement (`go` wrapper on `PATH` logging each call, `GOFLAGS=-buildvcs=false`, `GOPROXY=off`, the user's module cache; a copy of genki in `/tmp` with a fresh consumer:
  `go.mod` with only `rt`, no `go.sum`, `dependencies: - path: ..`, one Kotlin test):

  | | cold (fresh consumer) | warm `--no-cache`, complete files (2 runs each) | warm, skipped |
  |---|---|---|---|
  | master | exit 1, Kotlin cascade; 34 go calls, 11 of them `go mod edit` | 19 go calls, 17-18 s | 2 |
  | P-238 | exit 0, 24 s; 33 go calls: 1 `go mod edit`, 1 `go mod download` (11 direct + 40 indirect modules) | 19 go calls, 17 s; the call list is identical to master's | 2 |

  Offline fixture: cold 20 calls (the build now passes), warm `--no-cache` 12 before and after, `go.mod`/`go.sum` byte-identical after the warm build.
- Deviations from ticket/spec (+ ADR link): ADR-0045 amended ("Amended in P-238"): the P-145 rule "direct requirements only" is replaced by the whole `require` list. The failure line
  does not advise `go mod tidy` as the ticket text suggests (before `gen/` exists tidy removes the requirements again); it reads `gokt: go.mod and go.sum are incomplete for the
  dependencies: go mod download failed: <first go error> (and N more errors); build again when the Go proxy can be reached (offline, the modules must be in the Go module cache)`.
  The `go.mod` lines stay written on failure, so the next build only downloads. `docs/dialect.md` (dependencies paragraph) updated. Docs site pages to update (sentinel):
  `start/libraries.mdx` (the `go.mod now requires` bullet, offline behaviour) and `reference/agents.mdx` (dependencies paragraph).
- Findings / open questions added to docs/open-questions.md: Q586 (`BindRunner` / `GoModDownload.run` keep a user `GOFLAGS` without `-mod`, so the binder is `-mod=readonly`
  there; owner decision), Q587 (a library's test-only modules go into the project's `go.mod` and come back after `go mod tidy`).
- Verification (targeted; the sentinel runs the full gate): `./gradlew :cli:test --tests gokotlin.cli.DependenciesTest` 37 PASS, incl. new `P-238 a fresh consumer builds on the
  first try ...` (temp `GOMODCACHE`, file proxy, `GOFLAGS=-buildvcs=false`: first build exit 0, ink v1.1.0 `// indirect`, checksums, `go mod download` before the first `go list`,
  plain `go build` with `-mod=readonly GOPROXY=off` prints `HI!`; warm `--no-cache`: no `go mod` call, files unchanged; without `go.sum`: one download, `go.sum` restored),
  `P-238 offline with an empty module cache ...` (exactly one line, twice, no `gen/`), `P-238 an indirect requirement is direct when one library lists it so ...`,
  `P-238 go sum is complete when ...`, and the adapted `the Go modules that a library requires are added to go mod, once`. Mutation checks: the integration test fails with the
  old order (`Unresolved reference 'style'`), with indirect requirements skipped (`Unresolved reference 'bold'`), and without the download only by its `go mod download` assertion: in the fixture the name-resolution probes (`GoBindings`, `GOFLAGS=-mod=mod` forced) happen to write the checksums the binder needs, so the build itself passes; the download makes that a guarantee before the first `go list` and gives the offline case its one line (the offline test fails without it).
  `./gradlew :cli:test --tests` CliTest (43), ExportTest (8), WorkspaceBindCacheTest (3), BuildFilesTest (10): PASS. `./gradlew :cli:installDist`, then
  `./gradlew e2eTest -Pcase=` library_dependency, library_dependency_tests, library_embed: PASS, `tests/` unchanged. No compiler output change, so no golden case.
