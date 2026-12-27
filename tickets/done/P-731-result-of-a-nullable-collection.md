# P-731 · **Silently wrong.** `Result<List<E>?>` of `null` equals the one of an empty list

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | P-715 |
| Route | drone |
| Spec | docs/dialect.md (Result, collection equality) |

## Goal
`Result.success<List<Int>?>(null) != Result.success<List<Int>?>(emptyList())`, as on the JVM.

## Evidence
Found by P-715, 2026-12-27 (probe `/var/tmp/sentinel/p715/e`): `println(Result.success(null as List<Int>?) == Result.success<List<Int>?>(emptyList()))` prints `true`, the JVM `false`. `rt.Result.Equals` compares its value with `rt.Equals`, which reads a nil slice as the empty list; the static type that says it is null is not known there (compare `rt.EqualsNulls` of `Pair`, P-346).

## Scope
- in: `Result` of a nullable collection; `hashCode` likewise
- out: a `Result` that is made without a nullable collection keeps its Go

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `rt.Result` reads the value of a success as `rt.Pair` reads a component (`component`): a nil slice or map of a slice or map type is null in `equals`, `hashCode` and `toString`; no change of the generated Go. `component` now leaves a value class over a list or map as it is (`Ids(null)` in a `Pair` printed `null`).
- Deviations: no `EqualsNulls` argument from the static type: the Go type of the value says it already. A `Result` without a nullable collection keeps its behaviour.
- Findings: P-733.
- Verification: golden `result_null_collection` (new), `result_equals`, `TestResultNullCollection`, JVM comparison normal and `--prod`.
