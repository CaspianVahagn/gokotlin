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
- [ ] golden with the shapes above for `Int?`, `String?`, an enum and a value class; output as Kotlin's
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
