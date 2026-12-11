# P-231 · Stdlib gaps: `String.toLongOrNull()`, `List.subList` / `takeLast` / `dropLast`, `ByteArray + ByteArray` (GK-056, GK-057, GK-076, GK-086)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | `docs/dialect.md` (stdlib lists, arrays paragraph), `stdlib/src/kotlin/text/Strings.kt`, `stdlib/src/kotlin/Array.kt`, the `List` extensions in `stdlib/src/kotlin/collections/` |

## Goal
JVM Kotlin that uses these everyday functions compiles unchanged. Each one is reproduced on master as `Unresolved reference`.

## Scope
- in: `String.toLongOrNull()` (+ `radix` overload, like `toIntOrNull`); `List<T>.subList(from, to)`, `List<T>.takeLast(n)`, `List<T>.dropLast(n)`; `operator fun ByteArray.plus(ByteArray)` (and `plus(Byte)` if cheap). `ByteArray.copyOfRange` already exists.
- out: other missing stdlib functions (file a Q row per gap found on the way).

## Acceptance criteria
- [ ] `"12".toLongOrNull()` is `12L`, `"x".toLongOrNull()` is null, overflow beyond Int range works (`"9999999999"`)
- [ ] `subList(1, 3)` re-slices with a full slice expression `xs[1:3:3]`, so an `add` to a `MutableList` built from it cannot write into the source (the view shares memory, as on the JVM, for reads); documented in `docs/dialect.md`
- [ ] `takeLast(n)` / `dropLast(n)` clamp like `take` / `drop` (negative count: same rule as the existing `drop`/`take`, documented); the result is a new list (a copy)
- [ ] `a + b` of two `ByteArray` is one `append` into a new slice; golden covers all five functions
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in genki P3/P4/P5; workarounds tagged GK-056/057/076/086 in genki. `List.dropLast` absent while `Array.dropLast` exists (GK-086).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `String.toLongOrNull()` / `toLongOrNull(radix)` are `@GoIntrinsic`s of the new `rt/strutil.ParseInt64OrNil` / `ParseInt64OrNilRadix` (`*int64` or nil, `+`/`-` sign, null beyond the Long range, radix 2..36 else `IllegalArgumentException`; table-driven Go tests) in `stdlib/src/kotlin/text/Strings.kt`. `List<T>.takeLast(n)` / `dropLast(n)` are inline copy loops beside `take` / `drop` in `stdlib/src/kotlin/collections/Transforms.kt` (clamped; a negative count takes / drops nothing, as `take` / `drop` and the array forms). `List<T>.subList(from, to)` is the intrinsic `$0[$1:$2:$2]` (a view for reads; capacity ends at `to`, so an `append` to it or to a `MutableList` made from it copies); `IntrinsicLowering.badConstantSubListBounds` binds constant bounds that are negative or out of order to locals so Go does not reject them at compile time (run-time `IndexOutOfBoundsException` instead). `operator fun ByteArray.plus(ByteArray)` / `plus(Byte)` in `stdlib/src/kotlin/Array.kt`: `append(append(make([]int8, 0, len(a)+len(b)), a...), b...)`, one allocation, never the memory of either operand. Golden `stdlib_gaps_p231` covers all five functions (side-effect order of the bounds and operands, empty inputs, the view, clamping, negatives, constant bounds, `+=`). `docs/dialect.md`: arrays paragraph, Transforms table + `subList` bullet + copy semantics + differences, String table and nullable table, "not there" list.
- Deviations from ticket/spec (+ ADR link): `a + b` is two nested `append`s into one pre-sized `make` (one allocation) instead of a single `append`: `append(a[:len(a):len(a)], b...)` would return `a` itself when `b` is empty, and `slices.Concat` gives a nil slice (a `null`) for two empty arrays. `subList` is a read-only `List` also for a `MutableList` receiver (Q593). No ADR.
- Findings / open questions added to docs/open-questions.md: Q592 (`+` of the other arrays), Q593 (`subList` write-through / regrown source / exception class), Q594 (pre-existing: constant out-of-order bounds of `substring` / `copyOfRange` fail `go vet`).
- Verification: `mise exec -- ./gradlew :stdlib:checkStdlib` -> pass; `mise exec -- ./gradlew goldenTest -Pcase=stdlib_gaps_p231` (also `stdlib_gaps_genki2`, `stdlib_collection_gaps`, `array_slice_ops`) -> pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` -> pass. Full gate left to the sentinel.
