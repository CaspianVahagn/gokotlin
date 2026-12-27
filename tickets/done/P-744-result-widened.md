# P-744 · A `Result` that is passed on as a wider `Result` is Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | P-733 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A `Result<Int>` that exists already goes where a `Result<Int?>` or `Result<Any?>` is expected, as Kotlin's `out T` allows.

## Evidence
Found by P-733, 2026-12-27 (probes `/var/tmp/sentinel/p733/c`, `p733/f`). P-733 gives a `Result.success(x)` the type argument of the place its value goes to; a value that
was made before has its Go type, and Go's `*rt.Result[T]` is not covariant.
- `val a = Result.success(1); take(a)` with `fun take(r: Result<Int?>)`, the same with `Result<Any?>` and with `runCatching { 2 }`: `cannot use a (variable of type *rt.Result[int]) as *rt.Result[*int] value in argument to Take`
- `mapOf("a" to Result.success(null))` where a `Map<String, Result<Int?>>` is expected (the `Result` is a part of a `Pair`): `cannot use rt.ResultSuccess[any](nil) ... as *rt.Result[*int] value in map literal`

- (sentinel, 2026-12-27) the other direction, a smart cast after an assignment: `var v: Result<Number?> = Result.success(null); v = Result.success(2.5); println(v.getOrThrow())`: Kotlin reads `v` as `Result<Double>`, the Go value is a `*rt.Result[any]`: `cannot use v.Value() (value of interface type any) as float64 value in argument to rt.FormatDouble`

## Scope
- in: a `Result` value, also inside a `Pair` of a map literal; a conversion (a new `rt.Result`, as `Result` has no identity in Kotlin) or a diagnostic
- out: covariance of other generic classes (ADR-0021)

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, or a diagnostic golden
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `rt.WidenResult[W]` / `rt.WidenResultList[W]` (rt/result.go), placed by IrToGo (`resultWidens`: `exprAs`, function type adapters, tuple parts, list copies and spreads, the smart cast after an assignment in `typeOperator`). ReturnableBlocks keeps the cast between `Result`s of other Go types (it dropped it as a restored type). ResultTypeArguments also types a `Result.success` inside a `Pair` / `Triple` / `to`, and drops the smart cast of a receiver of a member (`v.isSuccess` converts nothing).
- Second round: `val r = try ..; return r` as the tail of a function (the form of an inlined `runCatching`) assigned the catch value with the type of `r`, not of the function, for any types (`tailTry` in IrToGo types `r` as the result). More forms in golden `result_widened`.
- Deviations from ticket/spec (+ ADR link): none. Values that `rt.Widen` cannot convert are a diagnostic. `Result<*>` and `as Result<..>` were diagnostics before and still are.
- Findings / open questions added to docs/open-questions.md: none
- Verification: probes under /var/tmp/sentinel/p744 compared with JVM Kotlin (normal and --prod); goldens `result_widened`, `result_widened_unsupported` and the existing ones that use `Result`; rt `gofmt`, `go vet`, `go test`; :compiler:backend:test, :compiler:driver:test, :compiler:frontend-bridge:test, :stdlib:checkStdlib
