# P-358 · Escape regression guard: `.escape` pins for the rt helpers, per-project baseline of the escape report

| Field | Value |
|---|---|
| Stage / WP | post-POC (P-338 recommendation) |
| Depends on | P-338 (static part), P-331 (`.escape` stage) |
| Route | drone |
| Spec | docs/research/2026-12-alloc-leak-smells.md#recommendation-escape-budget-in-goldentest |

## Goal
The "no hidden allocation" guarantees of P-331 that are not pinned yet cannot regress unnoticed, without a brittle global budget.

## Scope
- in: `.escape` pins (stable across Go 1.26 and 1.27: check both) for `rt.NotNil` / `NotNilSlice` / `NotNilMap` (`!... escapes to heap` for the call site), `rt.Opt` boxing at a Go boundary, and a `Pair` that is destructured from a non-inline function once P-349 lands (pin written then).
- in: `scripts/gen-escape-report.sh` output of goktmark and gokt-realword, regenerated with the current compiler and rt, stored as `docs/research/escape-baseline-<project>.txt` (the table only, no sites); compared by the sentinel after a batch that touches lowerings. Informational, not part of `goldenTest` or `check`.
- out: a global per-golden budget (rejected in the P-338 note: goldens are `println`-heavy and the counts depend on the Go version).

## Deliverables
- new `tests/golden/<case>/<case>.escape` files (+ the golden programs), two baseline files, a line in `docs/research/2026-12-alloc-leak-smells.md` pointing at them.

## Acceptance criteria
- [ ] `./gradlew goldenTest` green with the new pins on Go 1.26 and 1.27; each pin fails when the helper is made to allocate (try once by hand).
- [ ] the baselines are reproducible: `scripts/gen-escape-report.sh <gen>` twice gives the same bytes.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
* `Pair` pin: waits for P-349 (`Pair` results of non-inline functions). Not written: the pin belongs to the commit that lands P-349 (`!` on the `rt.Pair` allocation of the destructured call).
* Go versions: go1.26.4 is in the module cache (`GOTOOLCHAIN=go1.26.4`, offline); the new golden passes on 1.26.4 and 1.27.5.
Run after a regeneration of the sample projects (genki's `gen/` was stale at P-338, realworld used rt v0.9.0-alpha).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-17
- Summary: new golden `tests/golden/escape_pins_rt_helpers/` (`.kt`, `.out`, `.go`, `.escape`). Pins: `NotNilSlice` (`sumBytes`, `firstOf`), `NotNilMap` (`lookup`, `hasKey`), `NotNilPtr` (`grow`, `!leaking param: xs` at 23:11), `rt.Some` / `rt.None` in `find` with `!moved to heap: s`, and the positive box `moved to heap: rt.v` at the function-type boundary of `applySeg` (D12). Class-reference `rt.NotNil` (`idOf`) is not pinned: its reflective nil test leaks the operand (Q804, open).
  Failure check (by hand): `rt/null.go` `NotNilSlice` temporarily stored `x` in a package-level `any`; the case failed with `escape analysis does not match escape_pins_rt_helpers.kt:9:15: p does not escape`. `rt/null.go` restored (git diff empty).
  Baselines: `docs/research/escape-baseline-gokt-realword.txt` (table only; two runs byte-identical). goktmark baseline NOT stored: the tree compiler rejects its sources (Q852); its `gen/` was restored from a copy after the failed builds (it is gitignored and was cleared by `gokt build`).
- Deviations from ticket/spec (+ ADR link): (1) goktmark regeneration blocked by a compiler error (Q852). (2) gokt-realword regenerated `gen/` needs `rt.TryImpl`, its go.mod pins rt v0.9.0-alpha (Q853). The baseline was built with `GOFLAGS=-modfile=<temp copy of go.mod>` carrying a `replace` to this tree's rt; the project's go.mod and sources are untouched. (3) Class-reference NotNil pin left out (Q804). (4) Pair pin deferred to P-349. No ADR.
- Findings / open questions added to docs/open-questions.md: Q852 (goktmark compile failure with the tree compiler), Q853 (realword rt pin older than the regenerated gen).
- Verification:
  - `mise exec -- ./gradlew goldenTest -Pcase=escape_pins_rt_helpers` (go1.27.5): PASS (stdout, escape).
  - `GOTOOLCHAIN=go1.26.4 mise exec -- ./gradlew goldenTest -Pcase=escape_pins_rt_helpers`: PASS.
  - `gofmt -l` on the generated `.go`: nothing; `go vet` on the generated package: clean.
  - `mise exec -- ./gradlew goldenTest` (full, go1.27.5): 598 passed, 0 failed, 0 skipped.
  - `scripts/gen-escape-report.sh gen` on gokt-realword, twice: byte-identical (`cmp`).
  - `mise exec -- ./gradlew :cli:installDist`: BUILD SUCCESSFUL.
