# S3-18 · Member extensions in open classes, interfaces, enums; extension properties in classes

| Field | Value |
|---|---|
| Stage / WP | S3.10 follow-up (plan) |
| Depends on | S3-10, S3-06 |
| Route | scout |
| Spec | docs/spec/04-type-system.md#constraints |

## Goal
Lift the three cases that S3-10 reports as unsupported: a member extension in an open class, an interface or an enum, and an extension property declared
in a class.

## Scope
- in: a member extension of an open class is a method of the struct and of the virtual-method interface (ADR-0002), so a call through the interface value
  dispatches; a member extension in an interface is a default method (`shape_describe(self Shape, i int)`), overridable; a member extension property in a
  class is a getter (and setter) method with the receiver as the first parameter; a member extension in an enum.
- out: extensions on companion objects (S3-03 follow-up), generic receivers (S3-13), lambdas with receiver (S3-15).

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/ClassCodegen.kt` – lift the rejections in `supported`, `declareInterface`, `member`, and the
  extension property check at the member properties (`declareClass`).
- `tests/golden/extensions_members.kt` + `.out` + `.go` (new) – open class, interface default, member extension property.
- `docs/dialect.md` – "Extensions": remove the three items from "Not yet".

## Acceptance criteria
- [x] `open class A { fun Int.f() = .. }` and a subclass override: calls through `A` and through the subclass are dynamic (ADR-0002 shape)
- [x] `interface I { fun Int.g(): String = ... }` a default member extension, overridden by a class, called through `I`
- [x] a member extension property of a class: `val Int.label: String get() = ...` is a method call at the use site
- [x] `./gradlew goldenTest` green incl. new case; `gofmt -l` empty, `go vet` clean on generated Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- S3-10 keeps these as `unsupported` with the position. Its receiver naming (`receiverName`, [GoNames] `nameLocals`) and the signature with the receiver
  first are reused.
- The virtual-method set of an open class (`vmethods`) excludes extensions today (`ClassCodegen.virtualMember`); the question is whether an extension of an
  open class is virtual at all (Kotlin: extensions are statically dispatched by the receiver's static type, so probably a plain method on the struct).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: lifted the four rejections in `ClassCodegen` (`supported`, the extension-property check in `declare0`, and the exclusion of extensions in `virtualMember`; `declareInterface.member` needed no change, the extension receiver was already part of `host.signature` and of the S3-10 overload naming). A member extension is a method with the extension receiver as first parameter. Kotlin dispatches the dispatch receiver virtually, so an `open`/`override` member extension is part of the virtual interface and is called through `self` (`b.self.F(3)`); an interface default is the package function `fmt_g(self Fmt, i int)`. Extension properties of a class are getter/setter methods; enums get plain methods. Golden `extensions_members` (the `.out` proves that `Derived` overrides are reached from `Base.call()`).
- Deviations from ticket/spec (+ ADR link): the ticket Note guessed a plain struct method; Kotlin semantics make it virtual in the dispatch receiver, so it is in the virtual interface. No change to the ADR-0002 scheme, no addendum.
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew goldenTest -Pcase=extensions_members` PASS; LineCoverageTest incl. the new golden; full check below
