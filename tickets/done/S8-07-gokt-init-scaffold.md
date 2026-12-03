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
- [x] `gokt init /tmp/x --local-rt <repo>/rt && cd /tmp/x && ./gradlew goktRun` prints the hello output (CliTest)
- [x] re-running `gokt init` in the same dir fails without `--force`
- [x] generated files are deterministic (same args → byte-identical)
- [ ] manual: the scaffold opens in IntelliJ without red code (completion note) **(pending user verification)**
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Without published artifacts (S8-10) the scaffold depends on a local checkout (`--local-rt`, plugin via `includeBuild`); make that explicit in the output.

## Completion note
- Date: 2026-12-03
- Summary: `gokt init [dir] [--module <path>] [--name <app>] [--force] [--local-rt <checkout>/rt] [--gokt-version vX.Y.Z] [--maven-local]` in `cli/src/main/kotlin/gokotlin/cli/Init.kt`, templates in `cli/src/main/resources/init/templates/`. It writes `go.mod`, `settings.gradle.kts` / `build.gradle.kts` (the gokotlin Gradle plugin of S8-06), `src/main/kotlin/Main.kt` (one `go.strings` import), `.gitignore` (`gen/`, `build/`, `.gradle/`), `.run/goktRun` and `.run/goktDebug` Gradle run configurations, a README and the Gradle wrapper of this repository (jar, properties, `gradlew` executable, `gradlew.bat`; `:cli:syncInitResources` copies them from the root at build time, no second committed copy; the same task writes `gokt-build.properties` with the gokt version). A non-empty directory is refused without `--force`; without `--module` the path is `example.com/<directory name>` and the output says so (Q231). `--local-rt` is the checkout setup (go.mod `replace`, plugin as included build, compiler from the checkout's `installDist`; the output says it is not portable). Without it the scaffold is the published setup of S8-10 (JitPack, `rt vX.Y.Z`, plugin `useModule` fallback, ADR-0028); `--maven-local` adds `mavenLocal()` for the release dry run. Output depends only on the arguments and this build's version.
- Deviations from ticket/spec (+ ADR link): the default (no `--local-rt`) is the published setup although nothing is published yet (S8-10 wrote it; it works in the dry run, not against real JitPack, Q222). `.run/` has `goktDebug` (S8-08 exists). The Gradle plugin is a dependency of the scaffold, the scaffold never copies the plugin. `gokt.yaml` not generated (not wanted, ADR-0022 lists none). Route said drone; done by the scout of the S8-06 chain.
- Findings / open questions added to docs/open-questions.md: Q231 (module path default).
- Verification: `./gradlew :cli:test` / the gate: `InitTest` 5 tests green: scaffold with the exact `go.mod`, second run fails with "not empty ... --force" and changes nothing, `--force` restores byte-identical files, same arguments in another directory are byte-identical, derived module path message, published setup content, bad command lines, and `the scaffold builds and runs with its own Gradle wrapper` (`gokt init --local-rt <repo>/rt` then `./gradlew goktRun` prints `HELLO, GOKOTLIN`). `scripts/release-dry-run.sh` builds the published setup scaffold from mavenLocal and a temp Go proxy.
- Acceptance: criteria 1 to 3 and 5 met (tests above; `docs/ide.md`, `docs/dialect.md`, README quick start updated). **Criterion 4 (manual: the scaffold opens in IntelliJ without red code) is pending user verification:** the steps are those of `docs/ide.md` "Manual verification of the sample in IntelliJ (pending user verification, S8-06)" (they use this scaffold); also check that the shared run configurations `goktRun` / `goktDebug` appear and `goktRun` prints the hello output. Record the result here.
