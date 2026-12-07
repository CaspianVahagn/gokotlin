# P-117 · Embedded resource files: `src/main/resources/` and `//go:embed`, replacing the launcher's base64 `Resources.kt`

| Field | Value |
|---|---|
| Stage / WP | post-POC (owner request 2026-12-07: "resource files must be embeddable"; the generated base64 table looks like obfuscated code) |
| Depends on | P-102c (owner 2026-12-07: after the initial stable CLI is committed) |
| Route | scout |
| Spec | Go `embed` package; ADR-0033 (launcher), ADR-0026 (Gradle plugin source sets); new ADR-0041 |

## Goal
A gokotlin program ships files inside its binary the way a Go program does, through `//go:embed`, and the launcher's `gokt init` files are plain files in `launcher/src/main/resources/` instead of a 100 KB Kotlin file of base64 chunks.

## Scope
- in:
  - **dialect feature (ADR-0041, `docs/dialect.md`):** recommended shape, to be confirmed in the ADR:
    - annotation `@GoEmbed("pattern", ...)` on a top-level `val` of type `String`, `ByteArray` or `go.embed.FS` emits exactly Go's `//go:embed pattern` directive on a package-level `var` (the direct Go mapping; `@GoIntrinsic`-style, D-rules respected)
    - patterns resolve against the source set's resources directory `src/main/resources/` (Kotlin / Gradle convention); the driver copies the matched files next to the generated Go file of that package (a `gen/.../` subdirectory, deterministic), so `go build` and `go install` of the generated module embed them
    - diagnostics with `.kt:line:col` for: a pattern matching nothing, a pattern escaping the resources dir (`..`), a wrong declaration kind (`var`, local, non-top-level, other type)
    - a small stdlib helper for reading an `FS` from Kotlin (`readText(path)`, `readBytes(path)`, `walk`/`list`) if the raw `go.embed.FS` / `io/fs` stubs are not pleasant
  - incremental build: resource files are part of the build digest (`build/gokt/last-build`), so changing a resource rebuilds
  - Gradle plugin: `src/main/resources` is an input of `goktBuild` (up to date checks, configuration cache) and a resource root for the IDE
  - golden / e2e: a case with a text file, a binary file and a directory (`FS`), plus a diagnostics case
  - docs: `docs/dialect.md`, docs site `guide/` page section "Embedding files", `reference/agents.md` one line; republished
- out: resources from dependencies / other modules; Java-style `ClassLoader.getResource` emulation; **the launcher migration (`Resources.kt` → `@GoEmbed`) is P-118** (owner: the launcher is fixed in one follow-up after all gap tickets)

## Acceptance criteria
- [x] ADR-0041 written (annotation vs. convention, path resolution, where the files go in `gen/`)
- [x] golden or e2e: `@GoEmbed` of a `String`, a `ByteArray` and an `FS` builds and prints the embedded content; diagnostics case green
- [x] an e2e project built with `go install`-style module packaging (or `releaseDryRun`-like check) still contains the embedded files
- [x] changing a resource file makes `gokt build` and `goktBuild` rebuild
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Go restricts `//go:embed` to files in the package directory or below, no `..`, no symlinks, and hidden files only with `all:`; the copy into `gen/` is what makes this work.
- `gradle-wrapper.jar` becomes a committed binary under `launcher/src/main/resources/` and `gokt/`; acceptable (it already is in the repository root).
- Today: `scripts/launcher-gen.go` writes `Resources.kt` (lines ~74-108), `launcher/src/main/kotlin/Init.kt:31` reads `initResourceTable`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-07
- Summary: `@GoEmbed("pattern", ...)` on a top-level `val` of `String`, `ByteArray` or `go.embed.FS` with the placeholder initializer `embedded()` (`stdlib/src/gokotlin/GoEmbed.kt`) is `//go:embed` on a package variable (`IrToGo.embedVariable`; `VarDecl.directives` in goast; a `ByteArray` is `[]byte` + `rt.Int8s`, an `FS` is a value + `&`, `import _ "embed"` for String/ByteArray). The driver (`Embeds.kt`, `Driver.compile(resources = ...)`) resolves the patterns with Go's rules against `src/main/resources/` and copies the matched files into the Go package directory (also for `gokt export`); diagnostics with `.kt:line:col`. `src/main/resources` is part of the build digest (format 4) and an input of the Gradle tasks (plus IDE resources root). ADR-0041, `docs/dialect.md`, docs site page `interop/embedding-files`, `reference/agents.md`, decisions pages, republished.
- Deviations from ticket/spec (+ ADR link): the docs page is in `interop/` (next to Struct tags) instead of `guide/`; the initializer must be `embedded()` (ADR-0041 section 2); a matched `.go` file and a multi-file `String`/`ByteArray` are errors (ADR-0041 section 5); no stdlib `FS` helper (section 8). Golden cases may hold a `resources/` directory (`GoldenRunner`).
- Findings / open questions added to docs/open-questions.md: Q469 (raw `FS` API: `List<Byte>`, no `String(bytes)`).
- Verification: `./gradlew :cli:installDist`; `goldenTest -Pcase=embed_files|embed_errors|embed_pattern_errors` PASS; `e2eTest -Pcase=embedded_resources` PASS (all 12 e2e PASS); `-p gradle-plugin check` BUILD SUCCESSFUL (new TestKit test for resource changes); `./gradlew check` BUILD SUCCESSFUL (320 golden/debug PASS, new unit tests EmbedsTest, CliTest and ExportTest cases).
