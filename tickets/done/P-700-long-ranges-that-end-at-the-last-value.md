# P-700 · `for` over a `Long` range that ends at `MAX_VALUE` (or `MIN_VALUE`) never ends

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A counting loop over a `Long` range ends where Kotlin ends it, also at the last value of the type.

## Evidence
Found by the triage of Q44 and Q209, 2026-12-27. **Silently wrong.**

```kotlin
fun end() = Long.MAX_VALUE
var n = 0
for (i in (end() - 2)..end()) { n++; if (n > 5) break }
println(n) // JVM 3, gokt 6
```

The same with the constant end `Long.MAX_VALUE`, with `step 2`, with a range kept in a `val`, and with `downTo Long.MIN_VALUE`. `(end() - 2..end()).toList()` does not return (JVM `[9223372036854775805, 9223372036854775806, 9223372036854775807]`). `Int` is 64 bit, so `Int` ranges to `Int.MAX_VALUE` have the same loop.

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin: `for` over `..`, `downTo`, `step` at both ends of `Long`, `toList()` and `count()` of such a range
- [x] The Go of a loop whose end is known to be smaller is as before
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `lower/RangeLimits.kt` decides whether the source shows an end that can be at the limit of its type: a constant, a `val`, a local `var` with all its assignments, a property (also one that a constructor stores), a parameter default, the result of a program function, branches, `+` / `-`, conversions (depth 8, 200 nodes). `ForLoopsLowering` then prints a loop that ends: `if 0 <= to { for i := int64(0); i != to+1; i++ }` for a start that is a small constant (with a step: `rt.ProgressionLast`), otherwise the existing form of P-12 (`for i, _t1 := a, a <= b; _t1; i, _t1 = i+1, i < b`). `toList()`, `take(n)` and the other functions of a range go through the same loop.
- Which loops change: only those whose end the source shows to be a limit. `0 until n`, `1..n`, `indices`, `downTo`, literal bounds and a parameter `n` keep their Go: of the 401 goldens and debug cases with a `for` or a range one changed, `range_collection_functions` (`(0u..UInt.MAX_VALUE).take(2)` through a temporary; the old Go ended only because of `take`).
- Benchmark (100k iterations, best of 12, loaded machine): xor of the index 46.6-54 us plain, 62-64 us with the test before the step, 47-50 us with `!=`; sum of an array 81-99 / 85-98 / 87-93 us; `i*i%k == 7` 681 / 677 / 685 us. So a body that does anything is the same; an empty one is up to a third slower in the first form.
- Not covered (documented in dialect.md, Won't fix in CHANGELOG): a limit that only a caller passes (`fun f(e: Long) { for (i in e - 2..e) }`) or that is read or computed at run time. The guard would cost every loop over a parameter.
- Deviations: none.
- Findings: Q44 and Q209 closed.
- Verification: probe against JVM Kotlin (57 lines, also `--prod`), golden `range_overflow_visible` (new), the goldens above.
