# P-405 · Generic == of a null and an empty list element (Q822)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong, open-questions triage 2026-12-19) |
| Depends on | — |
| Route | major |
| Spec | row Q822 in docs/open-questions.md; docs/research/2026-12-open-questions-triage.md (class B) |

## Goal
Generic `fun <T> same(a: T, b: T) = a == b` called as `same<List<Int>?>(null, emptyList())` is false (today true: a nil slice is compared by its Go value). Also `listOf<List<Int>?>(null) == listOf(emptyList())` must stay false (it is today). Needs the nullness of `T` at run time for erased generics (type descriptor or a nil-vs-empty distinction in `rt.Equals` for nullable collection elements).

## Acceptance criteria
- [ ] golden reproducing the triage case prints Kotlin's result (repro was `/tmp/triage/r/q822.kt`; copy it into the golden)
- [ ] Q822 moved to docs/close_questions.md; CHANGELOG `## Unreleased` / `### Fixed`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-19
- Summary: an empty Kotlin collection is never a nil Go slice or map (every collection a program makes is non-nil, ADR-0019), and `x == null` of a `T` already read a nil slice or map as `null` (`rt.IsNil`). The equality of generic code now does the same at every depth: `TypeMapper.nulls` gives a type parameter that may be instantiated by a collection (every upper bound `Any`, a `kotlin.collections` type or such a type parameter; `TypeMapper.mayBeCollection`) the bits of its depth and all below (a negative mask; `T` is `rt.NullsAll`, `List<T>` `rt.NullsAll&^0b1`). `referenceEquality` routes an operand of a type parameter through `nullsEquality`, so `a == b`, `a.equals(b)`, `hashCode`, `x in xs` / `indexOf` / `lastIndexOf` and `contentEquals` of a `T`, `List<T>`, `Map<K, V>`, `Array<T>` are the P-346 `Nulls` forms (also the generated `equals` / `hashCode` of a `data class DBox<T>`). An imprecise side (`T`, `Any?`) keeps its own bits and takes the other's below the top (was: its top bit only). `T : Comparable<T>` and other bounds no collection satisfies keep `rt.Equals`. rt: `const NullsAll`, and `EqualsNulls` compares two `int`s or two `string`s without reflection (generic `==` of Ints: 7 ns instead of 38 ns for `rt.Equals`; lists 340 ns instead of 470 ns; `go test -bench BenchmarkEqualsNullsAll` in rt).
- Deviations from ticket/spec (+ ADR link): none. The ticket's repro is the start of golden `generic_equality_null_element`; `assertEquals(listOf(null), listOf(emptyList<Int>()))` of Q822 does not infer its type argument in Kotlin 2.4, the golden writes `assertEquals<List<List<Int>?>>(...)`. The second part of Q822 (the text of a nil Go element of a non-null `List<List<String>>`) is not part of the ticket's goal and stays open as Q1021.
- Findings / open questions added to docs/open-questions.md: Q1020 (`"$x"` of a `T` holding a null collection prints `[]`), Q1021 (rest of Q822, text of a nil Go element); Q822 moved to docs/close_questions.md
- Verification: `./gradlew goldenTest -Pcase=generic_equality_null_element` -> pass (`.out` checked by hand against Kotlin); the 97 goldens whose Go uses `rt.Equals` / `HashCode` / `ListContains` / `ListIndexOf` / `ListLastIndexOf` / `rt.Compare` or whose Kotlin uses `compareTo` / `maxBy` / `minBy` / `assertEquals` -> stdout pass for all; `.go` changed in 9 (generic equality now `Nulls`: generic_class_key_comparable, generic_class_nominal_type_tests, generic_nullable_t, generics, generics_stdlib, list_contains_equality, list_index_of_equality, list_last_index_of_equality, value_class_multi_field_uses), regenerated; 5 others fail on `rt.ValidUTF8` from P-403, not from this ticket; `./gradlew :compiler:backend:test` -> pass; `(cd rt && go vet ./... && go test ./...)` -> pass
