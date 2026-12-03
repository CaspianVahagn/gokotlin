# S8-10 · Publishing: rt/bind tags, JitPack artifacts, gokt binaries

| Field | Value |
|---|---|
| Stage / WP | S8.7 (plan), v0.2 tooling |
| Depends on | S8-05, S8-06, R-01 |
| Route | scout |
| Spec | docs/spec/00-decisions.md T22-T24 (identifiers, versions); docs/adr/0022-v02-tooling-scope-and-identifiers.md (incl. the JitPack amendment); gokotlin-implementation-plan.md §S8 (S8.7) |

## Goal
A user without this repository can create, build and run a gokotlin project from published artifacts only. The JVM artifacts come from **JitPack** (owner decision 2026-12-03), not Maven Central.

## Scope
- in: **Go modules.** Tags `rt/vX.Y.Z` and `bind/vX.Y.Z` (subdirectory module tags) on https://github.com/CaspianVahagn/gokotlin. `go get github.com/CaspianVahagn/gokotlin/rt@vX.Y.Z` and `go install github.com/CaspianVahagn/gokotlin/bind/...@vX.Y.Z` work through the public Go proxy. Unchanged by the JitPack decision.
- in: **JitPack (JVM artifacts).** JitPack builds the repository from the git tag `vX.Y.Z` and serves the Maven artifacts from `https://jitpack.io`:
  - Coordinates of a multi-module build: `com.github.CaspianVahagn.gokotlin:<module>:vX.Y.Z`, for example `:compiler-driver`, `:stdlib` and `:gradle-plugin`; the exact module names come from `publishToMavenLocal`. Record the final list in `docs/release.md`.
  - `jitpack.yml` (new) at the repository root:
    - install JDK 25 (Temurin, e.g. through `before_install` with SDKMAN, if JitPack's images have no JDK 25);
    - run `./gradlew publishToMavenLocal -x test`.
    - Find out whether the publish build needs Go or gofmt (stdlib compilation, bind data). If it does, either install Go in `before_install` or make the published artifacts buildable without Go, and record which.
  - `maven-publish` on the published modules: POM name, description, license and SCM URL. JitPack needs no signing.
- in: **Gradle plugin through JitPack.**
  - Verify whether the plugin marker artifact (`io.github.caspianvahagn.gokotlin.gradle.plugin`) is served by JitPack, so that `plugins { id("io.github.caspianvahagn.gokotlin") version "vX.Y.Z" }` resolves with only `maven("https://jitpack.io")` in `pluginManagement.repositories`.
  - If not, document and generate the fallback: a `pluginManagement { resolutionStrategy { eachPlugin { if (requested.id.id == "io.github.caspianvahagn.gokotlin") useModule("com.github.CaspianVahagn.gokotlin:gradle-plugin:${requested.version}") } } }` block.
  - `gokt init` (S8-07) writes whichever form works, so users never type it.
- in: **Pre-warming.** JitPack builds on the first request, which is slow and can time out. After pushing a tag, the release steps request the build (`https://jitpack.io/com/github/CaspianVahagn/gokotlin/vX.Y.Z/build.log`, or the API) and wait for success before the release is announced. This can be a Woodpecker step (P-05) or a manual step.
- in: **GitHub Release.** The `gokt` distribution (installDist zip; fat jar per S8.7) with checksums, plus the IntelliJ plugin zip if S8-09 is done. JitPack cannot host IntelliJ plugins; Marketplace comes later. Uploaded with a token from Woodpecker secrets, or by hand.
- in: **`docs/release.md` (new).**
  - The release order: rt/bind tags, the `vX.Y.Z` tag, the JitPack build (pre-warm), then the GitHub Release.
  - Version lockstep (T24).
  - The Kotlin-upgrade checklist.
  - The IntelliJ compatibility table (gokotlin version -> tested IDE build) from `docs/ide.md`.
  - The JitPack coordinates and the `settings.gradle.kts` snippet for users.
- in: **A dry-run mode** usable without credentials and tested locally: `publishToMavenLocal`, a temp Go proxy dir, and a scaffold resolving from `mavenLocal()` the same coordinates JitPack will serve. Optionally a real JitPack build of a test tag on a branch.
- out: Maven Central and Sonatype signing. Owner decision 2026-12-03: JitPack only for the alpha phase; the move to Maven Central and the Gradle Plugin Portal after alpha is **S8-16**.
- out: Gradle Plugin Portal; it comes with Maven Central in S8-16.
- out: native image of gokt (later), Homebrew/SDKMAN, JetBrains Marketplace publishing (own ticket).

## Deliverables
- `jitpack.yml` (new)
- publishing config in `build.gradle.kts` / `gradle-plugin/` / `cli/`
- `docs/release.md` (new)
- `gokt init` defaults switched from `--local-rt` to published versions, with the JitPack repository and the plugin resolution

## Acceptance criteria
- [x] Dry run: all JVM artifacts in `mavenLocal()` under the JitPack coordinates, and rt/bind in a temp Go proxy dir. A scaffold (`gokt init`) builds against them with no checkout.
- [x] `jitpack.yml` builds on JitPack for a test tag, or the reason it cannot is recorded with the JitPack build log. The plugin resolves through JitPack, either via the marker or via the documented `resolutionStrategy`.
- [x] Tokens (GitHub release upload) are read from the environment or Woodpecker secrets, never committed.
- [x] `docs/release.md` is complete. The first real release is a manual owner step recorded in the completion note.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
- **JitPack trade-offs** (accepted by the owner 2026-12-03):
  - no account and no signing;
  - builds run from the tag on JitPack's servers, so the publish build must be reproducible there (JDK 25, possibly Go);
  - the first request is slow, hence pre-warming;
  - availability depends on the JitPack service;
  - the Maven group is `com.github.CaspianVahagn.gokotlin`. A custom group needs a DNS TXT record on a domain the owner controls, which `github.io` does not offer.
- The Gradle and IntelliJ plugin IDs stay `io.github.caspianvahagn.gokotlin` (T23). A plugin ID is independent of the Maven group.
- GitHub Packages stays rejected: reading packages needs authentication.

## Progress note (2026-12-03, scout; ticket stays in tbd/: the JitPack criterion needs a pushed tag, an owner step)
- Built: `maven-publish` on `compiler-goast`, `compiler-frontend-bridge`, `compiler-backend`, `compiler-driver`, `cli` (root `build.gradle.kts`) and on `gradle-plugin/`, coordinates `com.github.CaspianVahagn.gokotlin:<module>:vX.Y.Z` (module names from `publishToMavenLocal`: `compiler-goast`, `compiler-frontend-bridge`, `compiler-backend`, `compiler-driver`, `cli`, `gradle-plugin`; no `stdlib` artifact, its sources are a resource of `compiler-frontend-bridge`), POM name / description / url / scm (no `<licenses>`: no LICENSE file, Q221); version = env `VERSION` > `-Pgokt.version` > `gokt.version` of `gradle.properties` (`0.2.0`), always `vX.Y.Z`; root `publishToMavenLocal` also runs the included plugin build's. `jitpack.yml` (JDK 25 via SDKMAN, `./gradlew publishToMavenLocal -x test`). **The publish build needs no Go and no gofmt** (the dry run shadows both with failing stubs). Dry run `scripts/release-dry-run.sh [vX.Y.Z-dry]` / `./gradlew releaseDryRun`: mavenLocal in a temp dir (`-Dmaven.repo.local`), a temp Go proxy built by `scripts/goproxy-pack.go` (rt and bind zips from the working tree; the machine's module cache as second proxy for third-party modules), `go install .../bind@<version>`, `gokt init --gokt-version <v> --maven-local`, and `./gradlew goktRun` in the scaffold with no checkout reference (fails if the scaffold mentions the checkout): prints `HELLO, GOKOTLIN`. `gokt init` defaults to the published setup with the JitPack repository restricted to `com.github.CaspianVahagn*` and the `resolutionStrategy` `useModule` fallback (works with or without the marker). `scripts/jitpack-prewarm.sh` (polls the POM URLs, prints the build log on timeout), `scripts/github-release.sh` (gokt zip + `SHA256SUMS` + IntelliJ zip if built, `gh release create`, token only from `GH_TOKEN`, `--dry-run` tested), `docs/release.md` (order, lockstep, Kotlin-upgrade checklist, IntelliJ table, coordinates and the user snippet, owner steps), ADR-0028.
- Acceptance: criterion 1 (dry run), 3 (tokens from the environment only), 4 (`docs/release.md`; the first real release is the owner step table in it) and 5 (DoD) met. **Criterion 2 is pending owner:** a JitPack build of a test tag needs a push, which the implementation may not do. Exact commands in `docs/release.md` "First release: owner steps": push `v0.0.0-jitpack-test` (and `rt/` / `bind/` tags), read the JitPack `build.log`, check the plugin marker URL, scaffold against the test tag, delete the tags. Unverified until then (Q222): the SDKMAN identifier in `jitpack.yml`, that `VERSION` is the tag, the artifact naming of a multi-module build, the marker. Other owner items: LICENSE (Q221), `pluginVersion` of the IntelliJ plugin follows `gokt.version` (Q229), Woodpecker step for the release scripts (Q230, P-05).
- Verification: `./gradlew releaseDryRun` green (also directly `bash scripts/release-dry-run.sh`); `bash scripts/github-release.sh v0.0.0-dry --dry-run`; `gofmt -l scripts` and `go vet scripts/goproxy-pack.go` clean; the gate `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` and `./gradlew -p gradle-plugin check` green.

## Completion note
- Date: 2026-12-03
- Summary: the owner pushed `rt/v0.2.0-alpha.1`, `bind/v0.2.0-alpha.1` and `v0.2.0-alpha.1` (all on `ad60586`, owner decision: a real alpha pre-release instead of a throwaway test tag). Verified from outside the checkout:
  - JitPack `build.log`: `BUILD SUCCESSFUL in 55s`, exit code 0; `VERSION` is the tag (artifacts at `v0.2.0-alpha.1`).
  - POMs of `cli`, `compiler-driver`, `compiler-frontend-bridge`, `compiler-backend`, `compiler-goast`, `gradle-plugin` served (HTTP 200) under `com.github.CaspianVahagn.gokotlin`; classes are Java 25 (major 69), the Gradle plugin Java 17 (major 61).
  - The plugin marker `io.github.caspianvahagn.gokotlin:io.github.caspianvahagn.gokotlin.gradle.plugin:v0.2.0-alpha.1` is served with its own group (Q222 answered).
  - `proxy.golang.org` serves `rt` and `bind` at `v0.2.0-alpha.1`; `go install github.com/CaspianVahagn/gokotlin/bind@v0.2.0-alpha.1` works.
  - Smoke test: `gokt init /tmp/jp-smoke --gokt-version v0.2.0-alpha.1`, `./gradlew goktRun --refresh-dependencies` prints `HELLO, GOKOTLIN`; the Gradle cache holds all six modules from JitPack, the Go module cache `rt@v0.2.0-alpha.1` from the proxy.
- Deviations: no throwaway test tag (the first JitPack build is the pre-release `v0.2.0-alpha.1`, docs/release.md). `sdk install java 25.0.5-tem` fails on JitPack ("not available"); the build still produced Java 25 classes because the Gradle toolchain provisions JDK 25 itself. The `sdk` lines are removed from `jitpack.yml` (takes effect from the next tag). `go install .../bind@` installs a binary named `bind`, not `gokt-bind` (docs/release.md corrected; the Gradle plugin builds its own copy).
- Findings: Q222 answered. Still open for the owner: LICENSE (Q221), IntelliJ `pluginVersion` lockstep (Q229), the GitHub Release of `v0.2.0-alpha.1` (`VERSION=v0.2.0-alpha.1 ./gradlew :cli:installDist`, `GH_TOKEN=... scripts/github-release.sh v0.2.0-alpha.1`).
- Verification: the checks above (curl of `build.log`, POMs and marker; `go list -m` against `proxy.golang.org`; `go install` in a temp `GOBIN`; scaffold + `goktRun`), all passed.
