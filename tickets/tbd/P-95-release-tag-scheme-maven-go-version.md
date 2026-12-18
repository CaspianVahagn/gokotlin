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

### Contract of the local release script (owner, 2026-12-18)
ADR-0037 accepted 2026-12-18 (Option 1, first release 0.13.0-alpha). The owner's untracked `version_bump_release.sh` already follows the scheme and refuses to run while this ticket is in `tickets/tbd/`. It calls:
- `git tag -a X.Y.Z` on the root (no `vX.Y.Z` root tag; it still checks that neither `X.Y.Z` nor `vX.Y.Z` exists);
- `scripts/jitpack-prewarm.sh X.Y.Z`;
- `scripts/goproxy-prewarm.sh vX.Y.Z`, which must no longer require the root module (it has no tag of that version), only rt, bind and gokt;
- `scripts/github-release-docker.sh X.Y.Z`, so `github-release.sh` must accept `X.Y.Z`: the release on the root tag `X.Y.Z`, the notes from `## vX.Y.Z` or `## X.Y.Z` in CHANGELOG.md (decide which), asset names, the `Build.kt` tag check against the Go version, and `install.sh` accepting `X.Y.Z`.
