# P-673 · `xs?.indices` is refused: a range is no Go value

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (ranges, P-440); Q1422 |

## Goal
A range that may be null, and `xs?.indices` in its usual forms, compile.

## Evidence
`println(xs?.indices)`, `xs?.indices?.forEach { }` and `for (i in xs?.indices ?: return)` of a list or array that may be null: `unsupported: type kotlin.ranges.IntRange?` (the last one `for loop over kotlin.ranges.IntRange`). A range is no Go value (P-440), so this needs ranges as values in the type mapping, or a lowering of the safe call to the loop. Split off P-672.

## Acceptance criteria
- [x] Goldens with the output of JVM Kotlin, normal and `--prod`
- [x] Q1422 closed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: no value representation, so no ADR. `NullableRangeLowering` (backend/lower, before `RegexLowering` and `RangeValueLowering`) moves the null test of `xs?.indices` to the receiver at three kinds of use: `xs?.indices ?: jump` is `(xs ?: jump).indices`, `xs?.indices?.f()` is one safe call on `xs`, the text of `xs?.indices` is `"null"` or the text of `xs.indices`. The passes behind it see `xs.indices` as before. `ForLoopsLowering` takes the statements of an inlined `(s ?: return).indices` of a `String` out in front of the loop. `RegexLowering` needs no temporary for a smart-cast match. Goldens `nullable_range`, `nullable_range_regex`, `nullable_range_unsupported`.
- Deviations from ticket/spec (+ ADR link): "ranges as Go values" is not done, on purpose (P-440 stays). Still a diagnostic: `val r = xs?.indices`, `== null`, `?: 0..3`, `IntRange?` as parameter, result or element, `val r = m?.range ?: return`, a receiver of type `T : List<X>`, `?.let { r -> r.first }`.
- Findings / open questions added: Q1422 closed; tickets P-691 (null test of a smart-cast `Array<T>`), P-692 (text of a collection made after a later change, silently wrong).
- Verification: the three goldens (output of JVM Kotlin) and three larger comparison programs, normal and `--prod`; 372 golden cases around ranges, loops, strings, regexes and companions pass, no existing Go changed; `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib` pass; `:compiler:driver:test` had one failure, a test that wrote the demand line in the format before P-654, adapted and its class run again (not the whole module); `launcherSync` changes nothing. The full `goldenTest` is the batch gate's.
