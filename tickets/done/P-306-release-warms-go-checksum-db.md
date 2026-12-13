# P-306 · Release warms `proxy.golang.org` and `sum.golang.org` for every module path; hint names the checksum database (GK-114)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, v0.8.0-alpha) |
| Depends on | — (related: P-89, P-95, ADR-0037) |
| Route | scout |
| Spec | docs/release.md, scripts/ |

## Goal
The first `gokt build` after a release does not fail with `sum.golang.org ... 404 Not Found ... unknown revision` for `github.com/CaspianVahagn/gokotlin@vX`.

## Scope
- in: a release step (in `scripts/`, called after the tags are pushed, next to `jitpack-prewarm.sh`) that requests `https://proxy.golang.org/<path>/@v/<tag>.info` and `https://sum.golang.org/lookup/<path>@<tag>` for every module path `go install` touches: the repository root (P-89: `go install .../bind@v` checks the root prefix), `rt`, `bind`, `gokt`, and waits until each answers 200 (timeout as the JitPack script); `docs/release.md` lists it
- in: `gokt` (launcher `Delegate.kt` `ensureBind`, JVM `BindSetup.kt`): when `go install` fails with a checksum-database 404 / `unknown revision` of a gokotlin module, the hint says the release is not indexed yet and names `GONOSUMDB=github.com/CaspianVahagn/gokotlin GOPROXY=direct` (today it talks about a missing network)
- out: the tag scheme itself (P-95)

## Acceptance criteria
- [x] script runs against the current tag (`v0.8.0-alpha`) and reports each path 200; it fails with a clear line on a non-200
- [x] unit test of the hint classifier with the recorded GK-114 output
- [x] `docs/release.md`; `launcherSync`, `launcherCheck`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Transient (resolved by itself within the hour), but every user of a fresh release hits it. Not reproducible now: the indexes know v0.8.0-alpha.

## Completion note
- Date: 2026-12-13
- Summary: `scripts/goproxy-prewarm.sh vX.Y.Z [timeoutSeconds]` requests `proxy.golang.org/<path>/@v/<tag>.info` and `sum.golang.org/lookup/<path>@<tag>` for the root, `rt`, `bind` and `gokt` (case-encoded `!caspian!vahagn`), waits until each is 200 and fails with a clear line otherwise; `docs/release.md` step 6 and the flow diagram list it. The hint: `releaseNotIndexed` / `indexHint` (launcher `Delegate.kt`, JVM `BindSetup.kt`) classify the output of a failed `go install` (a gokotlin module path, `sum.golang.org` or `verifying module`, `404` or `unknown revision`) and name `GONOSUMDB=github.com/CaspianVahagn/gokotlin GOPROXY=direct`, before the offline hint.
- Deviations: the ticket holds no recorded GK-114 output; the test uses the output Go prints for this failure, reconstructed from the ticket's wording.
- Findings: none.
- Tests: launcher `ToolchainTest` (classifier), `BindSetupTest` (JVM copy).
- Verification: `bash -n` and a run against `v0.8.0-alpha` (all 8 URLs 200; `v9.9.9` with timeout 0 exits 1 with the line), `launcherSync`, `launcherCheck`, `:cli:test --tests gokotlin.cli.BindSetupTest`.
