# P-814 · A view (`withIndex()`, `m.values`) reads its `var` too late

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-808 |
| Route | major |
| Spec | ADR-0064, docs/dialect.md (evaluation order) |

## Goal
**Silently wrong.** The receiver is read before the other arguments run, as in Kotlin:

```kotlin
fun main() { var s = setOf(1); println(s.withIndex().fold(run { s = setOf(9); 0 }) { a, (_, x) -> a + x }) } // JVM 1, ours 9
```

## Scope
- in: also `arr.withIndex()`, `m.values`, `m.keys`, `m.entries`, ranges with a `var` bound; plain `s.fold` is right
- in: place: `spillOperands(everyVar = uses > 1)` in `ReturnableBlocks`
- in: no temporary where nothing runs between the read and the loop

## Acceptance criteria
- [ ] Same output as the JVM, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-808 (2026-12-29); the same with 0.21.0-alpha.

## Completion note
