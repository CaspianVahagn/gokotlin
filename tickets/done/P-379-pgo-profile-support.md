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
- [x] research note with the measured gain on goktmark (both inputs) and gokt-realword.
- [x] phase 2 only if phase 1 shows a gain: e2e or golden-runner case that builds with a profile; `gen/` deterministic for the same profile.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Progress
- 2026-12-19: phase 1 completed on an idle machine (`docs/research/2026-12-pgo-goktmark.md`, section "Idle-machine measurement"): goktmark -4.9 % / -5.0 % ns/op (`_data.md` / README `-gfm`), gokt-realword no measurable gain (-3.0 % / -0.9 % / +3.1 %, inside the spread: SQLite and net/http dominate the profile), `go build` cold cache +6 %, one changed file +7 % (0.2 to 0.3 s), binary +3 to +4 %. Phase 2 recommended as an opt-in (`gokt.yaml` key, `--pgo=<file|off>`, copy to `gen/cmd/<app>/default.pgo`); not implemented, ticket stays open.

## Owner decision 2026-12-19: phase 2 with `--prod` (ADR-0057 accepted)
Phase 2 is built in the shape of ADR-0057 "Shape": `gokt build --prod` (also `run --prod`, `test --prod`), a `prod:` section in `gokt.yaml` with `pgo: <file>`, `--pgo=<file|off>` (dev and prod), Gradle task `goktBuildProd`; the profile is copied to `gen/cmd/<app>/default.pgo`; the mode and the profile bytes are part of the build digest (`build/gokt/last-build`) and the plugin's up-to-date key; `gen/` deterministic per mode. In this first version `--prod` only applies the profile; the closed world is P-401 (parked).

## Completion note (phase 2, 2026-12-19)

Built in the shape of ADR-0057 "Shape" (profile only; the closed world stays P-401).

- `gokt.yaml`: `prod:` / `pgo: <file>` (relative to the project, `..` allowed, no absolute path) in all three readers (`GoktYaml` of the launcher, `ProjectConfig` of the driver and of the plugin; `KEYS` lists `prod.pgo`). Decision: no top-level `pgo` key (ADR-0057's sample comment amended); a plain build takes `--pgo=<file>`, and a dev build never reads `prod.pgo`, so a missing file stops only a `--prod` build, as `gokt.yaml:<line>: prod.pgo: no profile file '<path>' (relative to the project <root>)`.
- Options (`build`, `run`, `test`; both command tables and `launcher/testdata/command-table.txt`): `--prod`, `--pgo=<file|off>` (a file relative to the working directory; `off` beats `prod.pgo`). `--prod` with `--export-check` is a usage error (exit 2); `export` has no such option. `--prod` without a profile builds as dev and says so.
- `NativeBuild.kt` `applyProfile`: after a successful compile the profile is copied to `gen/cmd/<dir>/default.pgo` for every directory below `gen/cmd` (one profile per project, shared); without a profile an existing `default.pgo` is removed. The JVM compile is untouched (no compile request field).
- Digest (`NoopBuild.kt`): new part `prod` = `mode=prod|dev pgo=<sha256 of the profile bytes>|none` (`prodDigestPart`), `BUILD_DIGEST_FORMAT` 5 to 6; `gen/` (profile included) is recorded in `last-build` after the copy, so prod after dev, dev after prod, an edited profile and a deleted `default.pgo` each build again.
- Gradle: task `goktBuildProd` (`GoktBuildProdTask`, cacheable, `--prod`, profile as `@InputFile @Optional`; a missing file is left to gokt for its message at `gokt.yaml`).
- Tests: launcher `NoopBuildTest` (flags, digest part, profile resolution, `applyProfile`), `GoktYamlTest`; driver `ProjectConfigTest`; e2e `prod_pgo` (`E2eRunner.prodStep`: no `default.pgo` after dev, copied by `--prod`, `go version -m` shows `-pgo=.../default.pgo`, up to date twice, removed by dev, `--pgo=<file>`, `--pgo=off`, `--prod --export-check` exit 2; profile `profiles/cpu.pgo` collected from the program's own `main` with `runtime/pprof`, 1.3 KB); TestKit `goktBuildProd copies the profile ...`.
- Docs: `docs/dialect.md` ("`gokt build` / `gokt run`"), docs site `start/commands` (flags, new section "Release builds and PGO"), `start/project-layout`, `start/ide` (task table), `reference/agents`; CHANGELOG `## Unreleased` / New. Site not published (sentinel runs `pnpm run publish` at batch end).
- Verification: see the scout report (`:cli:test` LauncherTableTest, `:compiler:driver:test` ProjectConfigTest, `launcherCheck`, `-p gradle-plugin check`, `e2eTest` prod_pgo, library_dependency, build_tags).
