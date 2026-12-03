# Releasing gokotlin

One version for everything (lockstep, T24, ADR-0022): the compiler, `rt`, `bind`, the Gradle plugin and the IntelliJ plugin are released together as `vX.Y.Z`. The pinned Kotlin version (`gradle/libs.versions.toml`, ADR-0001) is release metadata, not part of the number. JVM artifacts come from JitPack during the alpha phase (ADR-0028); S8-16 moves them to Maven Central and the Gradle Plugin Portal.

```mermaid
flowchart LR
  gate["gate green (below)"] --> dry["scripts/release-dry-run.sh"]
  dry --> gotags["tags rt/vX.Y.Z, bind/vX.Y.Z"]
  gotags --> tag["tag vX.Y.Z"]
  tag --> warm["scripts/jitpack-prewarm.sh vX.Y.Z"]
  warm --> gh["scripts/github-release.sh vX.Y.Z"]
  gh --> announce["announce"]
```

## Coordinates and what a user writes

| Artifact | Where | Coordinates |
|---|---|---|
| compiler (driver, bridge with the stdlib sources, backend, goast), `gokt` classes | JitPack | `com.github.CaspianVahagn.gokotlin:compiler-driver`, `:compiler-frontend-bridge`, `:compiler-backend`, `:compiler-goast`, `:cli` at `vX.Y.Z` |
| Gradle plugin | JitPack | module `com.github.CaspianVahagn.gokotlin:gradle-plugin:vX.Y.Z`; plugin ID `io.github.caspianvahagn.gokotlin` (T23); marker `io.github.caspianvahagn.gokotlin:io.github.caspianvahagn.gokotlin.gradle.plugin:vX.Y.Z` (served by JitPack: not verified, Q222) |
| `rt` (runtime of the generated code) | Go proxy | `github.com/CaspianVahagn/gokotlin/rt` at tag `rt/vX.Y.Z` |
| `gokt-bind` | Go proxy, built by the plugin | `go install github.com/CaspianVahagn/gokotlin/bind@vX.Y.Z` (tag `bind/vX.Y.Z`; installs a binary named `bind`) |
| `gokt` distribution, IntelliJ plugin zip | GitHub Release | `gokt-vX.Y.Z.zip`, `gokotlin-intellij-plugin-<v>.zip`, `SHA256SUMS` |

`gokt init` writes the following `settings.gradle.kts`, so users never type it (it works whether or not JitPack serves the plugin marker):

```kotlin
pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://jitpack.io") { content { includeGroupAndSubgroups("com.github.CaspianVahagn") } }
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "io.github.caspianvahagn.gokotlin") {
                useModule("com.github.CaspianVahagn.gokotlin:gradle-plugin:${requested.version}")
            }
        }
    }
}
```

and in `build.gradle.kts`: `plugins { id("io.github.caspianvahagn.gokotlin") version "vX.Y.Z" }` plus `repositories { mavenCentral(); maven("https://jitpack.io") { content { includeGroupAndSubgroups("com.github.CaspianVahagn") } } }`. `go.mod` requires `github.com/CaspianVahagn/gokotlin/rt vX.Y.Z`. Gradle must run on JDK 25 (Q225); Go 1.27 on `PATH`.

## Release order

1. **Gate** on the commit to release, all green: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest`, `./gradlew -p gradle-plugin check` (needs `:cli:installDist` first), `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)`, `(cd bind && go vet ./... && go test ./...)`, and `./gradlew -p intellij-plugin test buildPlugin` for the plugin zip.
2. **Dry run:** `./gradlew releaseDryRun` (= `scripts/release-dry-run.sh v0.0.0-dry`). It publishes everything to a temporary mavenLocal, builds a temporary Go proxy with `rt` and `bind`, scaffolds with `gokt init --maven-local`, and builds and runs the scaffold from those only. No credentials, no network access to JitPack or the Go proxy for gokotlin artifacts.
3. **Versions:** set `gokt.version` in `gradle.properties` (and `pluginVersion` of `intellij-plugin/gradle.properties`, Q229) to `X.Y.Z`; commit.
4. **Go tags** (subdirectory modules, first, so that the JitPack build and `gokt init` scaffolds can resolve them): `git tag rt/vX.Y.Z && git tag bind/vX.Y.Z && git push origin rt/vX.Y.Z bind/vX.Y.Z`. Check: `GOPROXY=https://proxy.golang.org go list -m github.com/CaspianVahagn/gokotlin/rt@vX.Y.Z` (the proxy may need a minute).
5. **Release tag:** `git tag -a vX.Y.Z -m "gokotlin X.Y.Z" && git push origin vX.Y.Z`. JitPack builds from this tag with `jitpack.yml` (`./gradlew publishToMavenLocal -x test`, no Go; Gradle runs on JitPack's JDK 17 and its toolchain provisions JDK 25, verified with `v0.2.0-alpha.1`).
6. **Pre-warm:** `scripts/jitpack-prewarm.sh vX.Y.Z`. The first request starts the build and can time out; the script polls until the artifacts are served and prints the build log tail if not. Do not announce before it succeeds.
7. **GitHub Release:** `GH_TOKEN=... scripts/github-release.sh vX.Y.Z` (`--dry-run` builds the assets without a token). The token comes from the environment or a Woodpecker secret mapped to `GH_TOKEN`; it is never committed.
8. **Smoke test the real thing:** in an empty directory `gokt init demo --gokt-version vX.Y.Z` (published setup), then `cd demo && ./gradlew goktRun`.

## Kotlin upgrade checklist

The embedded compiler and the Kotlin Gradle plugin must match (ADR-0001); the Gradle plugin refuses another version.

1. `gradle/libs.versions.toml` `kotlin`; `intellij-plugin/build.gradle.kts` has its own `org.jetbrains.kotlin.jvm` version (keep equal); check that the new KGP supports the Gradle version of the wrapper (`mise.toml` comment).
2. Re-read the compiler API usage listed in ADR-0001 (`compiler/frontend-bridge` only; backend uses the IR API). Fix what changed.
3. `-XXLanguage:+FullValueClasses` and the other arguments of `Session.kt` still exist; they are repeated in `gradle-plugin/.../GokotlinPlugin.kt` (ADR-0026): keep both lists equal.
4. Full gate (step 1 above) plus the IDE probe (`-PideProbe`) on `:stdlib` and `:ide-e2e-io_writer`: 0 `e: file:` lines.
5. Update `docs/research/` notes, the version in `CLAUDE.md`, `docs/dev-setup.md`, ADR-0001 amendment if an internal API moved; record the Kotlin version in the release notes.

## IntelliJ compatibility

| gokotlin | IntelliJ IDEA (tested) | `sinceBuild` / `untilBuild` | Notes |
|---|---|---|---|
| 0.2.x | 2026.2.3 (IU-262.10968.63) | 262 / 262.* | bundled Kotlin plugin in K2 mode; JetBrains Marketplace publishing is its own later ticket |

Change the range in `intellij-plugin/gradle.properties` only after testing another IDE build (`docs/ide.md`).

## First release: owner steps (not done by tooling)

The tooling cannot push or call JitPack. Open items of S8-10 and Q222, each with its command:

| Step | Command | Records |
|---|---|---|
| Choose a license, add `LICENSE`, add `licenses { }` to both POM blocks (Q221) | edit | `build.gradle.kts`, `gradle-plugin/build.gradle.kts` |
| First JitPack build: a **real alpha pre-release**, no throwaway tag (owner decision 2026-12-03) | `git push origin master`, then `git tag -a rt/v0.2.0-alpha.1 -m "…" && git tag -a bind/v0.2.0-alpha.1 -m "…" && git push origin rt/v0.2.0-alpha.1 bind/v0.2.0-alpha.1`, then `git tag -a v0.2.0-alpha.1 -m "gokotlin 0.2.0-alpha.1" && git push origin v0.2.0-alpha.1`; `scripts/jitpack-prewarm.sh v0.2.0-alpha.1`, build log `https://jitpack.io/com/github/CaspianVahagn/gokotlin/v0.2.0-alpha.1/build.log` | **done 2026-12-03** (S8-10, Q222): build green, `VERSION` is the tag, six modules served |
| Is the plugin marker served? | `curl -sI https://jitpack.io/io/github/caspianvahagn/gokotlin/io.github.caspianvahagn.gokotlin.gradle.plugin/v0.2.0-alpha.1/io.github.caspianvahagn.gokotlin.gradle.plugin-v0.2.0-alpha.1.pom` | **done 2026-12-03:** served (Q222) |
| Scaffold against the tag | `gokt init /tmp/jp --gokt-version v0.2.0-alpha.1`, `cd /tmp/jp && ./gradlew goktRun` | **done 2026-12-03:** `HELLO, GOKOTLIN` |
| A failed build | fix on `master`, then tag the next pre-release `v0.2.0-alpha.2` (with `rt/` and `bind/` tags of the same name) the same way | |
| The real release | steps 3 to 8 above | the completion of the first release |

**Never delete, move or reuse a pushed tag.** `proxy.golang.org` and the Go checksum database keep a fetched `rt/` or `bind/` version forever (a re-pushed tag with other content fails `go get` with a checksum mismatch), and JitPack caches the build of a tag. Always move forward to the next `-alpha.N`. Pre-releases sort below `v0.2.0`, so the final release still becomes `@latest`. The `gokt` distribution of a GitHub Release is built with the same version: `VERSION=v0.2.0-alpha.1 ./gradlew :cli:installDist` (otherwise its `gokt init` default is the plain `gokt.version`).
