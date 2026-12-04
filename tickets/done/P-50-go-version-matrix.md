# P-50 · Go minor-version matrix (split from P-05)

| Field | Value |
|---|---|
| Stage / WP | S9 (plan) |
| Depends on | P-05 (the pipeline exists); **owner decisions 1-2** below |
| Route | research → scout |
| Spec | docs/open-questions.md Q17 Q9; ADR-0022 ("The Go version matrix (P-05) runs in Woodpecker"); spec 06-go-interop.md (binding cache, `goVersion`) |

## Goal
Know which Go versions gokotlin supports, test them in CI, and regenerate the binding goldens per version so a Go upgrade is a reviewed diff, not a surprise.

## Findings that shape the ticket
- **`go 1.27` is the language line everywhere**: `rt/go.mod`, `bind/go.mod`, `go.work`, `cli/src/main/resources/init/templates/go.mod.tmpl`, every e2e `go.mod`. With `GOTOOLCHAIN=auto` (this machine's default) an older `go` binary **downloads 1.27** and runs it, so a matrix of `go1.26` over these files tests 1.27 N times. A real matrix needs `GOTOOLCHAIN=local` and a lower `go` line; the supported minimum is whatever `rt` and the generated code actually use (iterators, `for range int`, generic aliases, `min`/`max`, `slices`, `maps`, `sync.OnceValue`, `atomic.Pointer`...): unknown, to be found by bisection (step 1).
- Users inherit the minimum: `gokt init` writes `go 1.27`, and a user module that requires `rt` must have a `go` line >= `rt`'s.
- Q17: the binding goldens (`bind/testdata`, stdlib bindings) depend on the Go minor version because the standard library API changes per release; `cd bind && go test ./... -update` and review. A matrix needs one golden set per version (a `testdata/go1.26/` layout) or a "minimum version only" policy.
- The local toolchain is `go1.27.2-X:nodwarf5` (Q9); CI uses the official release.

## Scope
- in: step 1 (research, throwaway): find the lowest Go version that builds `rt`, `bind` and the generated goldens (download toolchains in `/tmp`, run `rt` tests and a golden sample); record in an ADR if the answer changes the `go` line
- in: `.woodpecker/matrix.yaml` (nightly, `matrix: GO_VERSION`), `GOTOOLCHAIN=local`, runs `rt`/`bind` tests, `goldenTest` (stdout-only cases) and e2e under each version
- in: per-version binding goldens, update procedure documented in `docs/ci.md`; the `bind` cache key keeps `goVersion` (already major.minor)
- in: the `go.mod` line decision applied (rt, templates, e2e)
- out: Go tip / release candidates (owner decision 2), Delve per version

## Acceptance criteria
- [x] the supported range is written in `docs/dev-setup.md` and `docs/dialect.md` (project requirements) and enforced by a check in `gokt build` ("Go 1.26 or newer required", Q17 follow-up)
- [x] matrix runs green on every listed version, or a Q row explains each exclusion
- [x] Q17 dispositioned; Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)

**Owner decisions 2026-12-03:** #1 = (b) the two newest Go minors (fallback (a) if `rt` needs 1.27-only API). #2 = (a) no tip / RC. #3 = (a) one binding golden set per supported minor.
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | Supported Go range | (a) only the current minor (1.27), matrix = patch levels; (b) the two newest minors (Go's own support policy), requires lowering the `go` line if step 1 allows it; (c) a wider range | (b): matches what Go users have installed, and the lowering is the point of the matrix. Fall back to (a) when step 1 shows `rt` needs 1.27-only API |
| 2 | Go tip / RC in the matrix | (a) no; (b) nightly allowed-to-fail | (a): the binding goldens would churn daily; add (b) only if the owner wants early warning of a Go change |
| 3 | Binding golden layout | (a) one `testdata` set per supported minor; (b) goldens for the newest minor only, older versions run the structural tests | (a) if range > 1: Q17 says a minor upgrade changes the output, so (b) would test less than it claims |

## Completion note (2026-12-04)

**Summary.** Supported range: Go 1.26 or newer, tested on the two newest minors (1.26 and 1.27); decision 1 (b) holds, the fallback (a) was not needed. Research (Go 1.26.11 from go.dev/dl, sha256 `9849f4e0...710ec` verified, unpacked in `/tmp/gokt-p50/go1.26.11`, `GOTOOLCHAIN=local`): `rt` and `bind` build, vet and pass with unchanged source, only the `go` line and the `go 1.27` strings of test modules had to move; generated goldens, e2e and interop pass on 1.26. ADR-0034 records the decision. Applied: `go 1.26` in `rt`, `bind` (`1.26.0`, written by the go command because `golang.org/x/tools` v0.53.0 needs it), `go.work` (`1.26.0`), `gokt/`, `launcher/`, the `gokt init` template, `DEFAULT_GO` of `gokt export`, the golden runner's and `GoBindings`' scratch modules, all `tests/{e2e,interop,cli,plugin}` modules, scripts and test fixtures. Check: `GoVersionCheck` (cli) makes `gokt build` print `gokt: Go 1.26 or newer required (found go1.25.4)...` and exit 1; `gokt doctor` (launcher, `gokt/` regenerated with `launcherSync`) and the Gradle plugin hint say the same. `.woodpecker/matrix.yaml` (cron `nightly`, `matrix: GO_VERSION` 1.26.11 and 1.27.2, `GOTOOLCHAIN=local`, steps toolchain, gofmt, rt, bind, goldens without Delve, e2e-modules, e2e). Binding goldens per minor: `bind/testdata/go1.26/`, `bind/testdata/go1.27/` (from the former `testdata/golden/`), `TestGolden` picks the set of the running Go and `TestGoldenDirSelection` pins the failure for an unsupported one. Docs: `docs/dev-setup.md`, `docs/dialect.md` ("Project requirements"), `README.md`, `docs/ci.md` ("Go version matrix", update procedure), `docs/export.md`, `docs/spec/00-decisions.md` T7, `CLAUDE.md`, ADR index. Q17 and Q305 resolved, Q294 annotated, Q9 mentioned in ci.md (no effect on the goldens), Q421 added.

**Deviations.**
- The goldens step of the matrix does not run the debug (Delve) cases: with Go 1.26 and Delve 1.27.2 two cases (`debugger_tour`, `fib`) fail on the transcript (`main.main() debugger_tour.kt:64` against the expected `./debugger_tour.kt:64`), Delve per version is out of scope in the ticket; the matrix image has no `dlv`, so the cases SKIP (not strict). The gate keeps running them on 1.27.
- `GoBindings` now rewrites its own scratch module `go.mod` (only when there is no project module) when the `go` line differs: a stale `build/golden/**/go.mod` with `go 1.27` made every Go-binding golden fail on 1.26 ("go.mod requires go >= 1.27").
- `StubFrontendTest` reads `bind/testdata/go1.27` (the directory `golden` is gone).
- `go 1.26.0` instead of `go 1.26` in `bind/go.mod`, `go.work`, `tests/e2e/gin_sqlite/go.mod` (dependency requirement, ADR-0034).

**Verification.** Local matrix reproduction with Go 1.26.11 first on PATH, `GOTOOLCHAIN=local`, no `dlv` (`GOPATH=/tmp/gokt-p50/gopath GOMODCACHE=<real cache>`), the commands of `matrix.yaml`: `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` pass; `(cd bind && gofmt -l . && go vet ./... && go test ./...)` pass (go1.26 set); `./gradlew goldenTest e2eTest interopTest --rerun-tasks`: goldens 303 passed, 0 failed, 2 skipped (the Delve cases), e2e 8 passed, interop 9 passed. With the default Go 1.27.2: rt and bind as above pass (go1.27 set), `./gradlew check e2eTest` BUILD SUCCESSFUL (goldens 305 passed, 0 skipped, interop 9, e2e 8, `GoVersionCheckTest` 3 tests, launcherCheck), `./gradlew :cli:installDist` and `./gradlew -p gradle-plugin check` BUILD SUCCESSFUL (16 plugin tests). **Not run:** the pipeline on the Pi (Q421); the owner's first nightly run records arm64 timings and confirms the `golang:1.26.11-bookworm` image.
