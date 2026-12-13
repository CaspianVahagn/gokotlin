# P-266 · `gokt doctor` and `bind.nonNull` warnings for healthy projects (GK-097, GK-098)

| Field | Value |
|---|---|
| Stage / WP | genki findings v0.6 / v0.7.0 (2026-12-11, re-checked 2026-12-13) |
| Depends on | — |
| Route | drone |
| Spec | `launcher/src/main/kotlin/Readiness.kt` (doctor checks), `launcher/src/main/kotlin/StubGen.kt` / binding (`bind.nonNull` check); docs/dialect.md (gokt doctor, `gokt.yaml` `bind.nonNull`); genki `docs/gokotlin-findings.md` GK-097, GK-098 |

> Verified 2026-12-13: reproduced on v0.7.0-alpha in a scratch project; cosmetic; Gradle warn on every Gradle-less project, stubs warn on a fresh checkout, nonNull warn with a test-only symbol.

## Goal
A healthy project without Gradle on purpose, and a `bind.nonNull` entry that only the tests need, produce no `warn` lines.

## Scope
- in: GK-097: no `warn gradle no Gradle wrapper` when the project has no `build.gradle.kts` (info `--` at most); no `warn stubs no stubs in build/gokt/bindings` unless an IDE or Gradle setup is present (`.idea/`, `build.gradle.kts`): then info, and the "safe fix available" line only counts warnings that stay. GK-098: a `bind.nonNull` entry naming a package that only test sources import is not reported on a plain `gokt build` (the check uses main + test imports, or says "(only bound with --tests)" as info).
- out: the other doctor checks.

## Acceptance criteria
- [ ] launcher tests (`ReadinessTest` and a binding test): a `gokt.yaml`-only project prints no `warn`; a Gradle project without wrapper still warns; a test-only `bind.nonNull` entry is silent on `build` and applied on `build --tests`; a misspelt entry still warns
- [ ] `launcherSync`, `launcherCheck` green; docs/dialect.md and the docs-site doctor page updated
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note

- **Date:** 2026-12-13
- **Summary:**
  - GK-097, gradle: without a `build.gradle.kts` or `build.gradle` (`hasGradleBuild`), a missing wrapper is `--` "no Gradle wrapper (gokt runs without Gradle)" (`Readiness.kt`, `checkGradle`); with a Gradle build it stays WARN.
  - GK-097, stubs: no stubs and neither a Gradle build nor `.idea/` is `--` "... (only the IDE reads them)" without a Fix, so the "safe fix available" line does not count it; with either it stays WARN + Fix. The stale-stubs line is unchanged (out of the ticket's named line).
  - GK-098, `bind.nonNull`: `compileStubs` (`NativeBind.kt`) passes the Go packages that only the uncompiled tests import (`testOnlyPackages`) to `GoBinder.stubsFor`, which does not print a `bind.nonNull: '...' names no bound Go package (ignored)` warning for a symbol under one of them (`nonNullTestOnly`, `StubGen.kt`; the warnings are cached per set, so the filter is applied when printing). A misspelt symbol still warns. `--tests` builds bind the package, so the symbol is listed there.
- **Deviations:** the stub warning is silenced only for the "no bound Go package" reason (the test-only package cannot be bound by a plain build); the `gokt bind` command path (`bindCommand`) is not changed. The stale-stubs finding keeps its WARN.
- **Findings:** none new that block. Possible follow-up: the stale-stubs WARN in a Gradle-less, IDE-less project is still WARN with a Fix (same reasoning as GK-097); and `gokt bind` (`bindCommand`) of sources does not filter test-only symbols.
- **Docs:** `docs/dialect.md` gets one sentence in the `gokt doctor` paragraph (line ~2034) and one in the `bind.nonNull` paragraph (line ~1836). Docs-site edits (not made here, `../gokotlinDocs`): `src/content/docs/start/commands.md` line 45 (the `gokt doctor` bullet) and `src/content/docs/interop/bindings.mdx` line 81 (the `bind.nonNull` warning sentence), same text as in dialect.md; then `pnpm run publish`.
- **Verification:**
  - `mise exec -- ./gradlew launcherSync` -> pass (BUILD SUCCESSFUL, v0.7.0-alpha written to gokt/).
  - `mise exec -- ./gradlew launcherCheck` -> pass (check-launcher: OK; the new tests are in the generated launcher suite `gokt/gen/cmd/gokt`, `ok`).
  - `mise exec -- cli/build/install/gokt/bin/gokt-jvm test` in `launcher/` -> exit 0, `ok gokt/gen/cmd/gokt`.
  - Manual `gokt doctor` in a scratch `gokt init` project with the Gradle files removed: before (HEAD) `warn gradle`, `warn stubs`, `1 safe fix available`; after `-- gradle no Gradle wrapper (gokt runs without Gradle)` and `-- stubs ... (only the IDE reads them)`, no fix line, `gokt doctor: ok`.
