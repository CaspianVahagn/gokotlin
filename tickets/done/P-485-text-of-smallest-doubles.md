# P-485 · **Silently wrong.** `println(4.9E-324)` prints `5.0E-324`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (numbers) |

## Goal
The text of every `Double` and `Float` is the text of JVM Kotlin.

## Evidence (Q1211)
Go's shortest text has one digit (`5e-324`), Java's `Double.toString` takes at least two and picks the closest: `4.9E-324`. The same is possible for other values whose shortest text has one digit (`2.0E-3` is fine, both agree).

## Scope
- in: `rt`'s text of `Double` and `Float` (println, templates, `toString`, `joinToString`, `StringBuilder.append`), constants folded by the compiler
- in: a comparison with the JVM over random bit patterns (some millions, both types), subnormals and powers of ten; the fix costs nothing for ordinary values (benchmark before and after)

## Acceptance criteria
- [x] no difference in the comparison; rt unit test with the found cases
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-24. Only **negative** values were wrong (`-4.9E-324` printed `-5.0E-324`, `-1.4E-45f` as `-1.0E-45`): `rt/format.go` counted the sign as a digit of the shortest text, so the two digit rule was skipped. The sign is now taken off first. Positive values and folded constants were already right.

- Comparison with JDK 25 (`Double.toString` / `Float.toString`), no difference in any: all 2^32 `Float` bit patterns (hash per 2^24 block), 50 M random `Double` patterns in both signs, 20 M subnormals in both signs, every power of two +-40 ulps, `k * 10^e` for k 1..999 and e -324..308 +-2 ulps.
- Benchmark `FormatDouble` of ordinary values (machine loaded), before: 489-565 ns/op, 72 B, 5 allocs; after: 361-403 ns/op, 34 B, 3 allocs (`strings.SplitN` / `Replace` on the digit count are gone).
- Tests: cases in `rt/format_test.go`, golden `float_text_small` (output of JVM Kotlin 2.4.21). No dialect change (the documented behaviour now holds), docs site unchanged.
- Verification: `(cd rt && go test ./...)`, `goldenTest -Pcase=float_text_small` pass.
