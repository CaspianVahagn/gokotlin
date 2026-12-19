# P-379 · Profile-guided optimisation: a `default.pgo` for gokotlin programs (measure on goktmark first)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, idea from the P-368 follow-up) |
| Depends on | — |
| Route | research -> scout (build / plugin plumbing) |
| Spec | Go PGO (`go build -pgo=auto`: `default.pgo` in the main package directory), `docs/research/2026-12-goktmark-cpu-profile.md` |

## Goal
A gokotlin program can be built with a CPU profile so that Go inlines hot calls past the budget and devirtualises hot interface calls.

## Scope
- in, phase 1 (research, no code): goktmark with a profile from `build/prof` (`-cpuprofile` of both bench inputs merged) copied to `gen/cmd/goktmark/default.pgo`; `scripts/bench.sh` A B B A against the build without it on an idle machine; `-gcflags=-m=2` count of PGO inlines / devirtualised calls. Result into a research note; stop here if the gain is under 3 %.
- in, phase 2: where the profile lives in a gokotlin project (e.g. `src/main/go/default.pgo` or a `gokt.yaml` key), `gokt build` / the Gradle plugin copy it into `gen/cmd/<app>/`, cache key of the build includes it, `gokt build --pgo=<file>`; docs (`guide/`, `reference/`).
- out: collecting profiles automatically.

## Acceptance criteria
- [ ] research note with the measured gain on goktmark (both inputs) and gokt-realword.
- [ ] phase 2 only if phase 1 shows a gain: e2e or golden-runner case that builds with a profile; `gen/` deterministic for the same profile.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Progress
- 2026-12-19: phase 1 completed on an idle machine (`docs/research/2026-12-pgo-goktmark.md`, section "Idle-machine measurement"): goktmark -4.9 % / -5.0 % ns/op (`_data.md` / README `-gfm`), gokt-realword no measurable gain (-3.0 % / -0.9 % / +3.1 %, inside the spread: SQLite and net/http dominate the profile), `go build` cold cache +6 %, one changed file +7 % (0.2 to 0.3 s), binary +3 to +4 %. Phase 2 recommended as an opt-in (`gokt.yaml` key, `--pgo=<file|off>`, copy to `gen/cmd/<app>/default.pgo`); not implemented, ticket stays open.
