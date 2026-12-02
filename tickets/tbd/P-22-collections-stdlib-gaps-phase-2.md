# P-22 · Collections and stdlib gaps, phase 2 (from P-10)

| Field | Value |
|---|---|
| Stage / WP | S2 (plan), post-POC; split from P-10 on 2026-12-02 |
| Depends on | R-01, P-10 |
| Route | scout |
| Spec | docs/open-questions.md Q197 Q198 Q199 Q200; docs/adr/0004 (collections) |

## Goal
Nullable collection types and the rest of the array API compile; the remaining P-10 findings are decided.

## Scope
- in: Q199 nullable collections (`List<Int>?` as a variable / parameter / return type), `Array<T>.copyOf(newSize)`, `sort`, `sum`, `toTypedArray`, `copyInto`, `asList` of non-byte arrays
- in: Q197 decide the text order of sets / maps (insertion order as Kotlin's `LinkedHashMap`, or keep key order and document); Q198 snapshot semantics of a `MutableList` stored in a `List` element (document or change); Q200 hide `getOrZero` from the public `kotlin.collections` API
- out: Q11 Q67 Q73 (P-18)

## Acceptance criteria
- [ ] golden cases: `nullable_collections`, `array_api_2`; `collections_unsupported` updated
- [ ] Q197 Q198 Q199 Q200 dispositioned; `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
