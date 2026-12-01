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

## Notes
- S3-03 reports the anonymous object as `unsupported: anonymous object ...` (IrToGo, origin `OBJECT_LITERAL`); this ticket replaces that.
- The struct needs a Go type name of its own: GoNaming has no entry for local classes yet, so the naming rule goes into `GoNames.kt` first.
