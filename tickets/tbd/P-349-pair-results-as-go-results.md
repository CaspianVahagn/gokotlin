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
- [ ] goldens `pair_results` (top-level, member, interface with two implementations, covariant override, nullable with niche and with `ok`, `Triple`, generic `fun <A, B> f(): Pair<A, B>`, suspend), `pair_results_call_sites` (every call-site form above, function reference), with `.escape` files: no `&rt.Pair` / `&rt.Triple` where every caller destructures.
- [ ] Equivalence: each `.out` equals the output of the same program before the change (the goldens' Kotlin compiled at the parent commit), evaluation order of the components kept.
- [ ] Affected goldens reviewed (any golden with a non-inline `Pair` result: `pairs`, `pair_transforms`, `pairs_variance`, `go_multi_override` unchanged).
- [ ] `docs/dialect.md` (Pair, Triple and destructuring; export to Go), docs site (`guide/`, `interop/` export), CHANGELOG (0.11.0 breaking: exported signatures).
- [ ] goktmark (sentinel): `BlockParser.open` unchanged in Kotlin; MK-22 rest closed; allocs/op measured (estimate −1677 / −768).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Evidence: `docs/research/2026-12-p332-struct-values/after/shapes.go` (`BlockParser.Open`, `OpenBlocks`): 96 -> 0 allocs per 64 lines together with P-347's `[]Block`.
Pitfall: a root declaration in another Kotlin package or in a gokotlin library (ADR-0045) must give the same decision in every compilation (it depends on the declaration only).
