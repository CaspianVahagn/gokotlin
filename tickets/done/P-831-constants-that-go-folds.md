# P-831 · Constants that Go computes itself: wrong type, overflow, index

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | P-797 |
| Route | major |
| Spec | docs/research/2026-12-compare-with-jvm.md, docs/dialect.md |

## Goal
These programs do what the JVM does:

```kotlin
val x: Long = maxOf(1L, -3L); println("x=${x}")                  // x=1; ours: int given as int64
println(maxOf(Long.MAX_VALUE, Long.MAX_VALUE) shl 3)              // -8; ours: constant overflows int64
("" + 'b' + 0).substring(5)                                       // an exception at run time; ours: invalid argument: index out of bounds
```

## Scope
- in: the causes `constant-max`, `constant-overflow`, `constant-index`
- in: `when (maxOf(-3L, 4000000000L)) { .. }` (int against int64, from seed 2)

## Acceptance criteria
- [x] The small programs as golden cases, same output as the JVM, normal and `--prod`
- [x] The lines of the causes are gone from `tests/compare/known.txt` and `causes.txt`, and `./gradlew compareJvm` finds nothing new
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-797 (2026-12-29) with generated programs, not caused by 0.22.0-alpha as far as known.

## Completion note
- Date: 2026-12-30
- One rule: `GoConstants` is the model of what Go sees as a constant expression, and every place that has to know it asks there. It did not know Go's `max` / `min` (`maxOf`, `minOf`) and the text of a template, a `+`, `toString()` and `trimIndent()` over constants. With these in the model the type of an untyped constant, the overflow, the division by zero, the index and the bounds follow the rules that the other constants have (P-479); `IntrinsicLowering.rejectedBounds` also looks at the value of a block (`run { x = 1; "ab" }.substring(4)`), whose statements stand before it in Go (`GoConstants.ofValue`).
- An untyped constant on the left of a shift by a variable takes its type from where the shift stands (`float64(1 << n)` is an error of Go, `int8(300 >> n)` too): `codegen/ShiftedConstants.kt` finds these places in the IR and the constant is written with its type there only (`float64(int(1) << (n & 63))`). Other shifts keep `1 << (n & 63)`.
- `maxOf(..)` is a constant for Go and none for Kotlin: a default value that the callee stores and the entry constants of a class ask `GoConstants.isKotlinConstant` too, so their Go is as before.
- Also repaired by the rule, silently wrong before: `maxOf(0.1, 0.05) + 0.2` was `0.3` (Go computes constants exactly), `0.30000000000000004` on the JVM.
- Goldens: `constant_max_types`, `constant_overflow`, `constant_index`, `constant_shifts`; `.out` from the JVM. Changed: `maxof_builtin`, `stdlib_float_math` (a `max` with a negative literal has the conversion that one with positive literals had: `int64(max(-1, 5))`), `numeric_edges` (`int64(-1) >> n` instead of `int64(-1 >> n)`), `coerce_range` (limits `"b" + ""` are known to be in order, as literals are: no `rt.CheckRangeOf`).
- Known differences that stay: `IntArray(-2)` is an `IllegalArgumentException` (dialect), a shift has 64 bits (D1).
- Verification: (2026-12-30, one run for P-831 and P-833 together): `goldenTest` 1271 passed, 3 failed, all golden differences of P-833 explained there; the 3 were updated and pass as single cases, the full run was not repeated. `goldenProdTest` 1259 passed, 0 failed, 15 skipped by design. `:compiler:backend:test` 53, `:compiler:driver:test` 359 (2 skipped), `:compiler:frontend-bridge:test` 98, 0 failed; `:stdlib:checkStdlib` up to date (no stdlib change). `compareJvm`, 1000 programs of seed 1: 990 valid, 955 the same (948 before), no line of the three causes left. `s1p0138` compiles and shows `empty-sublist` now. Seed 2, 250 programs: no constant cause.
