# S3-26 · Anonymous objects follow-ups: captured `var`, `this`, local functions, superclasses

| Field | Value |
|---|---|
| Stage / WP | S3.3 (follow-up) |
| Depends on | S3-17 |
| Route | scout |
| Spec | docs/dialect.md#anonymous-objects-s3-17 |

## Goal
Lift the four forms that S3-17 reports as unsupported (Q123): an anonymous object that reads a captured `var` of the enclosing function, that
reads `this` of an enclosing class, that calls a local function of the enclosing function, or that extends a class (`object : Base() { }`).

## Scope
- in: each form with its Go scheme; the `var` case needs a decision first (a pointer box shared by the object and the function, or a reported
  limit with a Go closure as the member of the struct); `this` needs the outer receiver as a field next to the captured values.
- out: named local classes (`class Local` in a function), which need the same lifting and are a separate ticket.

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/AnonymousObjects.kt` (the analysis), `codegen/ClassCodegen.kt` (fields, constructor)
- `tests/golden/objects_anonymous_unsupported.{kt,err}` updated for the forms that now compile

## Acceptance criteria
- [ ] each of the four forms compiles and runs, or stays reported with a `.kt` position and a decision in `docs/dialect.md`
- [ ] `./gradlew goldenTest` green; generated Go `gofmt`/`go vet` clean
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q123 (docs/open-questions.md). S3-17 lifts the object to a package-level struct (`LocalObjectLowering`) and passes the captured values to its
constructor; the analysis is `AnonymousObjects.analyze`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
