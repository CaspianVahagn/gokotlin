# P-857 · `+` of a sequence and a sequence of a wider type

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`a + b` of two sequences compiles when the result has a wider element type than one of them.

## Scope
- in: the program below and its sibling forms, compared with JVM Kotlin
- in: `b + a`, `plusElement`, a list or set on the right side

```kotlin
val a = sequenceOf(1, 2)
val b: Sequence<Any> = sequenceOf("x")
println((a + b).toList())
```

Now an internal error: `type iter.Seq[any] of b does not match inferred type iter.Seq[int]`; `b + a` fails the same way.

## Acceptance criteria
- [ ] The program and its sibling forms give the output of JVM Kotlin, in normal and `--prod` builds; golden `sequence_plus_wider`
- [ ] A form that stays unsupported is a diagnostic with a way out
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-849 (2026-12-30), older than that work. Not silently wrong: the build stops.
