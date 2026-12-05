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
