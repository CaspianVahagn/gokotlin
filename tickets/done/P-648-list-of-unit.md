# P-648 · A list of `Unit`: `xs.map { println(it) }`, `xs.zipWithNext { a, b -> check(a) }`

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), after 0.20.0-alpha |
| Depends on | Q1056, Q1242 (`Unit?` has no Go type) |
| Route | research, then major |
| Spec | docs/dialect.md |

## Goal
A `Unit` as a type argument works, or the message names the cause and the way out.

## Evidence
gokt-physics PH-036, 2026-12-26: `error: unsupported: type kotlin.collections.MutableList`, which names neither `Unit` nor what to write instead. Valid Kotlin; common where a transform is used for its effect.

## Scope
- in: the message (`map` of a lambda without a result: use `forEach`); decide whether `Unit` as a type argument becomes `struct{}`, together with Q1056 and Q1242

## Acceptance criteria
- [x] Golden or diagnostic test with `map`, `zipWithNext`, `List<Unit>`, `Result<Unit>.getOrNull()`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-26.

**Cost of `struct{}`.** `Unit` as a type argument is `struct{}` since ADR-0003, and an operand of type `Unit` is already a statement and then the value `struct{}{}` (P-414). Only the element type of a list went another way (`TypeMapper.collectionType`), so a list of `Unit` was a small change: the element type, `println` and a string template of such an element, `rt.HashCode`. No ADR changed: this is the rule of ADR-0003 for one more type argument.

- `xs.map { println(it) }`, `zipWithNext`, `List<Unit>`, `MutableList<Unit>`, `awaitAll()` are `[]struct{}`.
- Not small, and so left as diagnostics: `Unit?` (with `Result<Unit>.getOrNull()`), a lambda without a value for a `() -> T`. New ticket P-662 with what they would need; Q1056 and Q1242 point to it.
- Not possible with `struct{}`: a map with `Unit` values, whose Go type is the one of a set (found here: its text was `[a]`); reported.
- The messages name `Unit`, `Unit?` or `Nothing` and what to write. `map` of a sequence with such a lambda was Go that does not compile, also in 0.20.0-alpha; reported.
- Goldens: `list_of_unit`, `list_of_unit_uses` (output of JVM Kotlin), `list_of_unit_suspend` (written by hand), `list_of_unit_unsupported`; `override_nullable_t_errors` has the longer message.

Verification: together with P-661, see there.
