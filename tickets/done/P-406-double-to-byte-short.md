# P-406 · Double / Float toByte() and toShort() of NaN / out-of-range values (Q827)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong, open-questions triage 2026-12-19) |
| Depends on | — |
| Route | scout |
| Spec | row Q827 in docs/open-questions.md; docs/research/2026-12-open-questions-triage.md (class B) |

## Goal
`d.toByte()` / `d.toShort()` of a static `Double` / `Float` go through `toInt()` as Kotlin does (`(1.0 / 0.0).toByte()` is -1; today 0 from a plain `int8(d)`), like the `Number` form `rt.NumberToShort` already does. Check `toChar()` too (Q209 part 2).

## Acceptance criteria
- [x] golden reproducing the triage case prints Kotlin's result (repro was `/tmp/triage/r/q827.kt`; copy it into the golden)
- [x] Q827 moved to docs/close_questions.md; CHANGELOG `## Unreleased` / `### Fixed`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-19
- Summary: `Operators.member`: a non-constant `Double` / `Float` `toByte()` / `toShort()` is `int8(rt.DoubleToInt(d))` / `int16(...)` (a `Float` through `float64`), the same route as `rt.NumberToShort`. `Int` is 64 bit in the dialect (D1), so the saturation is at the Long range, as `toInt()` documents; the low bits agree with Kotlin for NaN, infinities and every value that fits an Int. Constants stay folded by the caller. `toChar()`: only `Int.toChar()` exists (Kotlin has no `Double.toChar()`), nothing to do. Dialect.md updated.
- Deviations from ticket/spec (+ ADR link): none beyond the above
- Findings / open questions added to docs/open-questions.md: none (Q827 moved to docs/close_questions.md)
- Verification: `./gradlew goldenTest -Pcase=double_to_byte_short` -> pass; `./gradlew goldenTest` (all cases) -> only the 5 `.go` named above differed, regenerated; `./gradlew :compiler:backend:test` -> pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` -> pass

