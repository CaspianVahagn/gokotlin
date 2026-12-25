# P-560 · `list.addAll(set)` on a `MutableList`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.20.0-alpha |
| Depends on | P-499 |
| Route | scout |
| Spec | docs/dialect.md (Collections), ADR-0004 |

## Goal
`addAll` of a `Set` to a `MutableList` (also `addAll(index, set)` and `list += set`) compiles.

## Scope
- in: a `Set`, `m.keys` passed as a set, as the argument of `MutableList.addAll`
- out: a `Set` as a `Collection` value in general (ADR-0004)

## Deliverables
- member `addAll(Collection)` of `MutableList` (stdlib/src/kotlin/collections/MutableCollections.kt) shadows every extension, so the argument needs a way of its own (a lowering, or the argument walked where a `Set` is passed)

## Acceptance criteria
- [x] `val l = mutableListOf(0); l.addAll(setOf(1)); println(l)` prints `[0, 1]` as on the JVM; today: a diagnostic "a Set passed as kotlin.collections.Collection"
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Found with P-499; the behaviour is older than P-499. `for (x in set) list.add(x)` works.

<!-- completion -->
## Completion note
- Date: 2026-12-25
- Summary: `addAll(set)` / `addAll(index, set)` of a `MutableList` are turned into the stdlib's loop over the set before inlining (`InlinePhase.kt`, `ArrayAddAll`; `insertAll` in `MutableCollections.kt`). Golden `collection_changing`.
- Deviations from ticket/spec: none
- Findings / open questions added to docs/open-questions.md: none
- Verification: probe against JVM Kotlin, dev and `--prod`; golden cases that use collections; unit tests, `checkStdlib`, `rt`.
