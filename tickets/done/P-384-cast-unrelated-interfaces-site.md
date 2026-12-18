# P-384 · `x as I` between unrelated interfaces as the site assertion (P-377 follow-up)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from the P-377 measurement) |
| Depends on | P-377 |
| Route | major (codegen: `InterfaceSites.candidate`) |
| Spec | `tickets/done/P-377-interface-cast-site-assertion.md` (completion note, known limits), Q880 in `docs/close_questions.md` |

## Goal
A test or cast from one interface to another that is not its subtype (`ip as InlineRejecter` of an `InlineParser`) is Go's per-site assertion, like the
forms P-377 covers, wherever Go accepts the assertion.

## Scope
- in: `InterfaceSites.candidate` accepts an interface operand whose interface is not a supertype of the target when Go cannot reject the assertion: Go
  reports an "impossible type assertion" only when the two method sets have a method of the same Go name with different signatures. Decide from the
  Go method sets of both interfaces (names after mangling, D22), not from the Kotlin names.
- out: the other P-377 limits (casts after a call in the same statement, loop conditions, top-level initializers).

## Deliverables
- golden `cast_interface_site_unrelated` (with `.escape`): unrelated interfaces as `is`, `as`, `as?`; a pair with a conflicting method keeps `rt.As`.

## Acceptance criteria
- [x] golden as above; Go of the conflicting pair compiles.
- [x] goktmark: `parser.allReject` without `rt.As[InlineRejecter]`; README `-gfm` profile without `runtime.assertE2I2` (was 1.06 % cum, `itabTableType.find` 1.51 % flat after P-377).
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: sentinel at batch end).

## Notes
Measured by the sentinel on 2026-12-17 after merging P-377 (profile in the P-377 completion note).

## Completion note
- Date: 2026-12-18
- Summary: `is`, `!is`, `as`, `as?` between two Go interfaces that do not extend each other (program interfaces, open / abstract / sealed classes, binding stub interfaces, on either side) are the site assertion of P-377 wherever `go vet` accepts it.
  - `InterfaceSites.candidate` (IR, used by the lowering and IrToGo) accepts any two distinct interface classes (was: target a proper subtype of the operand's). The lowering cannot know Go names, so it moves such a cast into a temporary like any P-377 candidate; IrToGo decides.
  - IrToGo `siteCandidate` = `candidate` && `InterfaceSites.goAssertable`: an `Any` operand or a subtype target as before; otherwise `GoMethodSets.compatible(from, target)` (new, `codegen/InterfaceSites.kt`). It builds the Go method set of each interface the way ClassCodegen declares it: the marker (`names.marker`), own members by `names.method` (D22 casing, overload mangling, keyword escaping, P-345 twins of fake overrides in interfaces), stub methods by their `@GoName`, and the sets of the supertypes (embedded). A Go name in both sets is accepted only when every pair of members is the same declaration of a non-generic class, two markers, or two program declarations whose `signature()` types are equal (parameter names ignored); a stub method next to another declaration, a member of a generic interface or a generic member counts as a conflict; a supertype other than `Any` from Kotlin's stdlib (`Iterable`, `Comparable`, exceptions, whose Go methods come from rt), a generic class (erased interface methods), a class without a Go type (`names.hasType`, new, no import side effect) or a stub member that is no interface method make the set unknown, compatible with nothing. Boolean result, maps only looked up: deterministic.
  - A refused pair keeps `rt.Is` / `rt.As` / `rt.AsOrNil`; where the lowering moved the cast, the temporary is `_t1 := rt.As[Counted](s, "Counted")` in the same place (order kept: the lowering only moves a cast that may move).
  - `GuaranteedCasts` (P-344) treats the read of a compiler temporary `val` whose initializer is an `is` test as that test. Without it, moving `x is Rejecter` into `val _t1` (`if (!(x is Rejecter)) throw`, `x is Rejecter && (x as Rejecter).m()`) lost the proof of the later `x as Rejecter`, which became `rt.As` instead of `x.(Rejecter)` (seen in golden `smart_cast_type_assertion`; the same happened for P-377's `Any` operands). A user's `val b = x is S` is still not looked into.
  - Golden `cast_interface_site_unrelated` (+ `.escape`): `is` / `!is` / `as` / `as?` of unrelated program interfaces as condition, variable, argument, receiver, template, return, `allReject`'s loop shape; open class operand and target; methods of a common superinterface; same Go method declared twice (`Title() string`); conflicting pairs (`Size() int` / `Size() int64`, `Name() string` from a property / `Name() int`, a conflict through a superinterface, `Read(n int) int` / `io.Reader.Read`, a generic superinterface) keep rt and pass `go vet`; failing `as` (ClassCastException, NullPointerException for null) with unchanged texts; `io.Reader` / `io.ByteReader`. The `.out` was checked by hand against Kotlin semantics and is byte-identical to the output of the pre-change Go of the same case. `.escape` pins: no rt helper instantiated with the shapes of the accepted pairs (these pins fail on the pre-change Go), rt helpers kept for the conflicting ones.
- Deviations from ticket/spec (+ ADR link): none from the ticket. Additional change in `GuaranteedCasts` (above), needed so that the new temporaries do not turn proven casts into checked ones. Not covered (unchanged P-377 limits, documented): a cast after a call in the same statement, a later conjunct whose operand may change, casts nested in `else if` / loop conditions, top-level initializers; the conservative cases above keep rt.
- Findings / open questions added to docs/open-questions.md: Q886 (pre-existing: the narrowing `if`, the smart cast and the type switch write `x.(I)` for a conflicting pair without this check, `go vet` fails), Q887 (a cast in the condition of an `if` that is a returned value is not moved, also for `Any`).
- Verification: `goldenTest -Pcase=<c> -PupdateGolden` for the 183 goldens whose `.go` has `rt.Is[` / `rt.As[` / `rt.AsOrNil[` or whose `.kt` has `is X` / `as X` / `as? X` (incl. `cast_interface_site`, `cast_interface_site_order`, `smart_cast_property_subject`, `cast_interface_site_unrelated`), after the final change: 183 PASS. `.go` changed in 3 existing goldens: `cast_interface_site_order` (`Unrelated`: `_, _t1 := n.(Other)`; its comment updated), `go_iface_to_go_class_cast` (`WriterTo`: `_t1, _ := r.(io.WriterTo)`), `smart_cast_type_assertion` (site forms for `Shape` / `Rejecter`, guarded casts stay `x.(Rejecter)`, `_t<n>` renumbered in `NotLeaving`; comment of the negative cases updated). `:compiler:backend:test` green. goktmark with the tree compiler (`:cli:installDist`, `gokt-jvm build`, tree rt via `-modfile`): gofmt clean, `go vet ./gen/...` and `go build ./gen/...` clean; `allReject` is `_t1, _t2 := ip.(InlineRejecter)` + `rt.CastFail`; parity 2140/0. CPU profile of `BenchmarkReadmeGFM` (1500x, tree rt, one run on a busy machine): `allReject` no longer reaches `runtime.assertE2I2`; one sample (0.15 % cum, was 1.06 %) is left from an `rt.As` at a P-377-limit site (`ListParser` loop); `itabTableType.find` 1.67 % flat comes from `runtime.typeAssert` misses in `parseBlock` (polymorphic sites), not from this ticket's shape. A B B A benchmark: sentinel. goktmark `gen/`, `build/goktmark`, `results/parity.txt` restored. Full gate: sentinel.
