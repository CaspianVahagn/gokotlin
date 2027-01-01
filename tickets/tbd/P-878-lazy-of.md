# P-878 · `lazyOf(x)`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.7 (proposed) |
| Depends on | P-874 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`lazyOf(3)` is a `Lazy<Int>` that has its value already.

## Scope
- in: `lazyOf` of the stdlib (Unresolved reference today); `isInitialized()` is true, the text is that of the value, `by lazyOf(x)`, a null and a wider type (`val l: Lazy<Any> = lazyOf(1)`)

## Acceptance criteria
- [ ] Golden compared with JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found in the review of P-874 (2027-01-01).
