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
- out: Maven Central and Sonatype signing (owner decision 2026-12-03: JitPack instead).
- out: Gradle Plugin Portal. Revisit only if JitPack plugin resolution proves too awkward; the Portal may require dependencies hosted on Central, so verify that before choosing it.
- out: native image of gokt (later), Homebrew/SDKMAN, JetBrains Marketplace publishing (own ticket).

## Deliverables
- `jitpack.yml` (new)
- publishing config in `build.gradle.kts` / `gradle-plugin/` / `cli/`
- `docs/release.md` (new)
- `gokt init` defaults switched from `--local-rt` to published versions, with the JitPack repository and the plugin resolution

## Acceptance criteria
- [ ] Dry run: all JVM artifacts in `mavenLocal()` under the JitPack coordinates, and rt/bind in a temp Go proxy dir. A scaffold (`gokt init`) builds against them with no checkout.
- [ ] `jitpack.yml` builds on JitPack for a test tag, or the reason it cannot is recorded with the JitPack build log. The plugin resolves through JitPack, either via the marker or via the documented `resolutionStrategy`.
- [ ] Tokens (GitHub release upload) are read from the environment or Woodpecker secrets, never committed.
- [ ] `docs/release.md` is complete. The first real release is a manual owner step recorded in the completion note.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
- **JitPack trade-offs** (accepted by the owner 2026-12-03):
  - no account and no signing;
  - builds run from the tag on JitPack's servers, so the publish build must be reproducible there (JDK 25, possibly Go);
  - the first request is slow, hence pre-warming;
  - availability depends on the JitPack service;
  - the Maven group is `com.github.CaspianVahagn.gokotlin`. A custom group needs a DNS TXT record on a domain the owner controls, which `github.io` does not offer.
- The Gradle and IntelliJ plugin IDs stay `io.github.caspianvahagn.gokotlin` (T23). A plugin ID is independent of the Maven group.
- GitHub Packages stays rejected: reading packages needs authentication.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
