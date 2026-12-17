# P-361 · **Probably silently wrong.** `x is Box<*>` of a generic class tests the structural erased `BoxAny` interface (Q844)

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-354 |
| Depends on | P-354 |
| Route | major (type tests, generic class codegen) |
| Spec | docs/dialect.md (generics, type checks), ADR-0021 |

## Goal
`x is Box<*>` / `as Box<*>` / `when (x) { is Box<*> -> }` for a generic final or open class answer as Kotlin does (nominal).

## Problem
The erased `BoxAny` interface that the test uses is structural: any value whose type has the same erased members passes; for a class with no erased members the interface is empty and every value passes (found in P-354, not verified).

## Scope
- in: verify with a golden first; if wrong, give the erased interface a marker (the P-354 mechanism: `GoNames.marker`, `interfaceMarkers`) that only instantiations of `Box` declare.
- out: `is Source<*>` of a generic interface (unsupported, ADR-0021).

## Acceptance criteria
- [x] golden `generic_class_nominal_type_test`: a `Box<*>` test against an unrelated class with the same members, an empty generic class against `Any` values, positive cases (several instantiations), `when`, `as` CCE, `as?`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-17)
- Verified first: wrong, as Q844 suspected. Before the fix the new golden printed `other fake` for `kind(Fake())` (`class Fake { fun vAny(): Any? }` has the Go method `VAny() any` of `OtherAny`), `tag` for every value from `Tag<Int>()` to `listOf(1)` (the empty `TagAny`; `Node<*>`, `Res<*>` likewise), `true` for `(Rack(1) as Any) is Shelf<*>` (same erased members), `tag` for `castTag("tag")` (no `ClassCastException`), and `false` for `("leaf" as Any as? Node<*>) == null`.
- Summary: the erased interface `BoxAny` of a generic final, open, abstract or sealed class (ADR-0021) starts with the class's marker method (`GoNames.marker`, the unexported `isBox()`, P-354's naming); a final class declares `func (b *Box[T]) isBox() {}` next to its erased methods (`ClassCodegen.erasedInterface`), an open / abstract / sealed class has it on its struct already (and its virtual interface lists it once). Only instantiations of the class (and subclasses of an open one, through the embedded struct) have it, so `is` / `!is` / `as` / `as?` / `when` / `filterIsInstance` / reified `is T` of `Box<*>` are nominal. The marker name depends on the declaration only: the member scope of every erasable generic final class reserves it (`GoNaming`, as for open classes), whether or not the program star-projects the class, so a member's Go name is the same in every compilation (`private fun isBox()` is `isBox_2`).
- Deviations: the golden is `generic_class_nominal_type_tests`, not `generic_class_nominal_type_test` (Go treats `*_test.go` as a test file, as in P-354).
- Findings: Q862 (pre-existing: a reified `is T` folded to a constant leaves the argument's temporary unused, `go vet` fails; the golden passes values through an `Any`).
- Goldens: new `generic_class_nominal_type_tests` (`Box` / `Other` / `Fake` with the same erased member, empty `Tag<T>`, empty open `Node<T>` and subclasses `Leaf<T>`, `IntNode`, open `Shelf<T>` vs final `Rack<T>` with the same erased members, sealed `Res<T>`, data class `Duo<A, B>`, nested `Outer.Slot<T>`, a `when` over all of them, `is` over a list of 20 values incl. `String`, `Int`, `List`, `as` CCE, `as?`, `filterIsInstance`, reified `isA<Box<*>>`, a renamed user member `isBox`). Changed `.go` (markers only): `generics`, `star_projection` (the `isBox()` line and method; `isShelf()` / `isMark()` lines in the open classes' erased interfaces), `local_class` (`isPairsEntry()`). No `.out` changed.
- Verification: `goldenTest -Pcase=generic_class_nominal_type_tests` PASS; full `goldenTest` (no update) 602 passed, 3 failed (the three marker diffs above), then those three updated and PASS; `:compiler:backend:test :compiler:driver:test` PASS. `interopTest` not run: no interop / e2e / launcher source star-projects a generic class (no `BoxAny` there).
