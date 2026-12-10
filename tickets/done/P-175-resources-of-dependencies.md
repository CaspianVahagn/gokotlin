# P-175 · `@GoEmbed` resources of a dependency go with its code (GK-039, blocker)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-039"; ADR-0041 (embed), ADR-0045 (dependencies), P-145, P-149 |

## Goal
A library's `@GoEmbed` patterns resolve against the declaring project's `src/main/resources`, and the matched files are copied next to that package's Go in the consumer's `gen/`.

## Scope
- in: resolve `@GoEmbed` patterns against the resources of the project that declares the annotation (path or module dependency, P-145)
- in: copy the matched files below the package directory in the consumer's `gen/` (Go embed rule); the build digest includes them
- in: `gokt export` follows the same rule; until fully covered, a diagnostic names the dependency and its resources directory
- out: a shared compiled-dependency cache (P-183)

## Acceptance criteria
- [x] golden or e2e: a library with `@GoEmbed("migrations")` used by an app via `dependencies: - path:`; the app builds and reads the embedded files
- [x] the same through `module:` dependencies, or a diagnostic naming the gap
- [x] a dependency without resources and a consumer with its own resources keep working (ADR-0041)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-039. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `Driver.compile` takes `libraryResources` (library name -> its `src/main/resources`); a `@GoEmbed` in a file of a library (`libraryFiles`) is resolved there instead of against the project's resources, and its files are copied below the library package's directory in the consumer's `gen/` (one Go package belongs to one project, so one directory has one resources source). `Embeds.resolve` names the library when a pattern matches nothing (`the dependency path: ../lib has no src/main/resources directory`, `nothing below src/main/resources of the dependency ... matches`); the project's own messages are unchanged. CLI: `Library.resourcesDir`, `ProjectLayout.libraryResources`, passed by `gokt build`/`test` (`Main.kt`) and `gokt export` (`Export.kt`); the build digest's `dependencies` part includes the resource tree of every `path:` library (a `module:` one is its version). Gradle plugin: `dependencySources` includes the `path:` libraries' `src/main/resources`. The launcher has no dependencies and is unaffected. Tests: `DependenciesTest` (path library with FS embed next to an app with its own `migrations`, rebuild on added/removed library resource; module library; library without resources / without a match names the dependency), `ExportTest` (an exported project carries its library's embedded file, `--check`, `go build` of the tree), `GokotlinPluginTest` (a library resource change reruns `goktBuild`), e2e `tests/e2e/library_embed` (app reads the library's migrations and schema and its own same-named directory).
- Deviations from ticket/spec: none; ADR-0045 and ADR-0041 amended ("Amended in P-175"). The "diagnostic until fully covered" fallback was not needed: path, module and export are covered.
- Findings / open questions added to docs/open-questions.md: Q524 (a path library's resources are not an IDE resources root of the consumer).
- Verification: `mise exec -- ./gradlew :cli:test --tests gokotlin.cli.DependenciesTest --tests gokotlin.cli.ExportTest` green; `mise exec -- ./gradlew e2eTest -Pcase=library_embed` PASS (gofmt -l empty, go vet clean on its gen/); `mise exec -- ./gradlew build` green (397 goldens, launcherCheck OK); `mise exec -- ./gradlew e2eTest` 24/24; `mise exec -- ./gradlew :cli:installDist && mise exec -- ./gradlew -p gradle-plugin check --rerun` green (27 TestKit tests, the new P-175 one included).
