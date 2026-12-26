# P-650 · `==` of a type parameter that is a `Double`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`a == b` of a generic value compares a `Double` / `Float` as Kotlin's `equals` does (NaN equals NaN, -0.0 is not 0.0).

## Evidence
2026-12-26, found while doing P-610: `inline fun <T> eq(a: T, b: T) = a == b; println(eq(Double.NaN, Double.NaN))` prints `true` on the JVM, `false` in gokotlin, without a message. `contains` of a list of NaN agrees. P-610 works around it for `Array<Double>.allEqual` with an overload; `allEqualBy` with a `Double` key is affected.

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-26.

The IR already tells the two comparisons apart: `ieee754equals` for operands that Kotlin knows as Doubles, `EQEQ` for everything else. After inlining, `EQEQ` of two Doubles is Kotlin's `equals`.

- `==` / `!=`: `rt.EqDouble` / `rt.EqFloat`, with a `T?` `rt.EqPtrDouble` / the new `rt.EqValDouble` (and `Float`). It stays Go's `==` beside a constant that is neither zero nor NaN. The rule for the generated `equals` of data classes is now this general one.
- `<`, `<=`, `>`, `>=` and `compareTo` of a `T : Comparable<T>`: `rt.CompareDoubles(a, b) < 0`, also for an explicit `compareTo` of Doubles, which was `rt.Compare`. In a benchmark of the two on one machine, `rt.Compare` took 22 ns and one allocation per call.
- `x in a..b` of a `T : Comparable<T>` (`ClosedRangeLowering`): the generic `T.rangeTo` orders by `compareTo`, `Double.rangeTo` as IEEE.
- An inlined `a.compareTo(b)` whose `T` is a primitive was refused ("call to kotlin.Comparable.compareTo has no Go mapping") and compiles.
- `==` of a `T : Double` is a diagnostic: Kotlin compares as IEEE, Go has an `any`.
- Stdlib: `coerceIn`, `coerceAtLeast`, `coerceAtMost` of `Float` and `coerceIn(range)` of `Double` and `Float` are functions of their own, since Kotlin compares as IEEE there and the generic ones no longer do. The overloads of `allEqual` for `Array<Double>` and `Array<Float>` (the way around in P-610) are gone.

Goldens: `generic_equality_floats`, `generic_order_floats` (output of JVM Kotlin), `generic_equality_floats_unsupported`.

Findings: P-663 (type tests of an inlined primitive), P-664 (order of Doubles in arrays and sequences, silently wrong), P-665 (missing `Float` overloads, `compareValuesBy`).

Verification: 355 goldens (every case with a `float64`, `float32`, callable reference or Go binding), 17 of them (all changed and new ones) with `--prod` too; unit tests of backend, driver and frontend-bridge; `checkStdlib`; `go vet` and `go test` of `rt`. The full `goldenTest` is the batch gate.
