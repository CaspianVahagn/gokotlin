# S0-09d · Stdlib: Int/Long MIN/MAX_VALUE and Char.code as intrinsics

| Field | Value |
|---|---|
| Stage / WP | plan §5 risk "D1" (follow-up of S0-09) |
| Depends on | S0-09, S1-01 |
| Route | drone |
| Spec | docs/research/s0-09-int-folding.md; gokotlin-implementation-plan.md §2 D1 |

## Goal
Constants and members that cannot be written in Kotlin under D1 exist and are correct.

## Scope
- in: `Int.MAX_VALUE`/`MIN_VALUE` = `math.MaxInt`/`math.MinInt`, other primitive constants, `Char.code` = `int(r)` (rows 13, 14, 17); document in `docs/dialect.md` that Int literals above 2^31-1 stay Long (`val x: Int = 3_000_000_000` stays an error, use `.toInt()`)
- out: folding (S0-09a/b)

## Deliverables
- stdlib declarations, backend mapping, golden cases, dialect note

## Acceptance criteria
- [x] `Int.MAX_VALUE` prints 9223372036854775807 and `Int.MAX_VALUE + 1` prints -9223372036854775808
- [x] `'A'.code` prints 65
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Row numbers refer to the findings table in docs/research/s0-09-int-folding.md.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: companions with `MIN_VALUE`/`MAX_VALUE` (and `SIZE_BYTES`/`SIZE_BITS` for integral types) on `Byte`, `Short`, `Int`, `Long`, `Char`, `Float`, `Double` in `stdlib/src/kotlin/Primitives.kt`; `Int.MAX_VALUE` is `9223372036854775807L.toInt()` (a const, not `@GoIntrinsic`, so it works in const contexts and folds with wrap-around), SIZE_BITS 64 under D1. `Char.code` already existed (S1-01). `Int.MAX_VALUE + 1` prints -9223372036854775808 (`IrToGo.wrappedConstInt`); golden `int64_semantics` and `int_consts`. `docs/dialect.md` numbers section updated (Int literals above 2^31-1 stay Long, MIN/MAX_VALUE, const semantics).
- Deviations from ticket/spec (+ ADR link): const val instead of `math.MaxInt` intrinsic (Q76); the Go output has the literal.
- Findings / open questions added to docs/open-questions.md: Q76
- Verification: `./gradlew goldenTest -Pcase=int_consts`, `./gradlew check` green
