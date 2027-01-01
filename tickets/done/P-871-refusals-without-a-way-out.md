# P-871 · Refusals with a wrong reason or without a way out

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.6 (proposed) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Each program compiles, or gets one message with the actual reason and a way out.

## Scope
- in: `value class L(val v: List<Int>?)` with `setOf(L(null))`: "declares its own equals / hashCode", which it does not
- in: `value class F(val v: (Int) -> Int)`: "`Function1.hashCode()` has no Go mapping" and a message about a comparison that the program does not make
- in: `companion object { val lz by lazy { Pt(1, "a") } }` with a value class of several properties: "delegated property lz" and "function <get-lz> has no Go name"
- in: `mutableSetOf(*arr)`: no spread in a collection literal
- in: `sortedBy { TODO() }`: "Overload resolution ambiguity" does not name `sortedBy<T, Int> { .. }`

## Acceptance criteria
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-864, P-865 and P-860 (2026-12-31), older than that work.

## Completion note
- Date: 2027-01-01
- Summary: four of the five programs compile, two forms keep a refusal with the actual reason and a way out that a golden runs.
  - Value class keys: `TypeMapper.isHashKey` takes every value class that is no plain Go key; its generated `Equals` / `HashCode` do the rest. Golden `value_class_hashed_keys`.
  - Value class over a function type: stays refused, once, at the property (`ClassCodegen.comparesByIdentity`). Kotlin compares a function by identity, Go cannot. Goldens `value_class_over_function_unsupported`, `value_class_over_function_way_out`.
  - Companion with `by lazy`: a package variable `cXValue` with the Lazy and the function `CX()` that reads it (`GoNames.companionEntries`, `ClassCodegen.declareCompanion`). The lambda does not make the companion run code at its first use (`visitLazyDelegate`), unless it names functions that read the property again (`GoNames.readsItself`), which would be an initialization cycle in Go. Goldens `companion_by_lazy`, `companion_by_lazy_value_class`, `companion_by_lazy_reads_itself`.
  - Spread in a literal: new lowering `SpreadLiterals` (sets that are Go maps, and maps) and `IntrinsicHoles.spreadLiteral` (slices). Goldens `spread_in_literals`, `spread_in_map_literals`, `concurrent_spread_await_all`, `spread_in_map_literal_unsupported`, `spread_element_type_unsupported`, `spread_element_type_way_out`.
  - `sortedBy { TODO() }`: `AmbiguityMessages.selectorHint`. Goldens `sorted_by_no_result_type_unsupported`, `sorted_by_no_result_type_way_out`.
- Deviations from ticket/spec: `putAll` with pairs has the signature of Kotlin now (`MutableMapLike<in K, in V>`), since the message of a mixed map literal proposes it and it was an internal error for a wider value type (golden `map_put_all_wider_value`). A spread of an array with another Go element type into a `vararg` of the program is reported through the same function; it was an internal error.
- The `.out` of `companion_by_lazy_value_class` comes from the JVM with `data class` for the value class with two properties (JVM Kotlin needs a compiler argument for it), that of `value_class_over_function_way_out` with a `class` where the value class has its own `equals`.
- Findings: P-882 (three programs next to these), P-883 (`mapOf(p)` with a `Pair` value).
- Verification: see P-872.
