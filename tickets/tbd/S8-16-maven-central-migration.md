# S8-16 · Migrate the JVM artifacts from JitPack to Maven Central and the Gradle Plugin Portal (after alpha)

| Field | Value |
|---|---|
| Stage / WP | S8.7 (plan), after the alpha phase; owner decision 2026-12-03 |
| Depends on | S8-10; the owner declares the alpha phase finished ("all is fine") |
| Route | scout (plus owner steps) |
| Spec | docs/adr/0022-v02-tooling-scope-and-identifiers.md (JitPack amendment); docs/spec/00-decisions.md T22-T24; docs/release.md (from S8-10) |

## Goal
After alpha, the JVM artifacts are published to **Maven Central** as `io.github.caspianvahagn:<artifact>:X.Y.Z` and the Gradle plugin to the **Gradle Plugin Portal**, so a user build needs no extra repository and no `resolutionStrategy`. JitPack (S8-10) is the alpha channel only.

## Owner steps (before the implementation; accounts and keys are the owner's)
1. Sign in at https://central.sonatype.com with GitHub. The namespace `io.github.caspianvahagn` is verified automatically; otherwise create the temporary public verification repository the portal names, and delete it after verification.
2. Generate a user token (Account -> Generate User Token). Store it in `~/.gradle/gradle.properties` and as Woodpecker secrets `mavenCentralUsername` / `mavenCentralPassword`, never in the repository.
3. GPG signing key:
   - `gpg --full-generate-key` (RSA 4096);
   - publish the public key: `gpg --keyserver keyserver.ubuntu.com --send-keys <KEY_ID>`;
   - store the armored private key and its password as Woodpecker secrets `signingInMemoryKey` / `signingInMemoryKeyPassword`.
4. Sign in at https://plugins.gradle.org with GitHub and create an API key (`gradle.publish.key` / `gradle.publish.secret` as secrets). The first publication of `io.github.caspianvahagn.gokotlin` is reviewed once by hand.

## Scope
- in: publishing config: `com.vanniktech.maven.publish` (`publishToMavenCentral()`, `signAllPublications()`); POM name, description, URL, license, developer and SCM; sources and javadoc jars (Central requires them)
- in: Gradle plugin through `com.gradle.plugin-publish` to the Plugin Portal, depending on the Central artifacts
- in: the Woodpecker release step on a tag `vX.Y.Z`: publish, wait for Central validation, then the GitHub Release (S8-10 order otherwise unchanged)
- in: **migration for users.**
  - `gokt init` writes the Central/Portal form (no JitPack repository, no `resolutionStrategy`).
  - `docs/release.md` and `docs/ide.md` get a migration note: old coordinates `com.github.CaspianVahagn.gokotlin:<module>:vX.Y.Z` -> new `io.github.caspianvahagn:<artifact>:X.Y.Z`; drop `maven("https://jitpack.io")` and the `resolutionStrategy` block.
  - The release notes of the first Central release say so.
- in: version scheme check: JitPack versions are the tag (`vX.Y.Z`), Central versions have no `v` (`X.Y.Z`). Document it; Go tags keep `rt/vX.Y.Z` / `bind/vX.Y.Z`.
- in: decide whether JitPack builds of old tags stay usable (they do as long as JitPack keeps them) and say so in `docs/release.md`. No new JitPack releases after the switch.
- out: changing the Go module path or the Go release (unchanged); JetBrains Marketplace (own ticket)

## Acceptance criteria
- [ ] Dry run: `publishToMavenLocal` with the Central coordinates, signed artifacts plus sources and javadoc jars, and the POM validated (e.g. the vanniktech plugin's checks). A scaffold from `gokt init` resolves only from `mavenLocal()` / `mavenCentral()` / `gradlePluginPortal()`.
- [ ] The first real Central and Plugin Portal release is an owner step, recorded in the completion note, with the artifact URLs.
- [ ] ADR-0022 gets an amendment "Maven Central from version X.Y.Z"; T22 is updated; the JitPack amendment is marked superseded for new releases.
- [ ] No credentials in the repository (secrets only).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
- Owner decision 2026-12-03: "For the alpha phase JitPack only; when all is fine, migrate to Maven Central."
- Switching changes the Maven coordinates, so existing user builds need a one-time edit. Do it before a widely announced release.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
