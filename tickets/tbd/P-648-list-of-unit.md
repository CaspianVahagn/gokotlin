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
- [ ] Golden or diagnostic test with `map`, `zipWithNext`, `List<Unit>`, `Result<Unit>.getOrNull()`
- [ ] Definition of Done (CLAUDE.md) satisfied
