# P-387 · Private property of an open class read through another instance (Q888)

| Field | Value |
|---|---|
| Stage / WP | post-POC (bug fix, found in P-380) |
| Depends on | — |
| Route | major (class model codegen) |
| Spec | Q888 in `docs/open-questions.md`; `GoNameRules.hasAccessorMethods`, ClassCodegen (open classes are Go interfaces, ADR-0002) |

## Goal
`open class B { private val n = 3; fun g(other: B) = other.n + n }` compiles: reading a private property of another instance of an open class reaches its struct.

## Scope
- in: reads and writes of a `private` property (any type, also a fixed-size table of P-380) through a value of the open class's interface type other than `this`.
- out: protected / internal members (already through accessors).

## Deliverables
- golden `open_class_private_other_instance` (`.kt`, `.go`, `.out`): read, write, compound assignment, a subclass instance passed as `other`.

## Acceptance criteria
- [x] golden as above, `go vet` clean, output equal to Kotlin semantics.
- [x] Q888 closed, CHANGELOG `### Fixed` entry.
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: sentinel at batch end).

## Notes
Options: an unexported accessor method on the interface (`n_()`), or an assertion to the base struct pointer through the existing self/base link. Pick the one that stays correct for subclasses defined in another package.

## Completion note
- Date: 2026-12-19
- Summary: option "base struct through the interface", as one unexported method per class instead of an accessor per property. The interface of an open (abstract, sealed) class gets `counterBase() *CounterBase` (after the marker), the struct implements it with `return c`, and a private property on another instance is `other.counterBase().n`.
  - `BaseReads` (new, `codegen/BaseReads.kt`): `viaBase(property, receiver)` = a private property of an open class stored in its field (no accessor methods, `GoNameRules.hasAccessorMethods`) at a use whose receiver is not `this` of that class (the dispatch receiver of a member or the class's own receiver, also when a lambda or an anonymous object captured it); `scan(files)` collects the classes that have such a use (default getter / setter calls and field accesses), in IR order. IrToGo passes the set to ClassCodegen (`baseReadClasses`).
  - `ClassCodegen.selector` (the one place reads, writes and field accesses of a property in a field are made): `recv.counterBase().field` when `viaBase`; a use that the scan did not see would be a diagnostic, not invalid Go. Declaration: the method in the interface and on the struct only for a class in the set, so open classes without such a use are byte-identical (81 open / abstract / sealed class goldens unchanged).
  - `GoNaming.baseAccessor(c)`: lower-cased class name + `Base`, from the same name as the marker; taken in the member scope of every open class (and so of its subclasses, which inherit the taken names) whether or not the method is emitted, as P-361 does for the marker, so a member's Go name depends on the declarations only (`private fun quietBase()` is `quietBase_2`).
  - Compound forms: `IrToGo.sameTarget` treats two base calls made by `selector` (identity set `ClassCodegen.isBaseCall`, lookups only) on the same receiver path as the same target, so `other.n += 10` / `other.n++` are `other.counterBase().n += 10` / `++` as for `c.n` (the call has no side effect and returns the same pointer).
  - Cross-package: a subclass of another Go package embeds `base.CounterBase`, and the unexported method of package `base` is promoted from it, so `*remote.Remote` and `*remote.RemoteMid` are `base.Counter` values (same mechanism as the marker `isCounter()`).
  - Golden `open_class_private_other_instance` (three packages, `.packages`): read, write, `+=`, `++`, fixed-size table element read / `+=` / whole-array use (`other.counterBase().bt[:]`), a subclass instance of another package as `other`, a subclass of an open subclass of another package, a nullable receiver (`other?.n`), a smart cast from `Any`, a lambda capturing `other`, the companion, a nested class, a type parameter bounded by the class (`[T Counter]`), a generic open class (`boxBase() *BoxBase[T]`), a sealed class, an open class that only reads through `this` (no method, reserved name). The `.out` was derived by hand from Kotlin semantics (no kotlinc in the environment).
  - Not reachable from Kotlin: a receiver typed as a subclass (`p.n` with `p: Plain` is Kotlin's "invisible (private in a supertype)"). Probed and dropped from the golden (pre-existing diagnostics, no invalid Go): `o.v` through `Box<*>` (star-projection diagnostic, ADR-0021), `this@Outer.n` in an `inner` class (inner classes unsupported); an anonymous object and a local class inside the class reading `o.n` compiled and ran correctly.
- Deviations from ticket/spec (+ ADR link): none. No ADR: ADR-0002's interface + struct pair is kept, one unexported synthetic method is added like the marker.
- Findings / open questions added to docs/open-questions.md: none.
- Verification: `goldenTest -Pcase=open_class_private_other_instance` PASS (gofmt, vet, golden `.go`, stdout); `goldenTest -Pcase=<c>` for all 81 goldens whose `.kt` declares an open / abstract / sealed class (incl. `inheritance`, `inheritance_members`, `protected_cross_package`, `generics_open`, `sealed_open`, `export_inherit`, `fixed_size_array_table`, `go_iface_open`, `exception_super_expression`): 81 PASS, no `.go` changed. `:compiler:backend:test` green. Docs: `docs/dialect.md` "Inheritance and its cost" row; the docs site page `decisions/classes-and-inheritance.mdx` and publish: sentinel at batch end. Full gate (incl. goktmark): sentinel.
