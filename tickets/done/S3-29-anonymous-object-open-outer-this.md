# S3-29 · Anonymous objects reading `this` of an enclosing open class (S3-26 follow-up, Q123)

| Field | Value |
|---|---|
| Stage / WP | S3.3 follow-up (plan) |
| Depends on | S3-26 |
| Route | drone |
| Spec | docs/dialect.md#anonymous-objects-s3-17; docs/adr/0002-inheritance-lowering.md |

## Goal
An anonymous object inside a member of an `open`/`abstract` class can read `this` of that class (members, virtual calls), which S3-26 still reports.

## Scope
- in: the captured outer receiver of an open class: virtual calls go through the interface value (`self`), field reads through the struct pointer; decide whether the object captures both (`outer *XBase` + `outerSelf X`) or only the interface with accessors.
- out: named local classes.

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/AnonymousObjects.kt`, `codegen/ClassCodegen.kt`, `codegen/GoNames.kt`
- `tests/golden/objects_anonymous_capture.kt` extended, `objects_anonymous_unsupported.{kt,err}` updated

## Acceptance criteria
- [ ] an object in a member of an open class reads a property and calls an overridden method of the outer `this` (the subclass override runs)
- [ ] `./gradlew check :stdlib:checkStdlib` green; gofmt/vet clean
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
S3-26 completion note: in an open class `this` is the interface value `recv.self`, while a field access needs the struct pointer.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-01
- Summary: `this` of an enclosing open class is captured as the struct pointer `outer *ShapeBase` (`ClassCodegen.captureType`, from
  `readValue` via `receiverIdent`); field reads go through `outer.field` (`receiverExpr`, `capturedField`); `this` as a value and the virtual calls
  go through `outer.self` (`capturedRead`, so the override of a subclass runs). `AnonymousObjects.analyze` reports only the generic open class now.
  Golden `objects_anonymous_capture` extended (`Shape` / `Square`: `circle/shape`, `square/square`); `objects_anonymous_unsupported` is now the
  generic open class `Box<T>`. A virtual property read of an override was checked: `n.outer.self.Kind()`.
- Deviations from ticket/spec (+ ADR link): the object captures the struct pointer only, and the interface is `outer.self` (the ticket's
  "decide whether both" choice: one field is enough, `self` is set by the base constructor).
- Findings / open questions added to docs/open-questions.md: Q123 resolved; a generic open class stays reported (its struct has type parameters).
- Verification: `mise exec -- ./gradlew check :stdlib:checkStdlib` BUILD SUCCESSFUL (119 goldens); `goldenTest -Pcase=objects_anonymous_capture` and
  `-Pcase=objects_anonymous_unsupported` PASS.
