# S3-06 · Inheritance (`open`/`abstract`/`override`/`super`) + ADR-0002

| Field | Value |
|---|---|
| Stage / WP | S3.6 (plan) |
| Depends on | S3-05 |
| Route | scout |
| Spec | docs/spec/04-type-system.md#inheritance-s3-06-adr-0002-candidate |

## Goal
Implement open/abstract classes with virtual dispatch via struct embedding plus a `self` interface field, and record the scheme in ADR-0002.

## Scope
- in: `open`/`abstract` classes, `override` members, `super.f()` (static call `x.ShapeBase.F()`), abstract members, constructor chaining to the base ctor, `protected` (unexported), `open` properties, `super<I>.f()` for interface defaults (S3-05), `is`/`as` against open classes and their `_vt` interface.
- in: `self` set by the most-derived constructor before any `init` block runs; final classes keep zero overhead (no `self`, no `_vt`).
- in: ADR must decide: `_vt` interface naming, how `is Shape` is checked, abstract member representation, calling virtual methods from base constructors.
- out: sealed hierarchies (S3-07); exceptions hierarchy use (S4-01); generic open classes (S3-13); multiple-class inheritance (not Kotlin).
- out: exported-API stability of base/derived Go types (S6).

## Deliverables
- `docs/adr/0002-inheritance-lowering.md` (new) – decision, alternatives (embedding vs composition vs vtable struct), consequences
- `tests/golden/inheritance.kt` + `.out` + `.go` (new) – virtual call from base-class method, super call, abstract class, 3-level chain, base ctor calling open method
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/InheritanceLowering.kt` (new) – `self` field, `_vt` interface, embedding, ctor ordering
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/ClassCodegen.kt` – extended for embedding
- `docs/dialect.md` – "Inheritance and its cost"

## Acceptance criteria
- [ ] virtual call from base-class method dispatches to the override: `open class A { open fun f()="A"; fun g()=f() }; class B: A() { override fun f()="B" }`; `B().g()` prints `B`
- [ ] `super.f()` emits a static call on the embedded base, no dynamic dispatch (no infinite recursion)
- [ ] abstract class cannot be instantiated; abstract members appear only in `_vt`
- [ ] `x is Shape` / `x as Shape` on open class value uses the ADR-decided check and passes for subclass instances
- [ ] open-class method call from base ctor sees derived override (Kotlin semantics), documented in dialect.md
- [ ] final classes in the same program emit no `self` field (asserted in `.go`)
- [ ] ADR-0002 exists and is linked from dialect.md
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Go embedding promotes methods but is NOT virtual: all base-class bodies must call `b.self.M()` for open members.
- `self` must be the most-derived pointer: each constructor level assigns it only if unset, or derived ctor sets it after allocating the whole struct.
- Pitfall: typed-nil in `self` and in interface values (see S3-05 notes). Never copy structs: embedded base is a value field, take addresses only through the outer `*T`.
- Field name collisions between base and derived: Go shadows silently; mangle derived field (S1-10).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: open and abstract classes are a Go interface (the class name, the type of every Kotlin value) plus a struct `XBase` with a `self` field per open level; a final subclass embeds the base struct and stays one struct. Virtual calls from a base body go through `s.self.M()`, `super.f()` is `c.ShapeBase.F()`, `super<I>.f()` the package function of the interface default (`ClassCodegen.call`). Constructors are split into `NewX` (allocate, set every `self`, call init) and `initX` (runs the constructor on the allocated value), so a base initialiser that calls an open method reaches the override. `is` / `!is` / `as` / `as?` / smart-cast implicit casts on classes and interfaces of the user's code (`IrToGo.typeOperator`, `rt.Is`, `rt.AsOrNil`). Property accessors of an open class are interface methods; `protected` is unexported; derived names that clash with a base member are mangled (`GoNaming.nameMembers` pre-fills the scope with the superclass's names). Files: `docs/adr/0002-inheritance-lowering.md`, `codegen/ClassCodegen.kt`, `codegen/GoNames.kt`, `TypeMapper.kt`, `IrToGo.kt`, `rt/iface.go`, goldens `inheritance`, `inheritance_members`, `inheritance_unsupported`.
- Deviations from ticket/spec (+ ADR link): no `lower/InheritanceLowering.kt`: `ClassLowering` already leaves the delegation and the initialiser statements in the right order, every decision is a printing decision in `ClassCodegen` / `GoNames` ([ADR-0002](../../docs/adr/0002-inheritance-lowering.md)). The interface is named like the class (`Shape`) and the struct `ShapeBase`, instead of the spec sketch `Shape_vt` / `ShapeBase`; one `self` per open level, not one at the root; an unexported marker method makes `is Shape` sound. Existing goldens changed only where their unsupported case became supported: `classes_unsupported` (open class replaced by a data class), `interfaces_unsupported` (`super<A>` moved into `inheritance`), `objects_unsupported` (message of `object Child : Base()`), and `DriverTest` (uses `sealed class` as its unsupported example).
- Findings / open questions added to docs/open-questions.md: Q95 (subclass fields read zero, not null, in a base initialiser), Q96 (`is` / `as` scope).
- Verification: `./gradlew check :stdlib:checkStdlib` (75/75 golden, JVM unit tests) green; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` green; goldens are gofmt / vet clean in the runner.
