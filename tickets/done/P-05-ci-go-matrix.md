# P-05 · CI (Woodpecker, arm64)

| Field | Value |
|---|---|
| Stage / WP | S9 (plan), v0.2 release gate (ADR-0022) |
| Depends on | R-01; **owner decisions 1-5** below (runner capacity, secrets, step split) |
| Route | scout (was drone: the runner, cache and secret questions need owner input first) |
| Spec | ADR-0022 (CI row, Woodpecker consequences), docs/dev-setup.md, docs/release.md; docs/open-questions.md Q2 Q17 Q222 Q230 |

## Goal
A Woodpecker pipeline on the owner's linux/arm64 runners that runs the local gate on every push and the slow checks nightly. The Go version matrix is split out as P-50.

## What the gate needs (read from the repository, 2026-12-03)
| Step | Command | Needs | Measured here (amd64, 16 threads) |
|---|---|---|---|
| JVM build + unit tests | `./gradlew build` (includes `:cli:test`, `compiler/*` tests) | JDK 25 (Temurin has linux/arm64), Gradle 9.5.0 wrapper, Maven Central for the Kotlin compiler (kotlin-compiler-embeddable) | not re-run; Gradle home on the dev machine is 9.9 GB (`~/.gradle`, mostly IDE and Kotlin artifacts) |
| Golden + debug cases | `./gradlew goldenTest` (249 cases) | Go 1.27.x, gofmt, Delve 1.27.x for the 5 debug cases (`tests/debug`) | **1 min 43 s** wall with `--rerun-tasks` (`time`), cases compile serially, Go steps run 4 in parallel; on a Pi with fewer cores expect several times that |
| e2e apps | `./gradlew e2eTest` (6 projects: `coroutine_fanout`, `gin_sqlite`, `http_server`, `io_writer`, `json`, `third_party`) | `GOPROXY=off`: every Go dependency (gin v1.12.0, `modernc.org/sqlite` v1.60.1, ... pure Go, no cgo) **must already be in the module cache** or the case is SKIP, which hides a broken CI; `go test -race` needs cgo and a C compiler on arm64 (`-race` is supported on linux/arm64, needs gcc) | not measured; one gin_sqlite `gokt build` is 8-12 s |
| CLI tests | `./gradlew :cli:test` | the installed distribution, `go` | part of `build` |
| Go modules | `(cd rt && go vet ./... && go test ./...)`, `(cd bind && go vet ./... && go test ./...)` | Go; `bind` tests run `go list` and need the module cache (Q17: `GOWORK=off`) | seconds |
| Gradle plugin | `./gradlew -p gradle-plugin check` (TestKit, standalone build, **not** in the root `check`) | JDK 25, network or populated Gradle cache, `go` | not measured |
| IntelliJ plugin | `./gradlew -p intellij-plugin check` (standalone, **not** in the root `check`) | downloads an IntelliJ Ultimate distribution (several GB, `platformVersion` property) or a local IDE (`-PplatformPath`); includes a scripted Delve test (needs `dlv`, `./gradlew :cli:installDist`) | not measured; the heaviest step by far |
| Release dry run | `scripts/release-dry-run.sh` (ADR-0028) | everything above + `mavenLocal` | not measured |

Findings:
- The per-push gate in ADR-0022 is `./gradlew check :cli:test e2eTest` plus the two Go checks. `check` already includes `goldenTest` (root `build.gradle.kts` line 191); the gradle-plugin and intellij-plugin builds are standalone and **are not covered** by that sentence: they need their own steps.
- The plan's e2e step silently SKIPs when a Go module is missing; a CI pipeline must fail on SKIP (add a `--strict` / env switch to the runner, tiny change, in scope here).
- Debug goldens (Delve) on linux/arm64 are untested; ADR-0022 expects platform differences in `//line` stepping. Record them as findings, do not hide them behind a skip without a Q row.
- The local Go is `go1.27.2-X:nodwarf5` (Q9): a CI Go from the official arm64 tarball is a plain 1.27.x, which has DWARF5. Delve 1.27.x handles both; re-check on the first green run.

## Scope
- in: `.woodpecker/gate.yaml` (per push and pull request): checkout, toolchain via mise (`mise install` resolves Temurin 25 and Gradle for arm64), `./gradlew build goldenTest e2eTest` split into steps so a failure names the part, Go checks of `rt` and `bind`, `gofmt -l` and `go vet` of `rt`/`bind`; Gradle home, Go module cache and Go build cache as Woodpecker cache volumes (or a plugin) so the second run is warm; module cache pre-populated with the e2e dependencies by a `go mod download` step with network (the e2e run itself stays `GOPROXY=off`); the e2e runner fails on SKIP when `CI=true`
- in: `.woodpecker/nightly.yaml` (cron): the standalone `gradle-plugin` check, the intellij-plugin check (if decision 3 says so), the release dry run
- in: release steps as Woodpecker steps (Q230: wrap `scripts/jitpack-prewarm.sh`, `scripts/github-release.sh` on a tag event, token from a secret mapped to `GH_TOKEN`); Q222 stays open until the owner pushes a test tag (the pipeline step is its vehicle)
- in: `docs/ci.md` (what runs where, cache layout, how to re-run), `docs/dev-setup.md` pointer
- out: the Go version matrix and the binding golden regeneration per Go version (P-50); IntelliJ GUI tests; publishing credentials in the repository; GitHub Actions (rejected, ADR-0022)

## Deliverables
- `.woodpecker/gate.yaml`, `.woodpecker/nightly.yaml`, `.woodpecker/release.yaml` (tag event); `tests/runner` strict-SKIP switch; `docs/ci.md`

## Acceptance criteria
- [ ] a push to master runs the gate on a linux/arm64 runner and is green (owner confirms: the agent cannot reach the runners); the run time and cache hit rate are recorded in the completion note. **Owner's live-run check.** Local reference timings are in `docs/ci.md`; the Pi numbers are not
- [x] a deliberately broken golden fails the pipeline; a missing e2e Go module fails (not skips) under `CI=true`. Verified with the pipeline's own step commands in a clean export of HEAD (not on Woodpecker), see the completion note
- [x] no secret value in the repository; secrets named in `docs/ci.md` (there are none: `docs/ci.md` says so)
- [x] Q2 and Q230 dispositioned; Q222 noted as "no pipeline step, first tag pending" (the ticket's own wording "pipeline step exists" does not apply: owner decision 4 b makes the release manual)
- [x] Definition of Done (CLAUDE.md) satisfied for this ticket (goldens green, `gofmt -l` and `go vet` clean, no codegen change, no dialect change; the runner's unit test covers the new switch)

## Open decisions (owner)

**Owner decisions 2026-12-03:** #2 = (a) per push: build, goldens, e2e, Go checks; nightly: the standalone plugin builds and the release dry run. #3 = (a) IntelliJ plugin tests stay local. #4 = **(b) release stays manual from the owner's machine during the alpha** (no `GH_TOKEN` on the runner; revisit with S8-16). **#1 (owner facts 2026-12-04): one Raspberry Pi 4 with 8 GB, a single runner** -> option (a) with the caps: Gradle `-Xmx2g`, Kotlin daemon `-Xmx2g`, `--max-workers=2`, one pipeline at a time; the Pi 4 is slower than a Pi 5, so measure the gate duration and move steps to nightly if a push run exceeds ~30 min. **#5: Woodpecker polls GitHub** (no public webhook): every push to `master` is picked up by polling, there are no fork PR builds, and no secrets are needed (release stays manual, #4).
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | Runner capacity (RAM, cores, disk) for the gate | (a) one Pi 5 (8 GB): Gradle daemon + Kotlin daemon (Q176: the all-modules IDE probe needs 4 GB) + Go; (b) a Pi with 16 GB or two runners; (c) a runner only for Go checks, JVM stays local | (a) is enough for `build goldenTest e2eTest` if the Gradle daemon is capped (`org.gradle.jvmargs=-Xmx2g`, `kotlin.daemon.jvmargs=-Xmx2g`, `--max-workers=2`) and the pipeline runs one job at a time; please tell me the actual Pi model and whether a second runner exists. The IntelliJ plugin step (decision 3) does not fit 8 GB comfortably |
| 2 | Which steps per push, which nightly | (a) per push: `build`, `goldenTest`, `e2eTest`, Go checks; nightly: the two standalone plugin builds, release dry run; (b) everything per push; (c) per push: only JVM build + goldens | (a): keeps push feedback short and the gate identical to `./gradlew check :cli:test e2eTest` + Go checks (ADR-0022), the heavy and network-bound builds nightly |
| 3 | IntelliJ plugin tests in CI | (a) not in CI, owner runs locally before a release; (b) nightly with a cached IDE distribution volume (several GB) | (a) until the runner has the disk and RAM (decision 1): the IDE download and test run is the single largest cost and its GUI checks are manual anyway (S8-09 pending user verification) |
| 4 | Secrets and where the release runs | (a) a tag event on the Pi runs `release.yaml`, secret `GH_TOKEN` (and nothing else: JitPack needs no token); (b) release stays manual from the owner's machine | (a) per ADR-0022 ("S8-10 runs from Woodpecker"); the secret is `GH_TOKEN` with `contents: write` only. Maven Central / Plugin Portal / Marketplace tokens are not needed during alpha (ADR-0028) |
| 5 | Woodpecker server and trigger | is the Woodpecker server reachable by GitHub webhooks (public URL), or does it poll? Forge: GitHub with the OAuth app already configured? | owner knowledge; the pipeline files are the same, but the trigger decides whether PR builds from forks run (recommend: do not run fork PRs with secrets) |

## Completion note (2026-12-04)

**Summary.** Woodpecker pipelines: `.woodpecker/gate.yaml` (push to `master` and manual: gofmt, rt, bind, build, goldens, e2e-modules, e2e with interop, launcher), `.woodpecker/nightly.yaml` (cron `nightly`: cli-install, the standalone gradle-plugin check, releaseDryRun), `.woodpecker/toolchain.sh` (pinned mise, `mise install`, Delve path). `docs/ci.md` (runner, cache volumes, secrets, step table, release decision, local timings). Strict SKIP in `tests/runner` (`StrictSkip.kt`, 13 unit tests in `StrictSkipTest.kt`, switch in both CLI entries). Pointer in `docs/dev-setup.md`. Open questions Q2, Q17, Q222, Q230, Q304 updated; Q390-Q399 added. No commits.

**Deviations.**
- No `.woodpecker/release.yaml` and no `GH_TOKEN`: owner decision 4 (b), release stays manual (`docs/ci.md`, `docs/release.md`). So Q222 is noted "no pipeline step, first tag pending" instead of "pipeline step exists", and Q230 is dispositioned as resolved (manual).
- `./gradlew build` already runs `goldenTest`, `interopTest` and `launcherCheck` (through `:tests:runner:check`), so the JVM step excludes them with `-x` and each runs once in its own step. `:cli:test` and `:stdlib:checkStdlib` run inside `build` (checked in the build log) and have no separate step.
- The caps are command-line flags of each Gradle call, not `gradle.properties` (verified: the Gradle daemon runs with `-Xmx2g`).
- Strict switch: `GOKT_STRICT_SKIP`, or `CI` set (Q391); applied in the CLI entries only, so the unit tests of `runAll` still see SKIP.
- Delve pinned to `v1.27.2` (the version Q3 measured).
- No ADR: ADR-0022 and the owner decisions cover the choices.

**Verification.** Runs were made in a clean export of HEAD `5fcf912` plus this ticket's nine files (`/tmp/gokt-ci/src`), not in the working tree, which two scouts were editing. The pipeline's own commands ran in order with `sh -e` and `CI=woodpecker`:

| Step | Exit | Time (first pass / rerun) |
|---|---|---|
| toolchain | 0 | 0.1 s / 0.2 s |
| gofmt | 0 | 0.0 s / 0.1 s |
| rt | 0 | 4.4 s / 0.5 s |
| bind | 0 | 3.2 s / 0.5 s |
| build | 0 | 206.1 s / 9.4 s |
| goldens | 0 (261 passed, 0 skipped) | 157.1 s / 168.8 s |
| e2e-modules | 0 | 1.3 s / 0.1 s |
| e2e (+ interop) | 0 (8 + 1 passed) | 59.4 s / 59.0 s |
| launcher | 0 | 79.1 s / 86.1 s |

- Gate rerun total 324.6 s. The first pass's goldens onward ran as a second invocation (the Delve PATH bug below), so its total is 510.7 s.
- Nightly: cli-install 0 (2.1 s), gradle-plugin 0 (284.2 s, 16 tests, 0 failures), release-dry-run 0 (48.5 s; prints `HELLO, GOKOTLIN` from both paths).
- Both YAML files parse with PyYAML (`safe_load`); `toolchain.sh` passes `sh -n`.
- Broken golden: one line appended to a committed expected `.go` in the export made the goldens step exit 1 with `args FAIL (golden diff)`.
- Missing e2e module: `GOMODCACHE` empty, `CI=woodpecker`: `gin_sqlite FAIL (strict skip)`, exit 1; without `CI`: `SKIP`, exit 0.
- Missing `dlv`: `fib` debug stage `FAIL (strict skip)` under `CI`, `SKIP` without.
- `./gradlew :tests:runner:test --tests gokotlin.tests.StrictSkipTest`: 13 tests, 0 failures.
- Mise bootstrap: the pinned installer (`MISE_VERSION=v2026.10.21`) installs mise 2026.10.21 into a scratch path; cold `mise install` 53.0 s (x86_64; arm64 not tested).
- Not run: anything on arm64 or on Woodpecker. The arm64 image and Delve on arm64 are unverified (Q392, Q394).

**Owner's live-run checks (criterion 1 and the Pi part of the timing):**
1. Make the cache directories (`docs/ci.md`), trust the repository for volumes, set `WOODPECKER_MAX_WORKFLOWS=1` on the agent, create the cron job `nightly`.
2. First push to `master`: record the wall time per step and the build step's `N executed, M from cache` line here; read `CI` in a step log (Q391); check the Delve result on arm64 (Q392); check the Kotlin daemon's heap in `ps` during an uncached build (Q393).
3. If a push run exceeds about 30 min, move goldens or the launcher check to nightly (owner decision 1, Q390).

**Findings added:** Q390-Q399. Rows updated: Q2, Q17, Q222, Q230, Q304.
