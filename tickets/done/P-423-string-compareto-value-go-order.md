# P-423 · `String.compareTo` as a value follows the Go order too (Q1050)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (owner decision of P-417, 2026-12-19: Go's UTF-8 order is the meaning of `<`, `compareTo`, `sorted()`) |
| Depends on | P-417 |
| Route | scout |
| Spec | docs/dialect.md (String comparison row); rt `CompareStrings` |

## Goal
`val c = a.compareTo(b)` has the same sign as `a < b` and `sorted()` (code-point order); today it is the JVM's UTF-16 difference (Q1050), so the order of `String` is not one thing.

## Scope
- in: `rt.CompareStrings` (and every user of it: `compareTo` as a value, `Comparable<String>` / `compareBy` paths, `naturalOrder`) returns, at the first differing code point, the difference of the two code points (= the JVM value for every pair below U+E000), and for a prefix the difference of the lengths in UTF-16 units as today. Byte fast path kept.
- out: `compareToUtf16` (P-417, stays JVM order).

## Acceptance criteria
- [ ] golden `string_compareto_value_order`: `compareTo` value, `<`, `sorted()`, `sortedWith(naturalOrder())`, `compareBy { it }` agree in sign on the U+FFFF / U+1F600 pair; BMP pairs print the JVM's values
- [ ] rt table test; dialect.md row updated; Q1050 closed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-20)

- Summary: `rt.CompareStrings` is the difference of the first differing code points (the JVM's value for every pair below U+E000), else the difference of the lengths in UTF-16 units; byte fast path (two ASCII bytes, a valid shorter prefix with a UTF-16 length of the tails). The old UTF-16 function is the unexported `compareStringsUTF16`, the oracle of `rt.CompareUTF16` (P-417, unchanged). The compiler needed no change: every `compareTo` as a value was already `rt.CompareStrings`; `Compare[T]` and `sorted()` use Go's string order.
- Deviations: `sortedWith(naturalOrder())` is not in the golden (`naturalOrder()` does not exist yet, see dialect.md); `compareBy { it }` and `sorted()` are.
- Golden `string_compareto_value_order` (also `goldenProdTest`); rt tests `TestCompareStrings` (code point cases, invalid bytes) and `TestCompareStringsOrder` (every string over a mixed alphabet equals the by-definition function, and has Go's sign for valid strings). dialect.md row `a.compareTo(b)` on `String` updated; Q1050 closed.
- Verification: `(cd rt && go vet ./... && go test ./...)` pass; `goldenTest -Pcase=string_compareto_value_order`, `goldenProdTest -Pcase=` pass; the full `goldenTest` ran once for the three tickets (see the scout report).
