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
- [x] `./gradlew check`, `releaseDryRun` green with a dry version in both forms (`0.0.0-dry.1` for Maven, `v0.0.0-dry.1` for Go)
- [x] a project pinned to `v0.2.0-alpha.4` still builds
- [ ] real release: fresh container, `GOFLAGS=-x go install …/gokt@vX.Y.Z` fetches no `…/gokotlin/@v/vX.Y.Z.zip`

### Contract of the local release script (owner, 2026-12-18)
ADR-0037 accepted 2026-12-18 (Option 1, first release 0.13.0-alpha). The owner's untracked `version_bump_release.sh` already follows the scheme and refuses to run while this ticket is in `tickets/tbd/`. It calls:
- `git tag -a X.Y.Z` on the root (no `vX.Y.Z` root tag; it still checks that neither `X.Y.Z` nor `vX.Y.Z` exists);
- `scripts/jitpack-prewarm.sh X.Y.Z`;
- `scripts/goproxy-prewarm.sh vX.Y.Z`, which must no longer require the root module (it has no tag of that version), only rt, bind and gokt;
- `scripts/github-release-docker.sh X.Y.Z`, so `github-release.sh` must accept `X.Y.Z`: the release on the root tag `X.Y.Z`, the notes from `## vX.Y.Z` or `## X.Y.Z` in CHANGELOG.md (decide which), asset names, the `Build.kt` tag check against the Go version, and `install.sh` accepting `X.Y.Z`.

## Completion note (2026-12-18)

The build keeps the version as written (the Maven version, `X.Y.Z`) and every place that needs the Go version (`vX.Y.Z`) derives it with one helper per language side: `goVersionOf` + `GOKT_GO_VERSION` (`launcher/.../Project.kt`), `BuildInfo.goVersionOf` / `goVersion` (`cli/.../BuildInfo.kt`), `goModuleVersionOf` (`gradle-plugin/.../Tasks.kt`). `build.gradle.kts` and `gradle-plugin/build.gradle.kts` no longer force a `v`.

- Maven version (identity of a toolchain, JitPack coordinates, jar names, `~/.gokt/jars|bind/<v>`, the plugin line, the compile server, the response's `toolchain`): `GOKT_VERSION` of `Build.kt`, `BuildInfo.version`, a pin through `mavenVersionOf` (review fix: strip a leading `v`; `v` + it below `0.13.0-alpha`, bare from there on, `-dry.N` never prefixed; `0.9.0` and `v0.9.0` stay the tag `v0.9.0`, `v0.13.0-alpha` is `0.13.0-alpha`; one helper in the launcher, `BuildInfo` and the plugin, used for pins, `--gokt-version`, `gokt add` and the plugin's `cli` coordinates; `GOKT_VERSION` of the build itself stays as built; Q row Q902 closed).
- Go version (`go install ...@`, `rt` in `go.mod` of `gokt init` / `add` / `export`, `gokt --version`, error texts that name `go install`, the `"gokt"` of the compile request, `go get rt@` of `gokt doctor --fix`, asset names): `goVersionOf(...)`. `--gokt-version` and `setup --version` take the Maven version (help placeholder `<X.Y.Z>`).
- `launcher-gen.go` writes the Maven version as given; `launcher-sync.sh` derives the Go version for `gokt/go.mod` and `go.work` and compares `gokt-jvm --version` (Go version) stripped of its `v` in the bootstrap. `gokt/`, `Build.kt`, `launcher/testdata/{scaffold,command-table}.txt` regenerated.
- Scripts: `github-release.sh` and `github-release-docker.sh` take `X.Y.Z` (or `vX.Y.Z`), create the release on that root tag, read the notes from `## vX.Y.Z` or `## X.Y.Z` (CHANGELOG headings stay `## vX.Y.Z`, decision in `docs/release.md`), name the assets after the Go version and compare `Build.kt` as Go versions; `jitpack-prewarm.sh X.Y.Z`; `goproxy-prewarm.sh vX.Y.Z` asks rt, bind and gokt only (`GOKT_PREWARM_ROOT=1` restores the root for an old-scheme release; refuses a version without `v`); `install.sh` accepts both spellings and tries both release tags; `release-dry-run.sh [X.Y.Z]` (default `0.0.0-dry.1`, Go `v0.0.0-dry.1`), `releaseDryRun -PdryVersion`. The owner's untracked `version_bump_release.sh` passes its P-95 guard now and its calls match (`jitpack-prewarm.sh X.Y.Z`, `goproxy-prewarm.sh vX.Y.Z`, `github-release-docker.sh X.Y.Z`).
- Docs: `docs/release.md` (two spellings, steps 2 to 8, release table), ADR-0028 amendment, ADR-0037 implementation note, `docs/dialect.md` (versions paragraph of the launcher section), CHANGELOG entry. Docs site (`../gokotlinDocs`) not touched: `start/ide.md`, `decisions/tooling.md` (lines for lockstep versions and the proposed tag scheme), `start/commands.md` need the same edits.
- Deviations: the first `launcherSync` could not bootstrap (the committed `gokt/` of the old code normalises compiler versions to `v...`): done once by hand with `VERSION=v0.12.0-alpha GOKT_NATIVE=<old gokt>`, then a plain sync (Q row Q901). Not done: the fresh-container `GOFLAGS=-x go install ...@vX.Y.Z` check of the third acceptance criterion, which only the first real release can do (left unticked).
- Findings: Q900 (a dev tree at `0.12.0-alpha` names a Maven version JitPack serves as `v0.12.0-alpha`), Q901, Q902 in `docs/open-questions.md` (placeholder numbers).
- Verification: `./gradlew :cli:test` (153 tests; two fixed in the run, rerun of `InitTest`, `NativeDigestTest` green), `./gradlew launcherCheck` green (gokt/ up to date, `go vet`, launcher tests, scaffold fixture, JVM CLI equality, mirror downloads), `./gradlew -p gradle-plugin check` green (37 tests), `./gradlew releaseDryRun` green with `0.0.0-dry.1` (Go `v0.0.0-dry.1`; includes `leakTest`), `bash -n` on every changed script and `sh -n install.sh`, `scripts/github-release.sh X.Y.Z --print-notes` for `0.12.0-alpha`, `v0.12.0-alpha` and a `## X.Y.Z` heading, `--dry-run` of `0.12.0-alpha` (assets `gokt-v0.12.0-alpha-*`, `.zip`, `SHA256SUMS`). No goldenTest (no compiler change). A real run of an old pin against JitPack (`v0.2.0-alpha.4`) needs the network: covered by the unit tests of `pinnedVersion` / `goVersionOf` and `versionFor` (pin passed through unchanged).

### Release check (2026-12-19, v0.13.0-alpha)

Fresh `golang:1.26` container, `GOFLAGS=-x go install github.com/CaspianVahagn/gokotlin/gokt@v0.13.0-alpha`: the root is only probed (`.../gokotlin/@v/v0.13.0-alpha.info` 404, as Go's module path lookup does), no `.../gokotlin/@v/v0.13.0-alpha.zip` is fetched; the module cache holds `gokotlin/gokt` and `gokotlin/rt` only; `gokt --version` prints `gokt v0.13.0-alpha (Kotlin 2.4.21)`. The last criterion holds.
