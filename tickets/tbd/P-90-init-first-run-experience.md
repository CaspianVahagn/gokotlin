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
