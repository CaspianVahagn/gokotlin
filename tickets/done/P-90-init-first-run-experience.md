# P-90 · `gokt init`: next-step hint and a sample test

| Field | Value |
|---|---|
| Stage / WP | post-POC (UX) |
| Depends on | S8-07, P-45, P-51 |
| Route | drone |
| Spec | docs/dialect.md (gokt init), cli/src/main/resources/init |

## Goal
A new project tells the user the command that works on their machine and has a test that `gokt test` runs.

## Scope
- in: `gokt init` ends with `gokt: next: cd /tmp/demo && ./gradlew goktRun (needs JDK 25 for Gradle and Go 1.26 on PATH)`, also from the native `gokt` on a Go-only machine, where `./gradlew` fails with "JAVA_HOME is not set". Suggest `gokt run` first and Gradle as the alternative (same text from the JVM CLI and the launcher: `launcherCheck` compares them).
- in: the template has no test, so `gokt test` / `goktTest` of a fresh project prints `[no test files]`. Add `src/test/kotlin/MainTest.kt` with one `kotlin.test` case.
- out: other template content.

## Acceptance criteria
- [ ] init output names `gokt run`; `launcherCheck` (init: same text) green
- [ ] fresh project: `gokt test` and `./gradlew goktTest` run one passing test
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-05
- Summary: `gokt init` ends with `gokt: next: cd <dir> && gokt run   (needs Go 1.26 on PATH; with Gradle instead: ./gradlew goktRun, needs JDK 25)`, the same text in `cli/src/main/kotlin/gokotlin/cli/Init.kt` and `launcher/src/main/kotlin/Init.kt`. New template `cli/src/main/resources/init/templates/MainTest.kt.tmpl` written to `src/test/kotlin/MainTest.kt` (one `kotlin.test` case); the launcher embeds every template of that directory (`scripts/launcher-gen.go`), so `launcher/src/main/kotlin/Resources.kt` and `gokt/` were regenerated. `docs/dialect.md` describes the scaffold.
- Deviations: none. `launcher/src/test/kotlin/InitCleanTest.kt` expects 15 files (was 13).
- Findings: none beyond Q352 (the old hint, already open).
- Verification: fresh local-setup project (`gokt init --local-rt rt`): `gokt test -- -v` prints `--- PASS: TestGreetingIsUpperCase`; `./gradlew goktTest` BUILD SUCCESSFUL; `./gradlew launcherCheck` OK (step 3: init identical to the JVM CLI).
