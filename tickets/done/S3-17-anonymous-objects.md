# S3-17 · Anonymous objects `object : Iface { ... }`

| Field | Value |
|---|---|
| Stage / WP | S3.3 (plan) |
| Depends on | S3-03, S3-05 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#objects-enums-s3-03-s3-04 |

## Goal
Lower an anonymous object expression to a local struct type with the object's members plus one instance of it.

## Scope
- in: `object : Iface { override fun ... }` and `object { val x = 1 }` used as a value or in a local variable; each member a method of the local struct; the struct implements the interface through the S3-05 method set.
- out: captured locals of the enclosing function (closures over a struct field: decide in this ticket, then report if not possible); companion-like objects (S3-03).

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/ClassCodegen.kt` – the local struct and instance (today: unsupported diagnostic in `IrToGo.expr0` / `statement0`, `OBJECT_LITERAL` origin)
- `tests/golden/objects_anonymous.kt` + `.out` + `.go` (new)

## Acceptance criteria
- [ ] `val s: Shape = object : Shape { override fun area() = 2.0 }` compiles and `s.area()` prints the value
- [ ] the anonymous object's members can read the enclosing function's parameters, or the case is reported unsupported with a `.kt` position
- [ ] `tests/golden/objects.kt` / `objects_unsupported.kt` updated where they name the anonymous object as unsupported
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-01
- Summary: an anonymous object is lifted to a package-level struct by `LocalObjectLowering` (right after the inliner): the class moves to the file's declarations, is renamed after the enclosing declaration (`makeObj1`, `mainObj3`, counter per name, source order) and marked `GoktOrigins.ANONYMOUS_OBJECT`; the block is replaced by its constructor call. `codegen/AnonymousObjects.kt` analyses it (captured values, problems). `GoNaming` names the struct, its constructor, the members and one field per captured value (`captureFields`, with the members); `ClassCodegen` declares the fields, takes the captured values as trailing constructor parameters (`newcounterObj1(base int)`, stored in the struct literal), passes them at the use site, and reads them inside the members as `recv.field` (`capturedRead`). Objects nested in members are lifted too and the outer object captures what they capture.
- Deviations from ticket/spec: the ticket's suggested shape (package-level struct, generated name, fields for captures) is what was built; the lifting is a lowering rather than a `ClassCodegen` change because the class lowerings and `ExpressionToStatementLowering` never reach classes inside function bodies. Captured `var`, `this` of an enclosing class, local functions, and an object that extends a class are reported with a `.kt` position (not implemented): Q123, follow-up S3-26. No ADR: the shape is the ticket's own; the capture decision is in `docs/dialect.md` (Anonymous objects, S3-17).
- Findings / open questions added to docs/open-questions.md: Q123
- Golden changes: `objects_unsupported.kt/.err` lost the `anonymous()` function and its three diagnostics (the object compiles now). New goldens `objects_anonymous` (run + `.out`, in `LineCoverageTest`) and `objects_anonymous_unsupported` (diagnostics).
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=objects_anonymous` (PASS, gofmt/vet clean, `-PupdateGolden` read before accepting); `./gradlew check :stdlib:checkStdlib` (goldenTest 99 passed, 0 failed, unit tests in `compiler/driver` incl. `LineCoverageTest` pass, checkStdlib pass).

## Notes
- S3-03 reports the anonymous object as `unsupported: anonymous object ...` (IrToGo, origin `OBJECT_LITERAL`); this ticket replaces that.
- The struct needs a Go type name of its own: GoNaming has no entry for local classes yet, so the naming rule goes into `GoNames.kt` first.
