# P-402 · NaN ordering of MutableList<Double> sort / sortDescending / sortedBy / maxOrNull (Q497)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong, open-questions triage 2026-12-19) |
| Depends on | — |
| Route | scout |
| Spec | row Q497 in docs/open-questions.md; docs/research/2026-12-open-questions-triage.md (class B) |

## Goal
NaN is ordered as Kotlin orders it (as `DoubleArray` already does): `[1.0, NaN, 3.0, 2.0].sortDescending()` is `[NaN, 3.0, 2.0, 1.0]`, `sort()` and `sortedBy` put NaN last, `maxOrNull()` is NaN. Today: unsorted, NaN first, `[1.0, NaN, 3.0]`, `3.0`. Check `Float` and `minOrNull` / `maxOf` too.

## Acceptance criteria
- [x] golden reproducing the triage case prints Kotlin's result (repro was `/tmp/triage/r/q497.kt`; copy it into the golden)
- [x] Q497 moved to docs/close_questions.md; CHANGELOG `## Unreleased` / `### Fixed`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-19
- Summary: `Double` / `Float` overloads in `stdlib/src/kotlin/collections/` (`MutableCollections.kt`: `sort` (`rt.SortInPlace`), `sortDescending`, `sortBy`, `sortByDescending`; `Transforms.kt`: `sortedBy`, `sortedByDescending`; `Aggregates.kt`: `min` / `max` / `minOrNull` / `maxOrNull` with Go's `min` / `max`, `minBy` / `maxBy` and `OrNull` forms) compare with `compareTo` (`rt.Compare`: NaN greatest, -0.0 < 0.0). The selector overloads and the generic ones carry `@OverloadResolutionByLambdaReturnType`. The `minBy` / `maxBy` loops compare through a variable (`val order = key.compareTo(bestKey)`), because `key.compareTo(bestKey) > 0` is emitted as the IEEE `key > bestKey` (see "Noticed" in the scout report). Integer / String paths and their `.go` are unchanged. Dialect.md updated (NaN section, sort table).
- Deviations from ticket/spec (+ ADR link): none beyond the above
- Findings / open questions added to docs/open-questions.md: none (Q497 moved to docs/close_questions.md)
- Verification: `./gradlew goldenTest -Pcase=nan_ordering_list` -> pass; `./gradlew goldenTest` (all cases) -> only the 5 `.go` named above differed, regenerated; `./gradlew :compiler:backend:test` -> pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` -> pass

