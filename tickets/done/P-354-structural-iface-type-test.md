# P-354 · **Silently wrong.** `is` / `as` of a Kotlin interface with the method set of another type is structural (Q834)

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-345 |
| Depends on | — |
| Route | major (type tests, interface codegen) |
| Spec | docs/dialect.md (type checks and casts, interfaces), S3-08 |

## Goal
`x is I` / `x as I` / `as? I` / `when (x) { is I -> }` for a Kotlin interface `I` answer as Kotlin does (nominal), also when `I`'s Go method set equals another type's.

## Problem
Go's type assertion is structural. Only sealed interfaces and open classes carry a marker method today. So `interface Deep : BufWriter` (no own members) makes `anon is Deep` `true` for every `BufWriter`, and a Kotlin interface over a Go interface whose methods are all direct (`interface S : fmt.Stringer`) is satisfied by Go values. Kotlin says `false` in both cases.

## Scope
- in: decide when a Kotlin interface needs a marker method (always? only when its method set equals another interface's / a Go interface's, computed per program?) and emit it on the interface and every implementer; type tests then use the marker. Measure the cost (one extra method per implementer; no allocs).
- out: Go-side `is` on stub interfaces (Go semantics are structural there, by design).

## Acceptance criteria
- [ ] golden `iface_nominal_type_test`: `object : BufWriter` is not `Deep`; a Go `*strings.Builder` is not `S : fmt.Stringer`; positive cases still true; `when` branches order-sensitive cases.
- [ ] no other golden output changes (Go diffs only: markers)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-345 (golden `iface_go_writer_direct_call` dropped the case to avoid locking in wrong output). Check how sealed interfaces emit their marker (ClassCodegen) and reuse it.

## Completion note (2026-12-17)
- Summary: every Kotlin interface of the program has an empty marker method that only its implementers have, as sealed interfaces and open classes already had: `IsNamed_()` when the interface's Go type is exported, `isNamed()` when it is not; a sealed interface keeps its unexported `isExpr()`. The interface declares it first in its method set (`ClassCodegen.declareInterface`), every implementer declares the markers of all interfaces its supertypes reach, directly or through superinterfaces, except those its superclass's struct already has (`interfaceMarkers`, generalised from `sealedMarkers`; `GoNaming.markedInterfaces`): classes, open / abstract classes (on `XBase`, promoted to subclasses), objects, anonymous objects, local classes, exceptions, delegating classes (`I by b`), enums, value classes, companion objects that implement interfaces (`companionValue`) and the func type of a `fun interface` (`samFuncDecls`). The member scope of an interface and of each implementer reserves the marker names, so a user member named like one is renamed. Type tests need no change: `rt.Is` / `rt.As` / `rt.AsOrNil` / type switch cases / narrowing assertions name the Go interface, which now carries the marker.
- Rule chosen and why: every interface (option a of the brief). A marker only for interfaces whose method set is another type's (no members of their own, or only Go-signature members) is unsound: `class Plain { fun label() }` satisfies `interface Named { fun label(): String }`, two interfaces with identical members accept each other's implementers, a `fun interface` lambda is any other `fun interface` with the same method, and Go values are open-ended (`*strings.Builder` has `Len() int` and `String() string`; the new golden shows all of them were `true`). A whole-program check cannot see Go values that reach an `Any` nor a library's consumers. Exported because an implementer in another Go package (another Kotlin package, a dependency, a Go type, ADR-0030) must be able to declare it; the trailing `_` keeps it apart from the getter `IsNamed()` of a property `isNamed`.
- Cost: one empty method per implementer and interface, no allocation, no extra work at a type assertion (Go's itab cache); binary size of three interface-heavy goldens: `user_iterable_interfaces` 3162976 -> 3167508 B, `fun_interface_sam_full` 2983394 -> 2987674 B, `interfaces` 3025395 -> 3025331 B.
- Deviations: the golden is `iface_nominal_type_tests`, not `iface_nominal_type_test`: Go treats a file `*_test.go` as a test file, so `go run` found no main package. A Go type that implements a Kotlin interface (ADR-0030 "open interfaces stay implementable from Go") must now declare the marker: ADR-0030 amendment P-354, `docs/dialect.md` (Interfaces, Inheritance table, Export to Go table, suspend export example), CHANGELOG Changed (breaking for Go implementers) and Fixed.
- Findings: Q861 (two exported interfaces with the same Go name in two Go packages share the marker name; narrow, accepted for now).
- Goldens: new `iface_nominal_type_tests` (a user member `IsNamed_` renamed `IsNamed_2`, an `object : BufWriter` is no `Deep`, a Go `*strings.Builder` is no `S : fmt.Stringer` and no `Sized`, identical-member interfaces, a class with the method only, two `fun interface`s, private interface, positive cases through a subinterface, an open class and subclass, object, value class, companion, delegate, enum, reified `isA<T>`, `filterIsInstance`, `when` branch order, `as?` null, `as` CCE, smart cast). 78 existing `.go` goldens change by markers only (interface marker line, implementer marker methods with their `//line`, and `//line` directives that the printer now writes or elides around them); no `.out` changed.
- Interop: `tests/interop` Go implementers (`export_types`, `export_inherit`, `export_naming`, `export_suspend`) declare the marker; `export_types` also tests that Kotlin's `is Named` is true for the Go type with the marker and false for one with the methods only; `consumer/lib` re-exported and `export_api/api.txt` re-dumped (the marker lines).
- Verification: `goldenTest -Pcase=iface_nominal_type_tests` PASS; full `goldenTest -PupdateGolden` 594 passed, 0 failed (only marker diffs, checked by a filter over the diff); `:compiler:backend:test` PASS; `:compiler:driver:test --tests NestedClassesLeakTest` PASS; `interopTest` 9 passed; `e2eTest -Pcase=test_fixtures` (the only e2e project with a Kotlin interface) PASS. `gokt/` not affected (the launcher declares no Kotlin interface), `launcherSync` not run.
