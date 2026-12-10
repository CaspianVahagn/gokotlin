# P-145 · gokotlin-to-gokotlin library dependency that keeps the Kotlin surface (GK-001)

| Field | Value |
|---|---|
| Stage / WP | post-POC, genki findings review 2026-12-10 |
| Depends on | — |
| Route | scout |
| Spec | [ADR-0045](../../docs/adr/0045-gokotlin-library-dependency.md) (decided), [ADR-0030](../../docs/adr/0030-export-to-go.md), [ADR-0038](../../docs/adr/0038-stdlib-ext-sources.md), `docs/research/2026-12-genki-findings-review.md#gk-001` |

## Goal
A gokotlin project can depend on another gokotlin project and use its Kotlin API (receiver lambdas, default arguments, sealed types, `inline` functions), not only the Go API that `gokt export` produces.

## Scope
- in: an ADR choosing the mechanism; the `gokt.yaml` key; compiling, binding and IDE view of the dependency; `gokt build/run/test`; the Gradle plugin if the key needs it.
- out: publishing/versioning of gokotlin libraries through a registry (new ticket if needed); Go consumers of an exported library (ADR-0030, unchanged).

## Deliverables
- ADR-0045 is decided (source dependency now, header linking later); implement its Decision 1-6 and settle its two open points (library `go.mod` requires, lock file or not)
- `compiler/driver/.../ProjectConfig.kt`: dependency key (e.g. `dependencies:` with a path below or beside the project, or `module@version`)
- `cli/.../ProjectLayout.kt`: dependency sources and their `gen/` package paths
- e2e project with a library project and an app project that uses its DSL

## Acceptance criteria
- [x] the diagnostics of ADR-0045 §5 have golden/CLI tests: `internal` of a dependency, package collision, Go import of a gokotlin dependency, `fun main` in a library, `path:` in a fetched library
- [x] a `module:` dependency is fetched with `go mod download` and versions resolve with MVS (test with a local Go proxy, as `releaseDryRun` does)
- [x] an app project calls a library's receiver-lambda DSL with default arguments and an exhaustive `when` over the library's sealed type; `gokt build`, `gokt run`, `gokt test` work
- [x] the library's `inline` functions inline in the app
- [x] incremental build: a change in the library rebuilds the app
- [x] `docs/dialect.md` (project layout) and the docs site project-layout page describe the dependency
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Today `gokt export` + `go.mod` gives the consumer only the bound Go API: no defaults, no receiver lambdas, no sealed `when`, and `inline` functions emit no Go so they vanish.
- `source` in `gokt.yaml` is one directory below the project (`ProjectConfig.checkSource` rejects `..`), so a shared directory cannot be named. Interim workaround for genki: symlink or vendor the shared package under `src/main/kotlin` (check that the layout walk and the build digest follow symlinks).
- Option 1 (compile library sources with the app) is the POC-sized step and resembles how stdlib ext sources are added (ADR-0038). Option 2 (shipped metadata, like the pre-analysed stdlib of ADR-0032) scales better but needs inline bodies in the metadata.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `dependencies:` in `gokt.yaml` (entries `path: <dir>` or `module: <go module>@<version>`, `ProjectConfig.Dependency`; the YAML subset now reads `- key: value` list items). `cli/.../Dependencies.kt` resolves the graph: `path:` libraries read from disk, `module:` ones fetched with `go mod download -json` (`GoModDownload`, runs in the project directory with the request's environment), the `module:` entries of the libraries followed, minimal version selection (highest version of each module over every version read), a `path:` entry stands in for the module of the same path. `ProjectLayout.load` adds the libraries' sources (last in `sources`; `appSources`, `librarySources`, `libraryOf`), their Kotlin packages are targets like the project's own (`genki.dsl` is `gen/genki/dsl`), and reports the source-only rule violations (package in two places, `fun main` in a library, `import go.<dependency module>`, `path:` in a library). `Driver.compile(libraryFiles = ...)` runs `LibraryBoundary` (compiler/backend, IR before any lowering) which reports a use of an `internal` declaration of a library in a project file at `.kt:line:col`. `Dependencies.syncGoMod` writes the libraries' direct Go requirements into the project's `go.mod` (`go mod edit -require`) before binding; `build/gokt/dependencies.txt` lists the library source directories for the IDE. `BuildDigest` (format 5) has a `dependencies` part (sources of `path:` libraries, resolved names/versions of modules). Gradle plugin: `path:` libraries are task inputs (`dependencySources`) and, with `dependencies.txt`, read-only source roots of the IDE model. `kotlin.PublishedApi` added to the stdlib (the frontend rejected an internal declaration used by a public inline function without it). e2e: `tests/e2e/library_dependency` (DSL with default args, sealed `when`, inline function with `@PublishedApi internal`; `expected.out`) and `library_dependency_tests` (`gokt test`, the library's own tests are not compiled). Docs: dialect.md, export.md, ide.md, the docs site (start/project-layout, reference/agents, decisions/tooling + index; `documentation-static/` republished).
- Settled in ADR-0045 (amendment): `go.mod` handling = `require` lines via `go mod edit -require` (not `go get`), no lock file (versions from `gokt.yaml` + MVS, integrity from go.sum / the checksum database), `path:` is also an error inside a `path:` library.
- Deviations from ticket/spec (+ ADR link): `path:` inside a `path:` library is an error as well (ADR-0045 only names fetched ones; "only honoured in the root project"); recorded in the ADR amendment. `@PublishedApi` had to be added to the stdlib (not in the ticket).
- Findings / open questions added to docs/open-questions.md: Q494 (a library's resources, `bind.extra`, `build.tags`, absolute `//line` of module libraries), Q495 (`internal` check does not look at type arguments).
- Verification: `./gradlew e2eTest` (23 passed incl. library_dependency, library_dependency_tests), `interopTest` 9 passed, `goldenTest` 379 passed / 1 failed (`with_index_map`, from the parallel P-150 work, not this ticket), `:cli:test --tests DependenciesTest,CliTest,ExportTest,InitTest,ProgramNameTest` and `:compiler:driver:test --tests ProjectConfigTest` green, `-p gradle-plugin check` (see the scout report), `launcherCheck` failed with a stale `gokt/` from the parallel MutableLists / P-150 change (not this ticket). Several full runs were disturbed by the parallel scout rebuilding the same `build/` directories (NoClassDefFoundError, missing `test-results/binary`).
