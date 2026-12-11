# P-197 · `toList()` / `toMutableList()` of a list is `slices.Clone`, not a `make` + `for` copy loop

| Field | Value |
|---|---|
| Stage / WP | readable output (owner request 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | CLAUDE.md DoD 3 (readable output, no lowering leftovers); dialect "Collections" (copy semantics, line ~389); ADR-0004 (list representation, boxed `*[]T`) |

## Goal
A copy of a list in Kotlin (`xs.toList()`, `xs.toMutableList()`, and the other plain list copies) is one `slices.Clone(xs)` in Go, the idiomatic form, instead of the inlined loop of the stdlib.

## Background
`stdlib/src/kotlin/collections/Everyday.kt:19` (`List<T>.toList()`) and `toMutableList()` below it are inline functions that build `mutableListOf` + `ensureCapacity` + `for` + `add`. After inlining, the Go is a `make([]T, 0, len(xs))` plus a `for` copy loop at every call site. `chunked` / `windowed` / `take` / `drop` already copy with `slices.Clone` (dialect.md ~386-389).

## Scope
- in: `List<T>.toList()`, `List<T>.toMutableList()`, `Collection<T>.toList()` (`Everyday.kt:246`) when the receiver is a list; check `Array.toList()` / `toMutableList()` / `toTypedArray()` and `ArrayList(xs)` / `mutableListOf(*xs)` for the same loop, and fix the ones that are a plain copy.
- in: the representations of ADR-0004: a boxed local list (`*[]T`) is dereferenced (`slices.Clone(*xs)`); a widened list keeps its widening (`rt.WidenList`, P-192/P-194), not replaced by a clone of the wrong type.
- in: semantics. Kotlin returns a new list, so an `add` to the copy must not change the original, and the reverse; Go's `slices.Clone` gives a new backing array. An empty receiver: check what `slices.Clone(nil)` / `slices.Clone([]T{})` return and that `isEmpty()`, `==`, `size` and JSON of the result behave as today.
- in: how. Per CLAUDE.md, stdlib in Kotlin with `inline` first, `@GoIntrinsic` only when a direct Go mapping is clearly better: a single `slices.Clone` is that case. Pick the mechanism that the existing `slices.Clone` uses for `chunked` / `take`.
- out: `Set.toList()` / `Map.toList()` (different shape), sequences.

## Acceptance criteria
- [x] golden `list_copy_slices_clone`: `toList()` and `toMutableList()` on a local list, a parameter, a property, a boxed local list, an empty list; the Go has `slices.Clone(...)` and no copy loop; the program shows that mutating the copy leaves the original unchanged (and the reverse) (deviation: the clone is `append([]T{}, xs...)`, see the completion note)
- [x] existing goldens whose `.go` changes only lose copy loops (list them in the note); no program output changes
- [x] `docs/dialect.md` collections table lists `toList()` / `toMutableList()` as `slices.Clone` (as `append([]T{}, xs...)`, with why)
- [x] Definition of Done (CLAUDE.md) (docs site: edits handed to the sentinel, shared checkout)

## Completion note
- Date: 2026-12-11
- Summary: `List<T>.toList()`, `Collection<T>.toList()` (`stdlib/src/kotlin/collections/Everyday.kt`) and `List<T>.toMutableList()`, `ArrayList(elements: Collection<E>)`
  (`CollectionFactories.kt`) are `@GoIntrinsic` copies: `append([]$T0{}, $0...)`, and `&append([]$T0{}, $0...)` for the `MutableList` results. No `make` + `for`
  loop is left at any call site. A template's `&` before a call is the box `rt.Ptr(call)` (`IntrinsicCodegen` `TemplateParser.unary`, Go takes no address of a call);
  `MutableLists.isFresh` sees it as a fresh list (the template starts with `&`), so `val c = xs.toMutableList()` that only `add`s and reads stays the bare slice
  `c := append([]int{}, xs...)` (the unwrap is `IntrinsicCodegen.boxedSlice`, used by `IrToGo.listValue` and by `GoCalls.write` for a Go slice field: `cmd2.Args =
  append([]string{}, result...)`). A boxed receiver is `*l` (as for every intrinsic), a shared result `rt.Ptr(append(...))`. A list argument / receiver of a
  `List<T>` / `Collection<T>` parameter whose `T` at the call is wider than its elements (`squares.toList<Shape>()`, `ArrayList<Shape>(squares)`) is widened first
  (`IrToGo.intrinsicArg`, `rt.WidenList`): before it would have been a Go type error for every such intrinsic. `ArrayList(set)` keeps its loop through a new
  `ArrayList(elements: Set<E>)` overload (a set is a Go map; the intrinsic would have rejected it, a regression the first version had).
- Deviations: the copy is `append([]T{}, xs...)`, not `slices.Clone(xs)` as the ticket title and first criterion say. `slices.Clone(nil)` is nil, so the copy of a
  nil Go slice under a non-null `List` (`filepath.Glob` that finds nothing) would print `null` as JSON and compare `== null` true, against ADR-0019 ("a new intrinsic
  that returns a collection must keep [non-nil]") and against the ticket's own "JSON of the result behave as today". `append(S{}, s...)` is the body of `slices.Clone`
  without its nil check: one expression, no loop, a new backing array, never nil. Golden `list_copy_slices_clone` pins `false` / `[]` / `[]` for this receiver.
  `Array.toList()` / `toTypedArray()` were already `slices.Clone` (no loop) and are unchanged; `mutableListOf(*arr)` / `listOf(*arr)` is a diagnostic (spread in a
  collection literal), no loop to fix; `Array.toMutableList()` does not exist in the stdlib.
- Golden `.go` files rewritten, only copy loops removed (plus what follows from that: the copy of a `toMutableList()` local is now the bare slice, not `*[]T`, so
  `*copy_` became `copy_`; `slices` import gone where the loop was its only user; later `result_<n>` / `_t<n>` renumbered): `collection_aliases`,
  `comparator_compare_by`, `everyday_calls`, `go_field_writes`, `hashed_collections_usage`, `map_iteration_api`, `name_clash_type_function`. Program output
  unchanged in all (stdout stage PASS).
- Findings: Q549 (`slices.Clone` vs nil, the deviation above), Q550 (the other `slices.Clone` copies keep a nil Go slice nil: new ticket P-204),
  Q551 (a widened copy copies twice, performance only).
- Not done here: the launcher's generated Go (`gokt/`, `launcher/gen/`) changes, the launcher calls `toMutableList()` (`Delegate.kt`, `GradleTasks.kt`,
  `BuildFiles.kt`, `MoveRoot.kt`): `./gradlew launcherSync` is needed before `launcherCheck` (not run, owner rule for this wave).
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=list_copy_slices_clone` PASS; each case whose `.kt` calls `toList` /
  `toMutableList` / `ArrayList(` run one by one (`array_api`, `array_filter_not_null`, `collection_aliases`, `comparator_compare_by`, `everyday_calls`, `flow`,
  `generic_set_element`, `go_field_writes`, `go_iter_seq`, `hashed_collections_usage`, `list_factory_and_range_map`, `map_data_class_keys`, `map_iteration_api`,
  `name_clash_type_function`, `pairs`, `pair_transforms`, `sequences_basic`, `sequences_lazy`, `sequences_terminal`, `sequences_types`, `sequences_unsupported`,
  `set_operations`) PASS; `./gradlew :stdlib:checkStdlib` PASS; `./gradlew :compiler:backend:test` PASS (new `IntrinsicAddressTest`).
