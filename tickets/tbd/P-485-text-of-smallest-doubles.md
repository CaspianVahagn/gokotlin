# P-485 · **Silently wrong.** `println(4.9E-324)` prints `5.0E-324`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (numbers) |

## Goal
The text of every `Double` and `Float` is the text of JVM Kotlin.

## Evidence (Q1211)
Go's shortest text has one digit (`5e-324`), Java's `Double.toString` takes at least two and picks the closest: `4.9E-324`. The same is possible for other values whose shortest text has one digit (`2.0E-3` is fine, both agree).

## Scope
- in: `rt`'s text of `Double` and `Float` (println, templates, `toString`, `joinToString`, `StringBuilder.append`), constants folded by the compiler
- in: a comparison with the JVM over random bit patterns (some millions, both types), subnormals and powers of ten; the fix costs nothing for ordinary values (benchmark before and after)

## Acceptance criteria
- [ ] no difference in the comparison; rt unit test with the found cases
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
