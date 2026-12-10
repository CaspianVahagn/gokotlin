# P-161 · Stdlib gaps: `Map.toMutableMap()`, `toMap()`, `String.dropLast()`, `Array.joinToString()` (GK-020)

| Field | Value |
|---|---|
| Stage / WP | S2 stdlib gap, genki findings 2026-12-10 |
| Depends on | — |
| Route | drone |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-020"; `docs/dialect.md` collections / strings |

## Goal
`m.toMutableMap()`, `mm.toMap()` (copies, `maps.Clone`), `s.dropLast(n)` / `s.takeLast(n)` / `s.drop(n)` / `s.take(n)` where missing (code points per D7, as the other `String` functions), and `joinToString` for `Array<T>` and the primitive arrays (over `asList()`, as P-146 did for `drop`) compile and match Kotlin.

## Acceptance criteria
- [ ] golden `stdlib_gaps_genki2` exercising each function (empty inputs, n larger than size) green
- [ ] `docs/dialect.md` lists them; docs site `guide/collections.mdx` / strings page; Definition of Done (CLAUDE.md) satisfied

## Notes
- Check what already exists before adding (`grep -rn` in `stdlib/src`). `inline` over existing functions first, `@GoIntrinsic` (`maps.Clone`) only where clearly better. A nil map clone must still be a usable map.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `String.dropLast(n)` / `takeLast(n)` in stdlib/src/kotlin/text/Strings.kt (inline over `take` / `drop`, bytes per D7); `Map.toMutableMap()` / `Map.toMap()` in stdlib/src/kotlin/collections/MapTransforms.kt (inline loop); `joinToString` (both overloads) on `Array<T>` and the eight primitive arrays over `asList()` in stdlib/src/kotlin/Array.kt. Golden tests/golden/stdlib_gaps_genki2 (.kt, .out, .go).
- Deviations from ticket/spec (+ ADR link): `maps.Clone` not used for the copies: a nil map clones to nil, and a copy must be a usable map; the inline loop is the existing MapTransforms form. No ADR.
- Findings / open questions added to docs/open-questions.md: none (the synthetic package object gap is Q502, from P-165).
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=stdlib_gaps_genki2` PASS; full `goldenTest` run: stdlib_gaps_genki2 and array_slice_ops PASS (146 other cases fail on the frontend-bridge P-155 change, see the drone report).

