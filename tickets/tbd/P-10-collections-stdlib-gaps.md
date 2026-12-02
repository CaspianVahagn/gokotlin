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
- [ ] golden cases: `collection_op_results`, `stringbuilder_chain`, `chunked_lists` (Q72 shape; `go vet` clean), `sumof_overloads`, `array_api`, `data_class_collections`, plus the Q84 calls in an existing numeric case or a new one
- [ ] the e2e `json` can keep its `List` in a data class (Q169): switch it, `./gradlew e2eTest` green
- [ ] `collections_unsupported` updated; Q63 Q69 Q72 Q78 Q82 Q84 Q169 dispositioned; `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
