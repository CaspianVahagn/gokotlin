# P-10 · Collections and stdlib API gaps (phase 1)

| Field | Value |
|---|---|
| Stage / WP | S2 (plan), post-POC; refined 2026-12-02 |
| Depends on | R-01 |
| Route | scout |
| Spec | docs/open-questions.md Q63 Q69 Q72 Q78 Q82 Q84 Q169; docs/adr/0004 (collections); docs/dialect.md "Collections", "Strings" |

## Goal
The common collection and string-building calls work as expressions: `val x = xs.removeAt(0)`, `if (s.add(x))`, `sb.append(a).append(b)`, `sumOf` with `Long` / `Double`, the `Array` API, and data classes with a `List` field.

## Scope
- in: Q63 values of statement-template intrinsics (`add`, `remove`, `removeAt`, `put` results; `Map.getValue` of a missing key throws `NoSuchElementException`)
- in: Q82 chained `StringBuilder.append` / `appendLine`
- in: Q72 the `go vet` failure (`*[]T` stored as a `List` element in `chunked` / `windowed` shapes) - a wrong-Go bug, first
- in: Q78 `sumOf` with `Int` / `Long` / `Double` overloads (lambda-return-type overload resolution in the bridge)
- in: Q69 `Array(n) { }`, `arrayOfNulls`, `copyOf`, `copyOfRange`, `fill`, `contentEquals`, `toList`
- in: Q84 `isNaN` / `isInfinite` as members; `coerceIn` & co. for `Comparable`
- in: Q169 `toString` / `equals` / `hashCode` of a data class with `List` / `Map` / `Set` fields (structural, as Kotlin)
- out: class-typed map keys by `equals`/`hashCode` (Q11), `rt`-free map lookups (Q67), `make`-based preallocation (Q73) -> P-18

## Acceptance criteria
- [x] golden cases: `collection_op_results`, `stringbuilder_chain`, `chunked_lists` (Q72 shape; `go vet` clean), `sumof_overloads`, `array_api`, `data_class_collections`, plus the Q84 calls in an existing numeric case or a new one
- [x] the e2e `json` can keep its `List` in a data class (Q169): switch it, `./gradlew e2eTest` green
- [x] `collections_unsupported` updated; Q63 Q69 Q72 Q78 Q82 Q84 Q169 dispositioned; `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: (1) Q72: a `MutableList` handed to a parameter of a type-parameter type that is a read-only `List` at the call (`result.add(chunk)`, `result: MutableList<List<T>>`) is its slice (`IrToGo.intrinsicArg`), and `MutableLists` counts the store as a borrow, so `chunk` stays a bare slice. (2) Q63 / Q82: `ExpressionToStatementLowering` gives the statement-template intrinsics a value (`ValueForm`): the value of `removeAt` / `set` / `put` / `remove` / `Set.add` / `Set.remove` / `addAll` is read *before* the statement (`val x = xs.removeAt(0)` is `x := xs[0]; xs = slices.Delete(...)`, otherwise a `_t<n>`), `List.add` is `true`, `append` / `appendLine` of `StringBuilder` is the receiver (a chain is consecutive statements); `Map.getValue` is `rt.GetValue` (throws `NoSuchElementException`), the zero-valued read is `getOrZero` for the stdlib's own inline code. (3) Q169: `rt.ToString` / `rt.Equals` / `rt.HashCode` are structural over slices, sets and maps (`rt/collections.go`); codegen prints a collection with `rt.ToString`, `==` of two collections is `rt.Equals`, `xs.toString()` / `hashCode()` / `equals()` on a collection are the `rt` calls; data classes with `List` / `Set` / `Map` fields work; the e2e `json` `Team` is a data class. (4) Q69: `Array(n) { }`, `IntArray(n) { }` (inline functions of the class's name), `arrayOfNulls`, `copyOf`, `copyOf(n)` (primitive arrays), `copyOfRange`, `fill`, `contentEquals`, `contentToString`, `toList` in `stdlib/src/kotlin/Array.kt`; an array store takes the element type (`slots[0] = "x"` boxes). (5) Q84: `isNaN` / `isInfinite` / `isFinite` are members of `Double` and `Float`; `coerceAtLeast` / `coerceAtMost` / `coerceIn` for any `Comparable` (`DoubleMembers.kt` removed; a `compareTo` of a program class in an inlined body is `rt.Compare`). (6) Q78: no frontend change was needed: K2 looks the annotation up as `kotlin.OverloadResolutionByLambdaReturnType` (not `kotlin.internal`, which is why the earlier attempt failed); `sumOf` has `Int`, `Long`, `Double` overloads.
- Deviations from ticket/spec (+ ADR link): none; no ADR (no representation changed). The text of a Set / Map is in key order, not insertion order (Q197, D14).
- Findings / open questions added to docs/open-questions.md: Q197 Q198 Q199 Q200; Q63 Q69 Q72 Q78 Q82 Q84 Q169 dispositioned (resolved).
- Existing golden `.go` changed: `collection_groupby`, `collection_transforms`, `collections_map_set`, `enums` (a `m.getValue(k)` is now `rt.GetValue(m, k)`, was `m[k]`). `collections_unsupported` (kt + err) rewritten: what stays unsupported are the Q11 keys and nullable collections. New: `chunked_lists`, `collection_op_results`, `stringbuilder_chain`, `data_class_collections`, `array_api`, `sumof_overloads`, `numeric_members` (Q84); rt: `collections.go`, `arrays.go`, `GetValue`, with tests.
- Verification: `mise exec -- ./gradlew check :cli:test e2eTest --rerun-tasks --no-build-cache`; `(cd rt && go vet ./... && go test ./...)`.
