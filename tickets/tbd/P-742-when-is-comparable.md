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
- [ ] Golden `.err`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- An `is Color` branch of an enum in a `when (x)` works, `x is Color` is refused (P-743): either support it with the same type assertion, or name the `when` in the message as a way out (sentinel, 2026-12-27).
