# P-87 · `bind cache hit|miss` lines on every build; misses on the second build

| Field | Value |
|---|---|
| Stage / WP | post-POC |
| Depends on | — |
| Route | drone |
| Spec | docs/spec (binding cache, S3) |

## Goal
A normal build prints no per-package `gokt: bind cache …` lines, and an unchanged second build hits the cache for every package.

## Scope
- in: print the lines only with a verbose flag / `GOKT_VERBOSE`; find why the second `./gradlew goktRun` of a fresh `gokt init` project still misses `io`, `iter`, `unicode` (all hit on the third run), and why `strings` is reported twice in one build.
- out: anything else in the binding cache.

## Notes
Seen in the v0.2.0-alpha.3 smoke test (golang:1.26 container, `gokt init demo && ./gradlew goktRun` three times). The goldens and `launcher-sync.sh` filter the lines today (`grep -v '^gokt: bind cache'`).

## Acceptance criteria
- [ ] default output of `gokt run` / `goktRun` has no `bind cache` lines; a verbose switch shows them
- [ ] second unchanged build: every package a cache hit (test)
- [ ] Definition of Done (CLAUDE.md) satisfied
