# P-513 · `x in list` with a nullable `x`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (collections) |

## Goal
**Does not compile** (found by P-490): `val x: Int? = 1; println(x in listOf<Int>(1))` is `Argument type mismatch: actual type is 'Int?', but 'Int' was expected`; Kotlin accepts it through the extension `contains` with `@OnlyInputTypes`.

## Scope
- in: `contains` / `in`, `indexOf`, `lastIndexOf`, `remove` with a wider or nullable element type, also `containsKey`, `containsValue` and `map[key]`; a null in a collection without nulls is false, -1 or null

## Acceptance criteria
- [x] Golden equal to JVM Kotlin for `Int?`, `String?`, an enum, a data class and a class
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-25
- Summary: Kotlin's `@OnlyInputTypes` extensions (`stdlib/src/kotlin/collections/WiderLookups.kt`, `kotlin/internal/OnlyInputTypes.kt`) and a new lowering `WiderElementLowering` that replaces each call by a test of the element and the typed member (`x != nil && slices.Contains(xs, *x)`); the existing `Array` / `Sequence` `contains` / `indexOf` / `lastIndexOf` and `containsValue` are rewritten the same way when the element is wider (before, `x in arrayOf(1, 2)` of an `Int?` generated Go that did not compile). Goldens `contains_wider_element`, `contains_wider_element_types` (both equal to JVM Kotlin), `contains_wider_element_errors`.
- Deviations from ticket/spec (+ ADR link): `IntArray` and the other primitive arrays take their element type only (as Kotlin).
- Findings / open questions added to docs/open-questions.md: none (noticed bugs are in the hand-off report)
- Verification: full `goldenTest` 802 passed, 4 golden diffs that are the intended new Go (`comparator_typed_keys`, `stdlib_followups_q1047`, `stdlib_gaps_q610`, `string_indices_trim_predicate`), updated and passing; `:compiler:backend:test`, `:stdlib:checkStdlib`, `launcherCheck` pass; `rt` gofmt, `go vet`, `go test ./...` pass.
