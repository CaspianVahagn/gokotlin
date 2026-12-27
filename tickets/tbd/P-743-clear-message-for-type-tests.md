# P-743 · A clear message for a type test or cast that is not supported

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/adr/0068-any-pass-through-not-type-guessing.md (point 3), docs/dialect.md (Casts) |

## Goal
The message says in Kotlin's terms what cannot be tested, why, and what to write instead.

## Evidence
`fun a(x: Any) = x is List<*>` is reported as `instanceof from kotlin.Any to kotlin.collections.List (the operand must be Any or an interface / open class of the user's code ..., the target a primitive, ...; S3-08)`: names of the compiler's IR, a ticket number, no way out. Source: `typeOperatorMessage` in `IrToGo.kt`.

Also (docs check, 2026-12-27): a test or `when` branch `is Pair<*, *>` of an `Any` is `unsupported: type kotlin.Pair`.

## Scope
- in: `is`, `!is`, `as`, `as?`, a `when` branch and a smart cast; the operator as written (`is`, not `instanceof`); its own reason and way out for a collection or array, an enum, a generic class with type arguments, an operand of a final type
- example: "`is List<*>` of an `Any`: a list has no type of its own at run time in Go. Give the parameter its type, or use a sealed interface for the kinds of value you expect"
- out: supporting more targets

## Acceptance criteria
- [ ] One golden `.err` case per kind of target; no ticket or question number and no IR name in these messages
- [ ] Each way out named in a message compiles (checked with a small program)
- [ ] `docs/dialect.md` and the docs site quote the new text
- [ ] Definition of Done (CLAUDE.md) satisfied
