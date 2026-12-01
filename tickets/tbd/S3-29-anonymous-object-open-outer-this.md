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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
