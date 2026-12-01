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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
