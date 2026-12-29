# P-822 · `u.indices` of a `String` in a `var` is refused with a wrong message

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 or later |
| Depends on | P-814 |
| Route | major |
| Spec | docs/dialect.md (ranges) |

## Goal
`indices` of a `String` held in a `var` works at a call, as it does for a `val`.

```kotlin
fun main() { var u = "ab"; u += "c"; println(u.indices.fold(0) { a, x -> a + x + 1 }) } // JVM 6
```

Today: ``unsupported: operator `rangeTo` is not supported on `Int` and `Int`: this range is used as a value ...``. The program has no such range.

## Scope
- in: a `var`, a property, a call as the receiver of `indices`; the receiver is read once and before the other arguments (P-814)

## Acceptance criteria
- [ ] Golden, same output as the JVM, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-814 (2026-12-29); the same with 0.22.0-alpha.

## Completion note
