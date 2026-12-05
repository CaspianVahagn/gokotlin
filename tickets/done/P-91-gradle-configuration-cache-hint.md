# P-91 · Scaffolded projects print Gradle's "Consider enabling configuration cache"

| Field | Value |
|---|---|
| Stage / WP | post-POC (Gradle plugin) |
| Depends on | S8-06 |
| Route | research -> drone |
| Spec | docs/ide.md, ADR-0026 |

## Goal
A `gokt init` project's Gradle build prints no generic Gradle advice, and is as fast as the plugin allows.

## Scope
- in: every `./gradlew goktRun` of a fresh project ends with `Consider enabling configuration cache to speed up this build`. Check whether the plugin's tasks are configuration-cache compatible (`--configuration-cache` on goktBuild/Run/Test/Stubs/Debug/Export); if yes, enable it in the template's `gradle.properties`, if not, fix what blocks it or set `org.gradle.configuration-cache=false` with a comment.
- out: the repository's own build.

## Acceptance criteria
- [ ] fresh project: `./gradlew goktRun` twice, no configuration-cache hint, second run reuses the cache (or a documented reason why not)
- [ ] `./gradlew -p gradle-plugin check` green

## Completion note
- Date: 2026-12-05
- Summary: research: with `--configuration-cache` the first fresh project failed on one problem, `go env GOVERSION` started at configuration time (`project.provider { goVersionOf() }` in `GokotlinPlugin.kt`). It is now a `ValueSource` (`GoVersionSource` in `Tasks.kt`, run at execution time and recorded as an input). The other tasks are compatible. The template `cli/src/main/resources/init/templates/gradle.properties.tmpl` sets `org.gradle.configuration-cache=true` with a comment, registered in both `Init.kt` files.
- Deviations: none (no fallback needed).
- Findings: Q425 (`goEnvironmentValue` reads `System.getenv` in a provider).
- Verification: fresh local-setup project: `./gradlew goktRun` twice without any flag: no "Consider enabling configuration cache" line; run 1 "Configuration cache entry stored", run 2 "Configuration cache entry reused"; output `HELLO, GOKOTLIN`. `./gradlew -p gradle-plugin check --rerun-tasks --continue`: 19 tests pass, 0 failures, 0 `w:` lines.
