# P-873 · `-` and `+` of a sequence, list or set and a whole collection

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.5 |
| Depends on | P-857 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Each `plus` and `minus` of JVM Kotlin has its overload, with the same result.

## Scope
- in: `sequenceOf(1, 2, 3) - listOf(1, 2)` gives `[1, 2, 3]`; the same with a set, a sequence, an `Iterable`; `- arrayOf(3)` is refused with a confusing `==` message
- in: `listOf(1, 2) + sequenceOf(3)` prints a function address; `listOf(1, 2, 3) - sequenceOf(3)` removes nothing; the same for a set
- in: compare the whole family with JVM Kotlin: receiver List, MutableList, Set, Iterable, Sequence, Map, array; right side element, List, Set, Iterable, Sequence, Array, Pair; also `+=` / `-=`, `addAll` / `removeAll` / `retainAll`
- in: any overload that is still missing is refused, never taken as an element

## Acceptance criteria
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-857, P-862 and P-859 (2026-12-31), older than that work.

## Completion note

- Date: 2026-12-31
- **Method.** A generator wrote every pair of 13 receivers and 13 right sides (element, list, set, deque, `Iterable`, sequence, array, views of a map; filled and empty) with `+`, `-`, `+=`, `-=`, `plusElement`, `minusElement`, `addAll`, `removeAll`, `retainAll`, and the maps, for ten element types, and compared each with JVM Kotlin 2.5.0, with and without a declared result type. For `Int`, 252 of 1512 forms were refused or took the collection as an element before; now all forms that the JVM takes are the same.
- **Cause.** Overloads were missing, so the element form took the whole collection. New: `Sequence - List / MutableList / Set / Array / Iterable / Sequence`; `List`, `Set` and `Iterable` `+` / `-` a `Sequence`, `Iterable` `+` / `-` an `Array`; `plusElement` / `minusElement` of a set; `Map + Iterable / Array / Sequence` of pairs, `Map - Array / Sequence`; `removeAll` / `retainAll` of a `Sequence`; `removeAll` / `retainAll` of an `ArrayDeque`; `Array +` the collections that are no Go slice, `Array.plusElement`.
- **Other element types.** `SequencePlusLowering` is `CollectionOperandLowering`: where the right side has a narrower Go element type, it takes the overload that reads the elements into the wider type (`anys - ints` was an internal error). `sequence + set` of data classes works.
- **`map - key` takes `out K`** as in Kotlin: `mapOf(listOf(1) to 2) - listOf(1)` is a collection of keys there. It removed the key before, silently wrong; it is refused now, with `m.filterKeys { it != key }` as the way out.
- `iterable - iterable` reads the right side first. `collection + iterable` of these declared types was an internal error (`sizeHint`).
- Goldens: `sequence_minus_collection`, `plus_minus_collections`, `plus_minus_element_types`, `minus_of_list_key_unsupported`. Changed: `linked_map_operations`, `map_view_functions`: `keys - keys` makes one copy less, the numbers of the temporaries move.
- Stay refused, with a message: a set or map of `Any` or of a nullable type (also as the result of `Set<List<Int>> + listOf(1)`), `removeAll` / `retainAll` with a wider element type than the list's, the map form above.
- Deviations: none.
- Known differences: a mutable `ArrayDeque` or other `Iterable` on the right side of `sequence -` is read at the start of the walk, a change during the walk is not seen; `deque.removeAll(deque)`, `deque -= deque` and `retainAll` with the deque itself have the result of a copy (`deque.toList()`), where Kotlin/JVM changes the array that it reads: the result there depends on whether the ring buffer is full (`ArrayDeque(listOf(1, 2))` keeps its elements).
- Findings, reported for tickets: `val b = null; listOf<String?>("a") + b` is an internal error (older).
- Verification: `goldenTest` 1352 passed, 2 failed, 0 skipped; the two are `linked_map_operations` and `map_view_functions`, whose Go changed on purpose: written again and run alone they pass, the full run was not repeated. `:compiler:backend:test` 60 and `:compiler:driver:test` 363 (2 skipped), 0 failed; `:stdlib:checkStdlib` and `checkStdlibExt` green; `launcherSync` changes nothing. After these runs only a comment in `Phases.kt` changed. The new and changed goldens and the generated forms also with `--prod`. Not run: the full `goldenProdTest`, `compareJvm`, `e2eTest`, the sample projects.
