# 0037 · The JitPack release tag must not be a Go semver tag

## Status

Accepted (owner, 2026-12-18), Option 1, from v0.13.0-alpha on (implemented by P-95). Proposed 2026-12-05 (P-89).

## Date

2026-12-05

## Context

JitPack builds the git tag and serves it under the tag name, verbatim, as the Maven version (`com.github.CaspianVahagn:gokotlin:<tag>`; checked against `https://jitpack.io/api/builds/com.github.CaspianVahagn/gokotlin`: `v0.2.0-alpha.1` to `-alpha.4`). ADR-0028 therefore tags the repository root `vX.Y.Z`. The Go modules of the repository (`rt`, `bind`, `gokt`) are subdirectory modules with the tags `rt/vX.Y.Z`, `bind/vX.Y.Z`, `gokt/vX.Y.Z`.

The root tag `vX.Y.Z` is also a valid Go version of the module path `github.com/CaspianVahagn/gokotlin` (the root; it has no `go.mod`, the proxy synthesises one). `https://proxy.golang.org/github.com/!caspian!vahagn/gokotlin/@v/list` lists `v0.2.0-alpha.1` to `-alpha.4`. `go install github.com/CaspianVahagn/gokotlin/gokt@vX.Y.Z` has to find the module that holds the package, so it asks every path prefix (`…/gokotlin/gokt`, `…/gokotlin`, `github.com/CaspianVahagn`, …) for that version and downloads the zip of each prefix that has it, to look for the package inside. The root zip is 2.3 MB (the whole repository except the three modules), against 95 KB (`gokt`), 183 KB (`bind`), 122 KB (`rt`); `go: downloading github.com/CaspianVahagn/gokotlin v0.2.0-alpha.4` shows in every first build and the 2.3 MB are fetched for nothing.

## Experiments

Local Go proxy (`file://`), a root module and a `…/gokt` module both at `v1.0.0`, `go install …/gokt@v1.0.0`, Go 1.27.2, clean module cache each time; "root zip" means that `cache/download/…/gokotlin/@v/v1.0.0.zip` exists afterwards.

| Root at `v1.0.0` | Root zip fetched |
|---|---|
| synthesised `go.mod` (what the proxy serves today) | yes |
| a real root `go.mod`, same module path | yes (the package is still looked for in it; the zip is the repository minus nested modules, so a `go.mod` does not make it small) |
| a root `go.mod` whose `module` line is another path (`example.com/placeholder`) | yes (the mismatch is checked after the download) |
| a root `go.mod` with `retract v1.0.0` | yes (an explicit version query ignores retractions) |
| no root version at all (no tag the proxy reads as semver `vX.Y.Z`) | **no**: only the `gokt` zip is fetched, no `go: downloading …/gokotlin` line |

So the only thing that avoids the download is that the root has no `vX.Y.Z` version. A non-semver git tag is not a version for the Go proxy (it lists only tags that are `v` + semantic version), but it is still a tag for JitPack.

## Options

1. **JitPack tag `X.Y.Z` without the `v`** (`0.2.0-alpha.5`). JitPack serves version `0.2.0-alpha.5`. The Go proxy ignores the tag; the Go tags stay `rt/v0.2.0-alpha.5` etc. Fixes the problem for every release from then on.
2. **A root `go.mod`** (any module path): not a fix, see the table. Moving every directory of the repository into a nested module to shrink the root zip is not a serious option.
3. **JitPack tag with a prefix** (`release-0.2.0`): works like 1, but the Maven version becomes `release-0.2.0`, which every user types in `build.gradle.kts` and which sorts badly in Gradle. Worse than 1 with no gain.
4. **A JitPack build of a commit hash or a branch** (`master-SNAPSHOT`): no tag to pin, not reproducible. Rejected.
5. **Leave it**: 2.3 MB once per machine and per version, plus one extra `go: downloading` line (P-89 hides the lines, not the bytes).

## Decision

Option 1. From the first release after this ADR is accepted:

- the JitPack tag is `X.Y.Z` (`0.2.0-alpha.5`, `0.2.0`), the Go tags are `rt/vX.Y.Z`, `bind/vX.Y.Z`, `gokt/vX.Y.Z` as before. No `vX.Y.Z` tag is pushed to the root again.
- the **Maven version** (JitPack coordinates, the `version` of the plugin line in `build.gradle.kts`, `cli-<v>-classpath.jar`) is `X.Y.Z`; the **Go version** (`rt` in `go.mod`, `go install …@`, `gokt --version`) is `vX.Y.Z`. The two are one string up to the `v`; everything that needs the other one derives it (`goVersion = "v" + mavenVersion.removePrefix("v")`, `mavenVersion` is what the user wrote in the plugin line).
- Releases up to `v0.2.0-alpha.4` stay as they are; their root tags cannot be removed from the proxy (and must not be deleted, `docs/release.md`). `go install …/gokt@v0.2.0-alpha.4` keeps downloading the root. A project that pins `version "v0.2.0-alpha.4"` keeps working: the plugin and the launcher use the string as the Maven version and add nothing, and `v` is already there for Go.

## Consequences

- Implementation is a separate ticket (P-95): the build normalises every version to `vX.Y.Z` today (`build.gradle.kts`, `gradle-plugin/build.gradle.kts`, `gokt init` of the JVM CLI and of the launcher, `Build.kt`, `gokt-build.properties`, the classpath manifest, `scripts/*`, the dry run and `launcherCheck`), so the split into a Maven and a Go version touches about fifteen files and the pinned-version reading of `gokt`. It is not done in P-89 because it is wasted if the owner picks another option and it changes the coordinates users type.
- `docs/release.md`: step 5 becomes `git tag -a X.Y.Z` (no `v`), the pre-warm and the GitHub Release keep using a tag; `github-release.sh` and the dry run accept both forms. Open point: the GitHub Release is created from a tag too; it can use `X.Y.Z` as well, `install.sh` accepts `[vX.Y.Z]` and must then accept `X.Y.Z`.
- Verification that is left for the first real release: a fresh container with `GOFLAGS=-x`, `go install github.com/CaspianVahagn/gokotlin/gokt@vX.Y.Z` fetches no `…/gokotlin/@v/vX.Y.Z.zip`. The mechanism is proven locally (table above); the real proxy's answer for a root with no matching tag is the one of the last row (a 404 for the version query).
- JitPack coordinates of existing releases do not change.

## Implementation (P-95, 2026-12-18)

The build keeps the version as written (`VERSION` > `-Pgokt.version` > `gokt.version`: the Maven version) and every place that needs a Go version derives it with one helper per language: `goVersionOf` (`launcher/src/main/kotlin/Project.kt`, with `GOKT_GO_VERSION`; `cli/.../BuildInfo.kt`, with `BuildInfo.goVersion`) and `goModuleVersionOf` in the Gradle plugin. The identity of a toolchain (`~/.gokt/jars/<v>`, `bind/<v>`, the compile server, the compile response's `toolchain`) is the Maven version; `go install …@`, `rt` in `go.mod`, `gokt --version` and the release asset names are the Go version. A pin becomes the Maven version by one rule, `mavenVersionOf` (one helper per side): strip a leading `v`, then `v` + it below `0.13.0-alpha` (SemVer; the old tags), the bare version from there on; `-dry.N` versions are never prefixed. `0.9.0`, `v0.9.0` and `v0.2.0-alpha.4` stay the old tags; `0.13.0-alpha` and `v0.13.0-alpha` mean the new one. `scripts/github-release.sh` accepts `X.Y.Z` and `vX.Y.Z` and reads the notes from `## vX.Y.Z` or `## X.Y.Z`; `scripts/goproxy-prewarm.sh` asks rt, bind and gokt only (`GOKT_PREWARM_ROOT=1` for the old scheme); `install.sh` accepts both spellings. The fresh-container check of the Consequences is still the owner's, at the first real release.
