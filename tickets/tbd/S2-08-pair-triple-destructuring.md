# S2-08 · `Pair`, `Triple`, `to`, destructuring

| Field | Value |
|---|---|
| Stage / WP | S2.6 (plan) |
| Depends on | S3-02 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#inline-first-stdlib-s2; docs/spec/04-type-system.md#equality--tostring-s3-12-d20 |

## Goal
Provide `Pair`/`Triple` as stdlib data classes, the infix `to`, and destructuring declarations across them and other `componentN` types.

## Scope
- in: `data class Pair<A,B>`, `Triple<A,B,C>`, `infix fun A.to(B)`, `first`/`second`/`third`, `toList`, `copy`
- in: `val (a, b) = pair`, destructuring in `for` over maps/`withIndex`/`zip`, in lambda params (`{ (k, v) -> }`)
- in: `Map.entries`/`for ((k, v) in map)` as Go `range` without Entry object where possible
- in: collections ops from S2-04 returning pairs (`zip`, `associate`, `partition`) validated here
- out: user data classes → S3-02 (prerequisite, reuse generated Equals/Hash/String); `Tuple2`/`Tuple3` Go-interop types → S5-04; `Map.Entry` as value type beyond `range` → follow-up
- in (moved from S2-04): the Pair-returning and Entry-taking transforms `zip`, `associate` (validation above, now implemented here) and `Map.mapValues { }`, `Map.filter { }` (their lambda takes a `Map.Entry`); S2-04 leaves them out

## Deliverables
- `stdlib/src/kotlin/Tuples.kt` (new) – `Pair`, `Triple`, `to`
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/DestructuringLowering.kt` (new) – `componentN` calls inlined to field reads
- `tests/golden/pairs.kt` + `.out` + `.go` (new)
- `tests/golden/destructuring.kt` + `.out` (new)

## Acceptance criteria
- [ ] `val (a, b) = 1 to "x"` → no `component1` call; reads fields (`_t1.First`, `_t1.Second`) or direct values when the pair is a literal
- [ ] `Pair(1, 2) == Pair(1, 2)` true (data class equality, D20)
- [ ] `println(1 to 2)` prints `(1, 2)`
- [ ] `for ((k, v) in map)` → `for k, v := range m`; no entry allocation
- [ ] `{ (a, b) -> }` lambda destructuring works (`.out`)
- [ ] Unused destructured component uses `_` (Go unused variable)
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `ComponentN` handling in IR is already ordinary calls; inline them via S2-01; check `InlineClassDeclarationLowering` is not needed
- pitfall: Go unused variable for `val (_, b)`; Kotlin `_` → Go `_`
- pitfall: generic struct `Pair[A, B any]`: Go type parameters on types ok, on methods not; keep accessors as fields/package funcs (S3-13 ADR-0003)
- pitfall: map-iteration order in tests
- dialect.md: Pair/Triple representation

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
