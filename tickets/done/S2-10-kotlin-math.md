# S2-10 · `kotlin.math` → Go `math`

| Field | Value |
|---|---|
| Stage / WP | S2.9 (plan) |
| Depends on | S2-06 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#inline-first-stdlib-s2 |

## Goal
Map `kotlin.math` functions and constants to Go `math` (and `math/bits` where useful) through `@GoIntrinsic`.

## Scope
- in: `abs`, `sqrt`, `pow`, `floor`, `ceil`, `round`, `min`, `max`, `sin`/`cos`/`tan`/`atan2`, `ln`, `log10`, `exp`, `hypot`, `sign`, `PI`, `E`, `Double.isNaN`/`isInfinite`, `coerceIn`/`coerceAtLeast`/`coerceAtMost`
- in: `Int`/`Long` `abs`/`min`/`max` as inline expressions (Go 1.21 builtin `min`/`max`; `abs` as if-expression)
- in: `Double` ↔ `Int` conversion at the call sites (`math.Sqrt(float64(x))`) explicit in Kotlin already
- out: `BigInteger`/`BigDecimal`, `Random`, bit ops (`countOneBits`) beyond `shl/shr` (post-POC); `Float` variants wrapped with conversions only if trivial

## Deliverables
- `stdlib/src/kotlin/math/Math.kt` (new) – intrinsic declarations + constants
- `tests/golden/math.kt` + `.out` + `.go` (new)
- `tests/golden/math_special.kt` + `.out` (new) – NaN, infinity, negative zero, `round` half cases

## Acceptance criteria
- [ ] `sqrt(x)` → `math.Sqrt(x)`; `import "math"` once; no wrapper
- [ ] `max(a, b)` on `Int` → `max(a, b)` builtin (go.mod Go 1.27 allows it)
- [ ] `PI` → `math.Pi`
- [ ] `round(2.5)` matches Kotlin (banker's rounding: `math.RoundToEven`), asserted in `.out`
- [ ] `abs(Int.MIN_VALUE)`-style edge documented
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- pitfall: Kotlin `round` is half-even, Go `math.Round` is half-away; use `RoundToEven`
- pitfall: `x.pow(2)` with `Int` exponent: Kotlin has `Double.pow(Int)`; convert with `float64()`
- pitfall: Go unused import if every use is const-folded; ImportCollector registers on emission only
- pitfall: `%` on floats is not Go (use `math.Mod`; ties to S1-01)
- pitfall: naming: Kotlin local named `math` collides with the package; S1-10 reserved-name rule
- dialect.md: math function list and rounding mode

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `kotlin.math` in `stdlib/src/kotlin/math/Math.kt`: `@GoIntrinsic` mappings to `math` (`sqrt`, `pow` (Double and Int exponent), `floor`, `ceil`, `round` (`math.RoundToEven`), `sin`, `cos`, `tan`, `atan2`, `ln`, `log10`, `exp`, `hypot`, `abs` (Double)), the constants `PI` / `E` (`math.Pi`, `math.E`), `min` / `max` on Int, Long, Double (Go builtins), and inline `abs` (Int, Long) and `sign`. `Double.isNaN()` / `isInfinite()` in `math/DoubleMembers.kt` (package `kotlin`). `coerceIn` / `coerceAtLeast` / `coerceAtMost` in `math/Coerce.kt` (package `kotlin.ranges`, Int, Long, Double). Docs: `docs/dialect.md#kotlinmath-s2-10`.
- Deviations from ticket/spec (+ ADR link):
  - `PI` and `E` are declared as `@get:GoIntrinsic("(math.Pi)")`: a bare `math.Pi` template is a function name and was emitted as a call (Q83); the parentheses stay in the output.
  - `Double.isNaN()` / `isInfinite()` are extensions in package `kotlin`, not members, because `Primitives.kt` (not this ticket's file) has no members (Q84).
  - The `coerce*` functions are `Int`, `Long`, `Double` only (no `Comparable` version, Q84). `coerceIn` with `min > max` returns `min` (S4 for the exception).
  - `Float` variants, `Int.pow`, `roundToInt` and the other conversions are not provided (documented as not yet).
  - `abs` of the smallest `Int`/`Long` wraps as in Kotlin (documented, not a deviation).
- Findings / open questions added to docs/open-questions.md: Q83 (bare getter templates are calls), Q84 (Double members / Comparable coerce).
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=math`, `-Pcase=math_special` → PASS (gofmt and vet clean, stdout matches). `.go` read: `math.Sqrt`, `math.Pow(x, float64(n))`, `math.RoundToEven`, the `max` / `min` builtins, one `import "math"`, the inline `abs`. `./gradlew :stdlib:checkStdlib` → no errors (the `MUST_BE_INITIALIZED` suppression added to `math/Math.kt`).
