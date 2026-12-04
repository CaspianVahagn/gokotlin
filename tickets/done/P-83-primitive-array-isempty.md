# P-83 · `isEmpty` / `isNotEmpty` on primitive arrays

| Field | Value |
|---|---|
| Stage / WP | S2 (stdlib), post-POC |
| Depends on | P-22 |
| Route | drone |
| Spec | docs/dialect.md (Arrays); `stdlib/src/kotlin/` array API |

## Goal
`IntArray.isEmpty()` and the other primitive-array `isEmpty` / `isNotEmpty` resolve (Q409) and compile to `len(a) == 0`.

## Scope
- in: `isEmpty`, `isNotEmpty` on `Array<T>` and every primitive array type the stdlib declares (check which are missing)
- out: other missing array functions (list them as a Q row if found)

## Acceptance criteria
- [ ] golden with `isEmpty` / `isNotEmpty` on `IntArray`, `ByteArray`, `Array<String>`; the Go is `len(a) == 0` / `len(a) > 0` (inline, no leftover call)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by P-38 (Q409).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-04
- Summary: `isEmpty` / `isNotEmpty` as `inline` extensions of `Array<*>`, `BooleanArray`, `CharArray`, `ByteArray`, `ShortArray`, `IntArray`, `LongArray`, `FloatArray`, `DoubleArray` in `stdlib/src/kotlin/Array.kt` (`size == 0` / `size > 0`, inlined to `len(a) == 0` / `len(a) != 0`). Golden `array_is_empty` (IntArray, ByteArray, Array<String>).
- Deviations from ticket/spec (+ ADR link): the Go for `isNotEmpty` is `len(a) != 0` (the inlined `size > 0` of the stdlib source prints as the simplified comparison the expression pass emits); equivalent to `len(a) > 0`.
- Findings / open questions added to docs/open-questions.md: none (other missing array functions: none found)
- Verification: `goldenTest -Pcase=array_is_empty` PASS; see P-81 for the full runs.
