# P-349 · `Pair` / `Triple` results of non-inline functions are Go multiple results (ADR-0055 phase 3, MK-22)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, P-332 follow-up) |
| Depends on | P-332 (ADR-0055 accepted), P-331 (done) |
| Route | major (backend: signatures, call sites, returns) |
| Spec | ADR-0055 §2, ADR-0007, P-113 (`go_multi_override`: the return path), P-331 (`DestructuringLowering.scalarReplace`), `GoCalls.multiValue` (destructuring of a Go call) |
| Release | **0.11.0** (exported Go signatures change; Q811 may move it to an opt-in in 0.10.x) |

## Goal
`fun open(parent: Node, reader: Reader, pc: Context): Pair<Node, State>?` of an interface is `Open(...) (ast.Node, State)` in Go, and
`val (node, state) = bp.open(...) ?: continue` is `node, state := bp.Open(...); if node == nil { continue }`: no `rt.Pair` (goktmark: 1677 / 768 allocs per
conversion).

## Scope
- in:
  - The rule on the root declaration: a non-inline function, member or interface method whose declared result is `Pair<A, B>`, `Triple<A, B, C>` or nullable; overrides (also covariant ones) and implementations follow the root's Go results.
  - Returns: `return Pair(a, b)` / `a to b` / `Triple(...)` -> `return a, b`; any other tuple expression via a temporary; the exits of `if` / `when` / `try` / blocks; expression bodies.
  - Null: a component whose Kotlin type is a non-null class or interface of the program is the niche (`nil` means null); otherwise a trailing `ok bool` result. Decide and document which component is the niche (the first eligible one).
  - Call sites: destructuring (`a, b := f()`, `_` for unused components, `?: continue` / `?: return` on a nullable result), `.first` / `.second` reads, a call that keeps the pair (`rt.MakePair(f())` / `rt.MakeTriple`, nullable: built only when non-null), the result passed on as a `Pair` argument, `==`, string templates.
  - Function references `::f` / `obj::f` / `Type::f`: an adapter closure that builds the tuple (function types keep `*rt.Pair`).
  - `suspend` functions; `@Throws` functions (`(A, B, error)`) or reported with a clear message if left for later (then a follow-up ticket).
  - Export to Go: `gokt api-dump` shows the new results; a Go type implementing such a Kotlin interface works (e2e or golden with a Go-side implementation if the harness allows).
- out: inline functions (P-331), lambdas and function types, properties of type `Pair`, a generic `T` result, members that implement a Go method (P-113, unchanged), `Result<Pair>`.

## Acceptance criteria
- [x] goldens `pair_results` (top-level, member, interface with two implementations, covariant override, nullable with niche and with `ok`, `Triple`, generic `fun <A, B> f(): Pair<A, B>`, suspend), `pair_results_call_sites` (every call-site form above, function reference), with `.escape` files: no `&rt.Pair` / `&rt.Triple` where every caller destructures.
- [x] Equivalence: each `.out` equals the output of the same program before the change (the goldens' Kotlin compiled at the parent commit), evaluation order of the components kept.
- [x] Affected goldens reviewed (any golden with a non-inline `Pair` result: `pairs`, `pair_transforms`, `pairs_variance`, `go_multi_override` unchanged).
- [x] `docs/dialect.md` (Pair, Triple and destructuring; export to Go), docs site (`guide/`, `interop/` export), CHANGELOG (0.11.0 breaking: exported signatures).
- [ ] goktmark (sentinel): `BlockParser.open` unchanged in Kotlin; MK-22 rest closed; allocs/op measured (estimate −1677 / −768).
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Evidence: `docs/research/2026-12-p332-struct-values/after/shapes.go` (`BlockParser.Open`, `OpenBlocks`): 96 -> 0 allocs per 64 lines together with P-347's `[]Block`.
Pitfall: a root declaration in another Kotlin package or in a gokotlin library (ADR-0045) must give the same decision in every compilation (it depends on the declaration only).

## Completion note
- Date: 2026-12-17
- Summary: `PairResults` (backend, stateless) decides the Go result form on the root declarations (the members an override follows up to the ones that override nothing; they must agree): `Pair<A, B>` / `Triple<A, B, C>` results are `(A, B)` / `(A, B, C)`; a nullable one uses the niche (the first component whose Kotlin type is a non-null class, object or interface of the program or a gokotlin library, not a value class, enum, `fun interface`, stdlib or Go class), else a trailing `ok bool`. "Box canonical" as P-348: the expression form of a call stays the pair, `rt.MakePair[A, B](f())` / `rt.MakeTriple`, nullable `rt.MakePairNil1/2`, `rt.MakeTripleNil1/2/3`, `rt.MakePairOk`, `rt.MakeTripleOk` (new in rt, `TestMakePairResults`), so every existing use stays correct; the uses that need no pair read the results: `GoMultiResultLowering.rewritePair` groups `val (a, b) = f()` (with `_`, and the elvis of a nullable result that jumps: `?: continue` / `break` / `return` / `throw`) into `a, b := f()` plus `if n == nil` / `if !ok`; a call statement drops the results; `return g()` with the same Go results passes them on; `return Pair(a, b)` / `a to b` / `Triple(...)` / a `&rt.Pair{...}` literal (also the widening copy) / `null` are the values, any other pair is unpacked through a variable (`try` closures included). Signatures through `FileGen.signature` / `ClassCodegen.overriddenSignature` (interfaces, overrides, delegation, default methods, open-class self dispatch). References `::f`, `obj::f`, `Type::f` are adapters that make the pair; a bound receiver that can change is evaluated once. `ExpressionToStatementLowering` returns in branches for such functions.
- Deviations: a `@Throws` function keeps `(*rt.Pair[A, B], error)` (the ticket allowed reporting; keeping the pair breaks no program and changes the signature only once, in P-363, `tickets/tbd/P-363-throws-pair-results.md`). A covariant override is supported where the components keep the root's Go types (nullability: `Pair<Node, State>` of `Pair<Node, State>?`); one that narrows a component's Go type stays reported (it was before, as a covariant result), now with a message naming the component. Newly reported (compiled before): a member whose roots have different forms (`class Both : A, B<Pair<Int, Int>>`), golden `pair_results_unsupported`. Interop: `export_types` gained a Kotlin interface `Splitter` with pair results implemented by a Go type (`TestPairResultsImplementedByGo`); `consumer` / `export_api` regenerated (`gokt export`, `gokt api-dump`); e2e `gin_sqlite` Go test destructures `BlobRoundTrip`. `gokt/` regenerated by `launcherSync` (13 files: destructuring, `rt.MakePairOk` wrappers, temporaries renumbered). ADR-0055 "Phase 3 implemented" paragraph (no decision change).
- Findings: Q863 (P-348 Opt adapters evaluate a bound receiver at every call), Q864 (bridge for narrowing overrides and disagreeing roots), Q865 (goktmark allocs not measured, busy machine).
- Equivalence: the `.out` of `pair_results` and `pair_results_call_sites` were produced by the parent commit's compiler (`git stash push -- compiler rt`, goldenTest, `go run .`), then the new compiler gives byte-equal output; the 14 changed goldens changed `.go` only. The `.escape` pins fail on the parent commit's Go (each `!` line matched 2..7 times) and pass now.
- goktmark: built with this tree's `gokt-jvm build` (gen/ backed up and restored), `go vet ./gen/... && go build ./gen/...` pass against this tree's rt (`-modfile` with a replace; its go.mod pins rt v0.10.1-alpha, which lacks the new `Make*` helpers). Every `BlockParser.Open` is `(ast.Node, State)`; the call site `val opened = bp.open(...) ?: continue; opened.first` keeps `rt.MakePairNil1(...)`, which escape analysis keeps on the stack (`does not escape`). Allocs not measured (busy machine). Idle-machine command: `cd ~/development/gokotlin/goktmark && <tree>/cli/build/install/gokt/bin/gokt-jvm build && go test -run '^$' -bench . -benchmem -count 6 ./...` compared with the same at the parent commit.
- Verification: `goldenTest -Pcase=` `pair_results`, `pair_results_call_sites`, `pair_results_unsupported`, `pairs`, `pair_transforms`, `pairs_variance`, `go_multi_override` PASS; `:compiler:backend:test :compiler:driver:test` (NestedClassesLeakTest, LineCoverageTest with both new goldens) PASS; `interopTest` 9 passed; `e2eTest` 34 passed; `launcherSync` + `launcherCheck` OK; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` PASS; full `goldenTest` (no update) 607 passed, 0 failed; no `.out` changed.
