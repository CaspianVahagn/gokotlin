# S8-10 · Publishing: rt/bind tags, Maven Central, Gradle Plugin Portal, gokt binaries

| Field | Value |
|---|---|
| Stage / WP | S8.7 (plan), v0.2 tooling |
| Depends on | S8-05, S8-06, R-01 |
| Route | scout |
| Spec | docs/spec/00-decisions.md (identifiers from S8-05); gokotlin-implementation-plan.md §S8 (S8.7) |

## Goal
A user without this repository can create, build and run a gokotlin project from published artifacts only.

## Scope
- in: Go modules: tags `rt/vX.Y.Z` and `bind/vX.Y.Z` (subdirectory module tags) on the public repo; `go install <module>/bind@vX.Y.Z` works
- in: Maven Central (Sonatype Central Portal): compiler/driver jar and stdlib sources jar under the group ID from S8-05; signing; POM metadata
- in: Gradle Plugin Portal: the S8-06 plugin (`com.gradle.plugin-publish`), resolving the Central artifacts and the bind binary by version
- in: GitHub Release: `gokt` distribution (installDist zip; fat jar per S8.7), checksums; IntelliJ plugin zip if S8-09 is done (Marketplace later)
- in: `docs/release.md` (new): the release order (rt/bind tags → Central → Plugin Portal → GitHub Release), version lockstep, the Kotlin-upgrade
  checklist, the IntelliJ compatibility table (gokotlin version → tested IDE build) from docs/ide.md
- in: a dry-run mode (publish to a local repository / staging) usable without credentials, tested locally; CI only if S8-05 decides it
- out: native image of gokt (later), Homebrew/SDKMAN, JetBrains Marketplace publishing (own ticket)

## Deliverables
- publishing config in `build.gradle.kts` / `gradle-plugin/` / `cli/`; `docs/release.md` (new); `gokt init` defaults switched from `--local-rt` to published versions

## Acceptance criteria
- [ ] dry run: all artifacts published to a local Maven repository and a temp Go proxy dir; a scaffold (`gokt init`) builds against them with no checkout
- [ ] credentials and signing keys are read from the environment / Gradle properties, never committed
- [ ] `docs/release.md` complete; the first real release is a manual step recorded in its completion note (owner action)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- JitPack and GitHub Packages were considered and rejected (plugin resolution needs a resolutionStrategy workaround / packages need auth to read): record in the S8-05 ADR.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
