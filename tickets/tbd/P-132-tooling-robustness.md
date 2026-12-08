# P-132 · Tooling robustness: bind cache key, JDK refresh, --verbose, go.mod rewrites

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 |
| Depends on | — |
| Route | scout |
| Spec | docs/open-questions.md (Q204, Q353, Q355, Q356, Q422, Q423), CLAUDE.md Definition of Done |

## Goal
`gokt` never serves stale stubs after an upgrade, keeps its downloaded tools current, and explains what it does on request.

## Scope
- in: the binding cache key includes the `gokt-bind` version / hash (Q204, correctness: stale stubs after an upgrade); the downloaded JDK (`~/.gokt/jdk/temurin-25`) is checked against the latest Temurin 25 and refreshed by `gokt setup` / `gokt doctor --fix` (Q353); `gokt-bind` install path robust offline (Q355); project version read robustly from the plugin line (Q356); `go list -mod=mod` rewriting `go.mod` detected and reported (Q422); a `--verbose` flag equal to `GOKT_VERBOSE=1` (Q423), launcher and JVM CLI in sync
- out: Maven Central migration (S8-16)

## Acceptance criteria
- [ ] test: upgrading the `gokt-bind` version invalidates the cache (driver test)
- [ ] `gokt doctor` reports an outdated JDK; `--verbose` documented in `gokt --help` and `reference/`; `launcherSync`/`launcherCheck` green
- [ ] each listed Q row set to `resolved (P-132)`, `drop` with the documented reason, or split into a follow-up ticket
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
