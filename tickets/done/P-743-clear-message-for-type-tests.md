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

## Scope
- in: `is`, `!is`, `as`, `as?`, a `when` branch and a smart cast; the operator as written (`is`, not `instanceof`); its own reason and way out for a collection or array, an enum, a generic class with type arguments, an operand of a final type
- example: "`is List<*>` of an `Any`: a list has no type of its own at run time in Go. Give the parameter its type, or use a sealed interface for the kinds of value you expect"
- out: supporting more targets

## Acceptance criteria
- [x] One golden `.err` case per kind of target; no ticket or question number and no IR name in these messages
- [x] Each way out named in a message compiles (checked with a small program)
- [x] `docs/dialect.md` quotes the new text (the docs site: P-753)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `typeOperatorMessage` / `typeTestReason` in `IrToGo.kt`: the operator and the types as written, a reason and a way out per kind of target; a `when` branch without a Go type gives the same message (was `unsupported: type kotlin.collections.Set`). The Go-error, generic-Go-type and channel messages lost their ticket numbers. `Pair`, `Triple` and `Map.Entry` with `*` have a text of their own. No further targets.
- Deviations from ticket/spec: the docs site text is in the scout report (the site sources are shared by the lanes). A generic class of the program with type arguments is no case: it is supported.
- Findings: P-742 (`is Comparable<*>` in a `when` is always true).
- Verification: goldens `casts_unsupported`, `linked_map_unsupported`, `channel_direction_unsupported`, `go_iface_to_go_class_cast_unsupported`; the ways out compiled and compared with JVM Kotlin, normal and `--prod`.
