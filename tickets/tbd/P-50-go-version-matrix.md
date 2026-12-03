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
- [ ] the supported range is written in `docs/dev-setup.md` and `docs/dialect.md` (project requirements) and enforced by a check in `gokt build` ("Go 1.26 or newer required", Q17 follow-up)
- [ ] matrix runs green on every listed version, or a Q row explains each exclusion
- [ ] Q17 dispositioned; Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)

**Owner decisions 2026-12-03:** #1 = (b) the two newest Go minors (fallback (a) if `rt` needs 1.27-only API). #2 = (a) no tip / RC. #3 = (a) one binding golden set per supported minor.
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | Supported Go range | (a) only the current minor (1.27), matrix = patch levels; (b) the two newest minors (Go's own support policy), requires lowering the `go` line if step 1 allows it; (c) a wider range | (b): matches what Go users have installed, and the lowering is the point of the matrix. Fall back to (a) when step 1 shows `rt` needs 1.27-only API |
| 2 | Go tip / RC in the matrix | (a) no; (b) nightly allowed-to-fail | (a): the binding goldens would churn daily; add (b) only if the owner wants early warning of a Go change |
| 3 | Binding golden layout | (a) one `testdata` set per supported minor; (b) goldens for the newest minor only, older versions run the structural tests | (a) if range > 1: Q17 says a minor upgrade changes the output, so (b) would test less than it claims |
