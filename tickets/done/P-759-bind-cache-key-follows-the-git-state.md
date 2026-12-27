# P-759 · Every commit and every new file empties the binding cache of a development tree

| Field | Value |
|---|---|
| Stage / WP | S4 / tests, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/spec (binding cache), P-87 |

## Goal
`gokt-bind` built twice from the same `bind/` sources is the same file, so the cache key (`binderIdentity`, its SHA-256) changes only with the sources or the Go version.

## Evidence
Gate run of 2026-12-27 on `2e25baf7`: `CliTest` "the bind cache lines are for GOKT_VERBOSE only, and an unchanged build hits every package once (P-87)" got `miss` instead of `hit`; alone it passes. `go build` in `bind/` stamps `vcs.revision` and `vcs.modified` into the binary: with one untracked file in the repository the SHA-256 is another one (shown with `go version -m`). Tests that run beside each other write files, so the binary was rebuilt with another stamp between two builds. An installed `gokt` is not affected (no `GOKT_BIND_DIR`).

## Scope
- in: `-buildvcs=false` wherever `gokt-bind` is built from a source directory (`bindBinary` in `launcher/src/main/kotlin/Binding.kt`, the golden runner, the Gradle tasks, scripts); `launcherSync`
- out: the binary of a release

## Acceptance criteria
- [x] Test: two builds with a different git state give the same binder identity
- [x] A second golden or CLI run after a commit hits the cache; the time of both runs is in the completion note
- [x] Definition of Done (CLAUDE.md) satisfied (goldens on `d4a7b61f`: 1119 dev, 1104 prod, 0 failed)

## Completion note

- Date: 2026-12-27
- Summary: `gokt-bind` (`bindBinary`, launcher/src/main/kotlin/Binding.kt) and `gokt-api` (`findGoktApi`, launcher/src/main/kotlin/NativeApi.kt) are built with `go build -buildvcs=false`; the Gradle plugin's `GoktBindTask` (gradle-plugin/src/main/kotlin/gokotlin/gradle/Tasks.kt) does the same when `bindDir` is set. The binary, and so `binderIdentity` (the SHA-256 in the cache key), no longer carries `vcs.revision` / `vcs.modified`. `binderIdentity()` is public for the test. Generated `gokt/Binding.go` and `gokt/NativeApi.go` by `launcherSync`.
- Other `bind/` builds, left alone: the release paths (`go install github.com/CaspianVahagn/gokotlin/bind[/cmd/gokt-api]@<version>` in `GoktBindTask`, `BindSetup`, `Doctor`, `scripts/release-dry-run.sh`). The native launcher's own `go build ./gokt` (build.gradle.kts `nativeGokt`, cli `NativeGokt.kt`) builds `gokt`, not `bind/`.
- Deviations: `gokt-api` and the Gradle plugin's task were changed too (the brief asked for every place that builds `bind/`). Changelog entry under Unreleased Fixed. One-time cache miss after upgrading (the binary bytes change).
- Test: `BinderTest` "two builds of gokt-bind in a repository with another git state have the same binder identity (P-759)": copies `bind/` into a temporary git repository, commits, builds the identity, then commits again, changes a tracked file and adds an untracked one, builds the identity again: equal. It never touches the real repository. Red: without the flag the test fails (`--- FAIL`), with it passes.
- Findings: none that block. A `go build` with an untracked file stamps `vcs.modified=true` and so changes the SHA-256 (shown with `go version -m`); the flag gives the same SHA-256 for both states.
- Measurement (scratch project, `gokt build --no-cache` with `GOKT_VERBOSE=1`, `GOKT_BIND_DIR` = a copy of `bind/` in a scratch git repository, the git state changed between runs; `/var/tmp/sentinel/laneB-p759/measure.sh`):

| Binary | run | time | bind cache |
|---|---|---|---|
| HEAD (before) | first build | 27.0 s | 4 miss |
| HEAD (before) | same git state | 11.4 s | 4 hit |
| HEAD (before) | after a commit, an untracked file | 8.1 s | 4 miss (rebinds) |
| this change (after) | first build | 6.5 s | 4 miss |
| this change (after) | same git state | 3.2 s | 4 hit |
| this change (after) | after a commit, an untracked file | 2.0 s | 4 hit |

  The first-build times differ by machine load (heavy runs of the other lanes), not by the change; compare the later runs.
- Verification:
  - `PROBE=1 heavy.sh mise exec -- ./gradlew launcherSync launcherCheck` -> pass (launcherCheck exit 0, launcher unit tests `ok gokt/gen/cmd/gokt`; gokt/ regenerated, vet and build ok).
  - `heavy.sh mise exec -- ./gradlew :cli:test --tests "gokotlin.cli.CliTest.the bind cache lines*"` -> pass (P-87 case, 26.7 s).
  - `heavy.sh mise exec -- ./gradlew -p gradle-plugin test --tests "*GokotlinPluginTest*"` -> pass (39 tests).
  - Red check: launcher tests without `-buildvcs=false` -> the new test fails; restored.
