# P-478 · `var v = m["a"]; v = m["b"]!!` generates Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; Q1190, found in P-476, also in 0.18.0-alpha) |
| Depends on | P-476 |
| Route | scout |
| Spec | docs/dialect.md (nullable types) |

## Goal
A non-null value assigned to a nullable variable is boxed, whatever expression it comes from.

## Evidence
`val m = mapOf("a" to 1, "b" to 2); var v = m["a"]; v = m["b"]!!`: the Go assigns an `int` to a `*int`, `go build` rejects it. The compiler reports an internal error, nothing is silently wrong.

## Scope
- in: `x!!` of a map read, an element read, a call and a smart cast as the right side of an assignment to a local, a property, a field and an element of a nullable type; the same as a branch of `if` / `when` / `?:` / `try`
- out: evaluation order (P-476); Q1191 (integer division by zero before a later call)

## Acceptance criteria
- [x] golden with the shapes above for `Int?`, `String?`, an enum and a value class; output as Kotlin's
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-24. Cause: where the expected type is nullable, fir2ir gives the `CHECK_NOT_NULL` call the nullable type (`Int?`), so `exprAs` took the value for a box. The new lowering `lower/NotNullTypes.kt`, right after the full inliner, makes the type non-null; every consumer (assignment, field, element, branches, `try`) then boxes as for any non-null value.
Golden `nullable_assign_boxes` (`Int?`, `String?`, enum, value class; variable, property, top-level `var`, array and list element, `if` / `when` / `?:` / `try`, argument, return).
Deviations: none. Findings: Q1190 closed.
Verification: `goldenTest -Pcase=nullable_assign_boxes` pass; full gate with P-453.
