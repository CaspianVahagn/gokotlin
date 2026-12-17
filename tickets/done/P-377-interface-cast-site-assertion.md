# P-377 · `is` / `as` / `as?` to a Kotlin interface still call `runtime.assertE2I2` (Q880, P-369 follow-up)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368 / P-369) |
| Depends on | P-369 |
| Route | major (codegen: statement-level lowering of type tests) |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 1), Q880 |

## Goal
A type test or cast to a Kotlin interface target costs Go's per-site cached assertion, as a class target already does after P-369.

## Scope
- in: `x is I`, `x as I`, `x as? I` where `I` is a Kotlin (or Go) interface and the target is not a type parameter or `ByteArray`. P-369 made `rt.Is` / `As` / `AsOrNil` inlinable, but instantiated through a generic shape an interface target still goes `runtime.assertE2I2` -> `getitab` -> `itabTableType.find`. Options: emit the comma-ok assertion at the site where the expression is a statement or a condition (`if _, ok := x.(I); ok`), hoist an `as` into a statement before its use, or a non-generic helper per interface in the output package. Pick by `-gcflags=-S` evidence.
- out: class targets (done in P-369), type-parameter targets (keep `IsView` ...).

## Acceptance criteria
- [x] golden `cast_interface_site` (with `.escape`): `is`, `as`, `as?` of an interface target as a condition, an expression and an argument; CCE / NPE messages unchanged.
- [x] `go build -gcflags=-S` of the golden: no `runtime.assertE2I2` / `getitab` call for the covered forms (quote in the completion note).
- [x] goktmark profile (idle machine): `itabTableType.find` share down from 1.5 % / 2.4 % (P-368 note), allocs unchanged. (sentinel 2026-12-17, see completion note; README rest -> P-384)
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
`rt.As` sits at inline cost 80 exactly (P-369 comment and `cast_inline.escape` pin): do not grow it.

## Completion note
- Date: 2026-12-17
- Summary: a test or cast to an interface (of the program, an open / abstract / sealed class, a non-generic Go interface) of an operand whose Go type is an interface (`Any` / `Any?`, or an interface that the target extends; a local, a regular parameter, a call or a field read) is Go's comma-ok assertion at the site. Evidence first (scratch module, Go 1.27.5, `go build -gcflags=-S`): the inlined `rt.Is[Shape](x)` / `rt.As[Shape](x, ..)` still `CALL runtime.assertE2I2(SB)` (shape `go.shape.interface { Area() int }`, the target comes from the dictionary), while `_, ok := x.(Shape)` at the site, also inside an inlined non-generic helper or an immediately called func literal, probes a per-site cache `main..typeAssert.N` and calls `runtime.typeAssert` only on a miss. Chosen form: statement level, no helper functions (a per-package helper would need a package-level file and name clash handling). Where:
  - condition (IrToGo `whenStmt` / `guarded` / `guardedElse`): `if _, _t1 := x.(I); _t1 && ... {`, `!_t1` for `!is`; the first conjunct whatever its operand, a later one when its operand cannot change (local `val`, parameter, P-378 stable property), as P-370 does for a narrowing test; else-if conditions too.
  - variable (IrToGo `variable` -> `siteDeclaration`): `_, b := x.(I)`, `i, _ := x.(I)`, `i, _t1 := x.(I)` + `if !_t1 { rt.CastFail(x, "I") }` (an operand Go cannot re-read is first `_t2 := x`); `val b = x !is I` is `_, _t1 := x.(I)` + `b := !_t1`.
  - anything else in a statement (argument, receiver, return value, string template, field / variable assignment, `throw`, the first condition of an `if` / `when`): `ExpressionToStatementLowering.hoistSites` moves the cast into a temporary before the statement (`val _t1 = x as I`, a `!is` as `!_t1` of `val _t1 = x is I`), which IrToGo then declares as above. Kotlin's order: `SiteScan` walks the statement in evaluation order and moves a cast only while nothing evaluated before it has an effect or may throw (reads, constants, field reads incl. default getters, tests, safe casts); a test or `as?` of a `val` / parameter moves from anywhere (no effect, cannot throw), also from a later operand of `&&` / `||`. Nested casts move inner first. Guaranteed casts (P-344) and top-level / enum-entry initializers are left alone.
  - `InterfaceSites.candidate` (new, `codegen/InterfaceSites.kt`) is the IR-only predicate shared by the lowering and IrToGo; IrToGo writes the site form only when the Go it made is the inlined `rt.Is` / `rt.As` / `rt.AsOrNil` of that interface (`rtAssertion`), so a folded test, a smart cast or a `View` helper keeps its form.
  - rt: `castFail` is exported as `rt.CastFail` (same body, `//go:noinline`); `rt.As` stays at inline cost 80 (`cast_inline.escape` passes). CCE / NPE texts unchanged (`casts_cce`, `cast_interface_site.out` is byte-identical to the output of the pre-change Go of the same case).
  - `-gcflags=-S` of golden `cast_interface_site` (`build/golden/golden/cast_interface_site`): `grep -c 'assertE2I2\|getitab'` = 0. Every covered function (`Cond`, `CondNot`, `CondProperty`, `CondElseIf`, `CondCall`, `IsValue`, `IsNotValue`, `AsValue`, `AsOrNilValue`, `AsReturn`, `AsOrNilReturn`, `AsCallOperand`, `AsArgument`, `IsArgument`, `AsReceiver`, `AsOrNilArgument`) has only the cached form, e.g. `IsValue`:
    ```
    0x0021 00033 (cast_interface_site.go:225)	MOVQ	main..typeAssert.7(SB), CX
    0x0046 00070 (cast_interface_site.go:225)	MOVQ	8(SI)(CX*1), R8
    0x004b 00075 (cast_interface_site.go:225)	CMPQ	R8, BX
    0x004e 00078 (cast_interface_site.go:225)	JEQ	103
    0x0059 00089 (cast_interface_site.go:225)	LEAQ	main..typeAssert.7(SB), AX
    0x0060 00096 (cast_interface_site.go:225)	CALL	runtime.typeAssert(SB)
    ```
    (the per-site cache `main..typeAssert.7` is probed inline; `runtime.typeAssert` runs only on a miss). Before (the same case compiled to the P-369 Go, `/tmp` copy): `CALL runtime.assertE2I2(SB)` from `rt/iface.go:19` (`Is`), `rt/iface.go:33` (`AsOrNil`) and `rt/cast.go:20` (`As`): 66 `CALL runtime.assertE2I2` (with the copies Go inlined into `main`), 0 after.
    The `.escape` pin `!go.shape.interface` checks that no rt helper is instantiated with an interface shape.
- Deviations from ticket/spec (+ ADR link): none from the ticket. Not covered (documented in docs/dialect.md, Casts table; they keep `rt.Is` / `rt.As`, correct but uncached): a cast after a call in the same statement (`f(g(), x as I)`), a later conjunct of an `if` whose operand may change (`a && h.varProp is I`), a cast nested in an `else if` or loop condition (also the `if` that P-243 splits off a chain), `while (x is I)`, a top-level property initializer, an operand that is an implicit cast or a type parameter, unrelated interfaces (Go rejects the assertion when no type can implement both; `n is Other` stays `rt.Is`). Golden `cast_interface_site_order` pins these and the order (the call's output comes before the CCE where the cast stays).
- Findings / open questions added to docs/open-questions.md: none. Q880 closed (moved to docs/close_questions.md).
- Verification: `goldenTest -Pcase=` with `-PupdateGolden` for the 90 goldens whose Go or name has a cast / smart cast / when (list in the major report), all PASS; 15 existing goldens changed output (`cast_inline`, `casts`, `casts_any_local`, `companion_supertype`, `go_iface_to_go_class_cast`, `iface_go_writer_direct_call`, `iface_nominal_type_tests`, `inheritance`, `inheritance_members`, `local_any_declared_type`, `map_custom_equals`, `sealed_open`, `smart_cast_if_else` (P-378), `smart_cast_type_assertion`, `user_iterable_interfaces`), each reviewed: the site forms above plus renumbered `_t<n>` after them. New goldens `cast_interface_site` (+ `.escape`), `cast_interface_site_order` PASS. `:compiler:backend:test` green; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` green. Full gate: sentinel.
- goktmark profile criterion: Sentinel measurement 2026-12-17 (P-374, P-375, P-377, P-378 together, after merge; baloo running, otherwise idle): goktmark built with v0.12.0-alpha (A, 4f4c988c) and with the tree (B), `scripts/bench.sh` defaults, order A B B A, raw numbers in goktmark `results/throughput-p377-*`. Medians gokotlin ns/op `_data.md` 6331396 -> 6205924 (-2.0 %), README `-gfm` 3646730 -> 3685250 (+1.1 %, noise); goldmark/gokotlin ratio 0.82 -> 0.86 and 0.83 -> 0.82; allocs/op unchanged (10828, 5903). Parity 2140/0 with the tree build. `build/prof` cpu profile (1500x, tree rt): `runtime.(*itabTableType).find` no longer in the `_data.md` profile (was 1.5 %; `getitab` 0.55 % cum), README `-gfm` 1.51 % (was 2.4 %). The rest on README is `rt.As[InlineRejecter](ip, ...)` in `parser.allReject` (`ip as InlineRejecter` of an `InlineParser`: unrelated interfaces, a known limit; follow-up P-384) and `runtime.typeAssert` misses of polymorphic sites in `parseBlock`.
