# P-476 · Evaluation order: a field read before an earlier call, a value changed through `ptr`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-473 |
| Route | major |
| Spec | docs/dialect.md (evaluation order), ADR-0059 |

## Goal
The arguments of a call have the values that Kotlin's order, left to right, gives them.

## Evidence (also 0.18.0-alpha, silently wrong)
- Q1170: `f(e(a), a.x, g(a))` reads `a.x` before it calls `e(a)`: prints `1/0/11`, Kotlin `1/1/11`. `operands` in `ExpressionToStatementLowering` copies the read and leaves the earlier call in place.
- Q1172: with `inline fun <T> late(x: T, block: () -> Unit): T`, `late(n) { sscan("42", ptr(n)) }` returns 42, Kotlin gives 1. Pointer-receiver methods of a Go value have the same problem.

## Scope
- in: when an operand is copied to a temporary, every earlier operand that runs code is evaluated before it (or the copy is not needed)
- in: a local whose address is taken is a shared variable for the "is it stable" test of the inliner's arguments
- out: more or fewer temporaries where the order is right already

## Acceptance criteria
- [ ] golden for both cases and their variants (constructor, method receiver, template, vararg, named arguments, `&&`, an element read, a Go call)
- [ ] temporaries per project before and after; the increase is explained
- [ ] Q1170, Q1172 moved to `docs/close_questions.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
