# P-96 · `MutableList<T?>.add(expr)` of a value type emits an unboxed append (invalid Go)

| Field | Value |
|---|---|
| Stage / WP | post-POC (codegen bug, found while building a playground app with v0.2.0-alpha.5) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md#collections-s2-03, #nullability-s3-09 |

## Goal
Adding a non-null expression of a value type to a list with a nullable element type compiles to valid Go (`append(xs, rt.Ptr(...))` or a boxed temporary), as a typed local already does.

## Scope
- in: `MutableList<Double?>.add(f())`, `MutableList<Int?>.add(1 + 2)` and the other element-boxing call sites of `add` / `addAll` / `set` / `xs[i] = v` / `listOf<Int?>(f())` if they share the bug.
- out: —

## Repro (gokt v0.2.0-alpha.5)
```kotlin
fun half(x: Double): Double = x / 2

fun main() {
    val xs = mutableListOf<Double?>()
    xs.add(half(3.0))
    val ys = mutableListOf<Int?>()
    ys.add(1 + 2)
    println(xs)
    println(ys)
}
```
`gokt build` succeeds, `go build` fails:
```
Main.kt:5:18: cannot use Half(3.0) (value of type float64) as *float64 value in argument to append
Main.kt:7:18: cannot use 1 + 2 (untyped int constant 3) as *int value in argument to append
```
Workaround: `val v: Double? = half(3.0); xs.add(v)` compiles and runs correctly.

## Acceptance criteria
- [x] golden case `nullable_list_add_value` (the repro, plus `addAll` / `set` / index assignment variants) prints `[1.5]` / `[3]`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Violates "never silently wrong Go": the compiler accepts the program and the error only shows in `go build`.

## Completion note

- Date: 2026-12-06
- Summary: the element argument of a `@GoIntrinsic` call whose parameter is a type parameter is now converted against the substituted type (`intrinsicArg` in `compiler/backend/src/main/kotlin/gokotlin/backend/IrToGo.kt`). When that type is a nullable value type (`Int?`, `Double?`), a non-null value goes through `exprAs`, which boxes it with `rt.Ptr(...)` (typed `rt.Ptr[T]` for untyped constants when Go's default type differs). One change covers `MutableList.add`, `set` (including `xs[i] = v` and `xs.set(i, v)`), and any other intrinsic taking a `T` element. `addAll` and `listOf<Int?>(...)` already went through the element conversion and needed no change.
- Deviations: none. No ADR; `docs/dialect.md` already states the boxing rule (S3-09), so no line added.
- Findings: none.
- Verification:
  - `./gradlew --offline goldenTest -Pcase=nullable_list_add_value` -> pass (output `[1.5]`, `[3]`, `[0.5, 2.0]`, `[6, 7]`, `[6, 7, 4, 5]`, `[7]`)
  - `./gradlew --offline check` -> pass (309 goldens, 9 export cases; no other `.go` changed, `-PupdateGolden` was not used for them)
  - `gofmt -l tests/golden/nullable_list_add_value/` -> clean
