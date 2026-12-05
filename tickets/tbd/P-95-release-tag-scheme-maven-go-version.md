# P-95 · Release tags per ADR-0037: JitPack tag without `v`, Go tags with `v`

| Field | Value |
|---|---|
| Stage / WP | post-POC (release layout) |
| Depends on | P-89 (ADR-0037 accepted by the owner) |
| Route | scout |
| Spec | docs/adr/0037-release-tag-scheme-go-root-module.md, docs/release.md, ADR-0028 |

## Goal
A release is tagged `X.Y.Z` on the root (JitPack) and `rt|bind|gokt/vX.Y.Z` (Go); `go install …/gokt@vX.Y.Z` never fetches the repository root.

## Scope
- in: split the one `vX.Y.Z` string into a Maven version (what the user writes in the plugin line, JitPack coordinates, `cli-<v>-classpath.jar`) and a Go version (`v` + Maven version without a leading `v`): `build.gradle.kts`, `gradle-plugin/build.gradle.kts` and its bind tasks, `cli/.../Init.kt`, `BindSetup.kt`, `launcher/` (`Build.kt`, `Init.kt`, `Project.kt` pinned version, `Toolchain.kt` URLs, `Delegate.kt`), `scripts/*` (`launcher-gen.go`, `launcher-sync.sh`, `github-release.sh`, `release-dry-run.sh`, `check-launcher.sh`, `jitpack-prewarm.sh`), `install.sh`, templates, `docs/release.md`, ADR-0028 amendment.
- in: old pins (`version "v0.2.0-alpha.4"`) keep working.
- out: Maven Central (S8-16).

## Acceptance criteria
- [ ] `./gradlew check`, `releaseDryRun` green with a dry version in both forms (`0.0.0-dry.1` for Maven, `v0.0.0-dry.1` for Go)
- [ ] a project pinned to `v0.2.0-alpha.4` still builds
- [ ] real release: fresh container, `GOFLAGS=-x go install …/gokt@vX.Y.Z` fetches no `…/gokotlin/@v/vX.Y.Z.zip`
