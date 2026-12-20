# P-415 · Stdlib gaps: `Set.sortedBy`, `replace(Char, Char)`, `replaceFirstChar`, List destructuring, `Double.NaN`, `String.toList()`, `HashMap(capacity)` (Q606, Q610, Q778)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | — |
| Route | drone |
| Spec | stdlib/src/kotlin (collections, text); docs/dialect.md (stdlib lists) |

## Goal
Natural Kotlin from the docs and gokt-1brc compiles: the remaining gaps of Q606 / Q610 / Q778.

## Scope
- in: `Iterable<T>.sortedBy` / `sortedByDescending` / `sortedWith` on `Set` (or move them to `Iterable`); `String.replace(Char, Char, ignoreCase = false)`; `replaceFirstChar`; `List<T>.component1()..component5()`; `Double.NaN` / `Float.NaN` (and `POSITIVE_INFINITY` / `NEGATIVE_INFINITY` / `MAX_VALUE` / `MIN_VALUE` if missing); `String.toList()`; `HashMap(initialCapacity)` / `HashSet(initialCapacity)` (capacity as a Go `make` hint or ignored); `String::length` reference if cheap. Re-check every item first (some may exist now).
- out: anything not in Q606 / Q610 / Q778.

## Solution (decided with the owner 2026-12-19)
Kotlin `inline` implementations in the stdlib following the neighbouring functions; one golden for the batch.

## Acceptance criteria
- [ ] golden `stdlib_gaps_q610` exercising each item with Kotlin/JVM-equal output (in the `.out`)
- [ ] dialect.md stdlib lists updated; Q606, Q610, Q778 closed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-20)

- Summary, each item re-checked with a golden first (the list in the ticket was partly stale):
  - `Set.sortedBy` / `sortedByDescending`: new `Set<T>` overloads and an `Iterable<T>` overload in `stdlib/src/kotlin/collections/Transforms.kt` (`toList().sortedBy(selector)`); the `Set` one is needed because an `Iterable` call on a `Set` receiver is unsupported (a set is a Go map).
  - `String.replace(oldChar: Char, newChar: Char, ignoreCase = false)` in `stdlib/src/kotlin/text/Strings.kt`: without `ignoreCase` the `strings.ReplaceAll` of the one-char strings; with it, a loop comparing `uppercaseChar()` / `lowercaseChar()`.
  - `Char.uppercaseChar()` / `Char.lowercaseChar()`: `@GoIntrinsic` `unicode.ToUpper` / `ToLower`.
  - `String.replaceFirstChar` with `(Char) -> Char` and `(Char) -> CharSequence` (the second with `@OverloadResolutionByLambdaReturnType`).
  - `String.toList()`: `toCharArray().toList()`.
  - `List<T>.component1()..component5()`: `stdlib/src/kotlin/collections/Everyday.kt`, `operator`, `this[i]`.
  - `Double.NaN`, `POSITIVE_INFINITY`, `NEGATIVE_INFINITY` and the `Float` ones: properties whose getters carry `@GoIntrinsic` (`math.NaN()`, `math.Inf(1)`, `float32(...)` for `Float`) in `stdlib/src/kotlin/Primitives.kt`. A plain getter does not work: "call to <get-NaN> outside user code". `MIN_VALUE` was already the positive subnormal `4.9E-324`.
  - `HashMap(initialCapacity: Int)` / `HashSet(initialCapacity: Int)`: inline, capacity ignored, in `stdlib/src/kotlin/collections/CollectionFactories.kt`.
- Not done: `String::length` (a property reference to a `String` member) is rejected by the frontend ("Cannot infer type for type parameter 'R'"): Q1047, so Q610 stays open. `Char.uppercase()` / `lowercase()` (String results): Q1046.
- Golden `tests/golden/stdlib_gaps_q610/stdlib_gaps_q610.kt` with a hand-written `.out` (Kotlin/JVM semantics: `4.9E-324`, `NaN`, `-Infinity`, `[3, 2, 1]`, `xxbB` for `ignoreCase`).
- Dialect: `docs/dialect.md` Numbers, Collections, String API lists; Q606 and Q778 closed, Q610 partly resolved (open), Q1047–Q1049 added (Q1046 was dropped in review, see Review fixes).
- Verification: `goldenTest -Pcase=stdlib_gaps_q610` pass; `value_class`, `numeric_edges`, `nan_ordering_list`, `set_operations`, `collection_transforms`, `stdlib_hash_set`, `hashed_collections_usage`, `double_compareto_total_order`, `everyday_calls`, `maxof_builtin` pass; `:stdlib:build` pass.
- Docs site (`../gokotlinDocs`) not touched: text for its stdlib pages is in the drone report.

### Review fixes (2026-12-20)
- Finding 1 (`replaceFirstChar` byte offset): the rest is now cut after the first rune's UTF-8 width (`substring(this[0].toString().length)`, `length` is bytes per D7), both overloads. Golden adds `"élan"` (`Élan`), `"ßx"` and `'ß'`, `'İ'` cases.
- Finding 2 (Q1046): `Char.uppercase(): String` and `Char.lowercase(): String` added (inline in `stdlib/src/kotlin/text/Strings.kt`: `'ß'` gives `"SS"`, `'İ'` gives `"i\u0307"`, the other SpecialCasing chars are not special-cased; Go's `strings.ToUpper` alone would give `"ß"`). The golden uses `it.uppercase()`, so `"hello".replaceFirstChar { it.uppercase() }` compiles. Q1046 row removed from `docs/open-questions.md` (it was never committed). dialect.md and CHANGELOG updated.
- Re-verified: `goldenTest` for stdlib_gaps_q610, jvm_inline_value_class, value_class, numeric_edges, nan_ordering_list, set_operations, collection_transforms, stdlib_hash_set, hashed_collections_usage, double_compareto_total_order, everyday_calls, maxof_builtin all pass; `:stdlib:build` pass.

Gate fix: `DestructuringCascade` (P-187/P-193) no longer requires the `componentN()` callee to be an error or a `COMPONENT_FUNCTION_MISSING` (the new `List<T>.component1..5` resolve on the error type); a variable is failed when its destructured expression failed (rooted rule kept), and an unresolved call/access whose explicit receiver is a plain read of such a variable is dropped too. Tests: DestructuringCascadeTest (receiver form, real `List` keeps `a.nosuch()`), goldens destructuring*, stdlib_gaps_q610 green, no `.err` change.
