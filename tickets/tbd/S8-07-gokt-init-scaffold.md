# S8-07 · `gokt init`: scaffold a gokotlin project

| Field | Value |
|---|---|
| Stage / WP | S8.1 (plan), v0.2 tooling |
| Depends on | S8-06 |
| Route | drone |
| Spec | gokotlin-implementation-plan.md §S8 (S8.1); docs/spec/07-test-harness-and-cli.md |

## Goal
`gokt init [dir] [--module <go module path>] [--name <app>]` creates a minimal project that builds, runs and opens correctly in IntelliJ.

## Scope
- in: generated files: `go.mod` (module path, `go 1.27`, `require` of the gokotlin `rt` at the gokt version; `replace` to a local rt only with `--local-rt <path>`),
  `settings.gradle.kts` + `build.gradle.kts` applying the gokotlin plugin (S8-06), Gradle wrapper, `src/main/kotlin/Main.kt` (hello world using one
  `go.*` import), `.gitignore` (`gen/`, `build/`, `.gradle/`), `.run/` with run configs (`goktRun`, and `gokt debug` once S8-08 exists), a short README
- in: refuses a non-empty directory unless `--force`; derives the module path from the directory name if `--module` is missing (and says so)
- in: templates are resources of `cli/`, versions filled from the gokt build
- out: interactive prompts; multi-module templates; `gokt.yaml` config (plan S8.1 lists it; decide in S8-05 whether it is still wanted)

## Deliverables
- `cli/src/main/kotlin/gokotlin/cli/Init.kt` (new) + templates in `cli/src/main/resources/init/` (new)
- `CliTest` cases; `docs/ide.md` / README quick start

## Acceptance criteria
- [ ] `gokt init /tmp/x --local-rt <repo>/rt && cd /tmp/x && ./gradlew goktRun` prints the hello output (CliTest)
- [ ] re-running `gokt init` in the same dir fails without `--force`
- [ ] generated files are deterministic (same args → byte-identical)
- [ ] manual: the scaffold opens in IntelliJ without red code (completion note)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Without published artifacts (S8-10) the scaffold depends on a local checkout (`--local-rt`, plugin via `includeBuild`); make that explicit in the output.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
