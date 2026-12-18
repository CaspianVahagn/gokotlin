# 0028 · Publishing through JitPack: artifacts, versions, dry run

## Status

Accepted (dry run complete; the first JitPack build of a tag is an owner step, see Q222)

## Date

2026-12-03

## Context

S8-10 realises the ADR-0022 JitPack amendment: JVM artifacts from the git tag, Go modules by subdirectory tags, plugin ID unchanged. The agent that implemented it may not push, tag or call JitPack, so the design is checked by a local dry run and the JitPack-specific parts are recorded as owner steps.

## Decision

| Topic | Decision |
|---|---|
| Artifacts | `com.github.CaspianVahagn.gokotlin:` `compiler-goast`, `compiler-frontend-bridge`, `compiler-backend`, `compiler-driver`, `cli`, `gradle-plugin`, version = the tag `vX.Y.Z`. The group is set explicitly in every publication (the local project group `io.github.caspianvahagn` of ADR-0022 is not used for publishing). No `stdlib` artifact: its sources are a resource of `compiler-frontend-bridge` (ADR-0001, ADR-0026). The plugin build `gradle-plugin/` has its own `maven-publish` config; its marker artifact is `io.github.caspianvahagn.gokotlin:io.github.caspianvahagn.gokotlin.gradle.plugin`. |
| One command | `./gradlew publishToMavenLocal -x test` at the root publishes all of it: the root task also depends on `gradle.includedBuild("gradle-plugin")`'s task. This is the whole `jitpack.yml` build. |
| Version source | env `VERSION` (JitPack sets the tag) > `-Pgokt.version` > `gokt.version` in `gradle.properties` (`0.2.0`); always normalised to `vX.Y.Z`. The same rule in the root build and in `gradle-plugin/`. The plugin's resource `gokotlin-plugin.properties` and the `gokt` resource `gokt-build.properties` carry it, so plugin, `gokt init` and the artifacts agree (lockstep, T24). |
| Go needed? | **No.** The publish build compiles Kotlin and packs jars; no stdlib compilation by Go, no bind data. `scripts/release-dry-run.sh` runs the publish with `go` and `gofmt` shadowed by failing stubs. `jitpack.yml` therefore installs only a JDK 25. |
| Go modules | tags `rt/vX.Y.Z`, `bind/vX.Y.Z` on the public Go proxy. The dry run uses `scripts/goproxy-pack.go`: a file proxy (`GOPROXY=file://...`, standard library only) built from the working tree, with the machine's module cache as the second proxy for third-party modules. |
| Plugin through JitPack | `gokt init` writes `pluginManagement { resolutionStrategy { eachPlugin { useModule("com.github.CaspianVahagn.gokotlin:gradle-plugin:${requested.version}") } } }` with `maven("https://jitpack.io") { content { includeGroupAndSubgroups("com.github.CaspianVahagn") } }`. It works whether or not JitPack serves the marker, so the marker question (Q222) does not block users. JitPack is restricted to its group so it is never asked for other artifacts. |
| Dry run | `scripts/release-dry-run.sh [v0.0.0-dry]` / `./gradlew releaseDryRun`: mavenLocal and the Go proxy in a temp dir, `go install bind@version`, `gokt init --maven-local --gokt-version`, then `./gradlew goktRun` in the scaffold with `-Dmaven.repo.local` and the proxy; fails when the scaffold names the checkout. It uses the real `~/.gradle` and the module cache only for third-party artifacts. |
| Pre-warm, release | `scripts/jitpack-prewarm.sh vX.Y.Z` polls the POM URLs until JitPack serves them; `scripts/github-release.sh vX.Y.Z` builds the `gokt` zip and checksums and calls `gh release create` with `GH_TOKEN` from the environment (`--dry-run` needs none). Order and owner steps: `docs/release.md`. |
| Tokens | environment / Woodpecker secrets only; no token file, no default. |

## Consequences

- `gokt init` defaults to the published setup (JitPack, `rt vX.Y.Z`); `--local-rt` keeps the checkout setup (S8-07).
- `cli` is published as a library jar whose runtime classpath is the compiler; the start script distribution is a GitHub Release asset, not a Maven artifact.
- A user's `gokt-bind` comes from `go install ...bind@vX.Y.Z` run by the plugin: Go must be installed and the tag `bind/vX.Y.Z` must exist (a missing tag is the plugin's error message, ADR-0026).
- Nothing is proven about JitPack's image (JDK 25 through SDKMAN, `VERSION`, artifact naming, the marker): Q222, owner steps in `docs/release.md`.
- Moving to Maven Central (S8-16) changes the group and removes the `resolutionStrategy`.

## Alternatives rejected

- **A `stdlib` artifact:** another jar to keep in lockstep for a copy of what `compiler-frontend-bridge` already carries.
- **Unpublished plugin marker only:** if JitPack does not serve it, every user build fails; the `useModule` fallback costs three lines in a generated file.
- **Go in the publish build:** not needed, so JitPack's image would carry a dependency it does not use.
- **Woodpecker pipeline for the release now:** P-05 owns CI and the runners and secrets are not available to the implementation (Q230).

## Amendment 2026-12-18 (ADR-0037, P-95): the tag has no `v`, the Go version keeps it

From `0.13.0-alpha` on the JitPack tag, and so the Maven version (the artifacts' version, the `version` of the plugin line, `gokt.version`, the jar names), is `X.Y.Z` without `v`; the Go tags stay `rt/vX.Y.Z`, `bind/vX.Y.Z`, `gokt/vX.Y.Z`. The rows "Artifacts", "Version source", "Dry run" and "Pre-warm, release" above read accordingly: the build no longer normalises to `vX.Y.Z` (it takes `VERSION` > `-Pgokt.version` > `gokt.version` as it is), `scripts/release-dry-run.sh [X.Y.Z-dry]` takes the Maven version and derives the Go version `v` + it, `scripts/jitpack-prewarm.sh X.Y.Z` and `scripts/github-release.sh X.Y.Z` take the root tag, `scripts/goproxy-prewarm.sh vX.Y.Z` the Go version. The releases up to `v0.12.0-alpha` keep their `v` tags and coordinates. Details: `docs/release.md`.
