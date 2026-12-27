# P-742 · Silently wrong: `is Comparable<*>` in a `when` is true for every value

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/adr/0068-any-pass-through-not-type-guessing.md (points 3, 4), docs/dialect.md (Casts) |

## Goal
The `when` branch is the diagnostic that `x is Comparable<*>` is outside a `when`.

## Evidence
Found by P-743. `fun g(x: Any) = when (x) { is Comparable<*> -> "c"; else -> "?" }` compiles to `case any:`, so `g(listOf(1))` is `c`; JVM Kotlin `?`. The type switch takes any target with a Go type, and that of `Comparable` is `any`.

## Scope
- in: `when` branches whose target Go type is `any` without being `Any`; check the other targets that a `when` takes and `is` refuses (an enum is right there, `case Color:`)
- out: supporting `is Comparable<*>`

## Acceptance criteria
- [x] Golden `.err`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- An `is Color` branch of an enum in a `when (x)` works, `x is Color` is refused (P-743): either support it with the same type assertion, or name the `when` in the message as a way out (sentinel, 2026-12-27).

## Completion note
- Date: 2026-12-27
- Summary: `exactCase` in `typeSwitchStmt` (`IrToGo.kt`): a `when` branch is the diagnostic where `case T:` would take more than `is T`: a target whose Go type is `any` without being `Any` (`Comparable<*>`, a generic interface with `*`, also a generic sealed sub-interface), an array (`is IntArray` was true for a `List<Int>`), `AutoCloseable` / `Closeable` (true for any class with a `close()`). The static type of the subject still decides where it is already the target. `switchOperand` gives Go an interface for a `String`, number, enum or value class subject (was Go that did not compile). The `if` form of a generic interface with `*` names Kotlin's terms (was `instanceof to ..`). The enum message names the `when` as a way out.
- Deviations from ticket/spec: `x is Color` outside a `when` is not supported (ADR-0068 point 2 lists an enum); the message names the `when`.
- Findings / open questions added to docs/open-questions.md: Q1441 (`is ByteArray` of a `List<Byte>`), Q1442 (`is AutoCloseable`).
- Verification: goldens `when_type_targets` (output of JVM Kotlin, normal and `--prod`), `when_type_targets_wider`, `casts_unsupported` (message).
