# P-151 · Stdlib gaps from genki: bytes and strings, `MutableList.sort`, `assertNotNull` contract (GK-009, GK-012, GK-013)

| Field | Value |
|---|---|
| Stage / WP | S2 stdlib gaps, genki findings 2026-12-10 |
| Priority | high (owner 2026-12-10: fix in the current batch) |
| Depends on | — |
| Route | drone |
| Spec | `docs/dialect.md` Bytes (S5-07, ~line 1697), `stdlib/src/kotlin/Array.kt` (bytes section ~line 497), `stdlib/src/kotlin/test/Assertions.kt`, `stdlib/src/kotlin/Preconditions.kt` (contract pattern) |

## Goal
The JVM-Kotlin forms genki reached for compile and give direct Go: `"x".toByteArray()`, `String(bytes)`, `bytes.decodeToString()` on a `List<Byte>` (one conversion, no double copy), `names.sort()`, and `assertNotNull(x)` smart-casts `x`.

## Scope
- in:
  - GK-009: `String.toByteArray(): ByteArray` (UTF-8, same as `encodeToByteArray`), `fun String(bytes: ByteArray): String` (top-level, as Kotlin's `kotlin.text.String(ByteArray)`), `List<Byte>.decodeToString(): String` as one conversion (`string(rt.Bytes(b))` or `rt.DecodeToString(b)` directly, not `slices.Clone` first). Today `bytes.toByteArray().decodeToString()` prints `rt.DecodeToString(slices.Clone(rt.Int8s(...)))`.
  - GK-012: `MutableList<T : Comparable<T>>.sort()`, `sortDescending()`, `sortBy { }`, `sortByDescending { }`, `sortWith(comparator)` where missing (mirror `Array.sort` ~line 525 and `sortedBy` / `sortedWith` of P-121: `slices.Sort` / `slices.SortStableFunc`).
  - GK-013: `assertNotNull` (both overloads), `assertTrue`/`assertFalse` if Kotlin declares contracts on them, with `contract { returns() implies (actual != null) }` like `Preconditions.kt`.
- out: `Charset` parameters (`toByteArray(Charsets.UTF_8)`): note as Q row if not trivial.

## Deliverables
- `stdlib/src/kotlin/Array.kt` (bytes section) or `stdlib/src/kotlin/text/Strings.kt`, collections sort file, `stdlib/src/kotlin/test/Assertions.kt`
- goldens: `bytes_strings_jvm_forms` (new), `mutable_list_sort` (new), a `kotlin.test` golden or e2e `kotlin_tests` case using `assertNotNull(x)` then `x.field` without `!!`

## Acceptance criteria
- [ ] `String(bytes)`, `"x".toByteArray()`, `list.decodeToString()` compile; the Go for `list.decodeToString()` has no `slices.Clone`
- [ ] `names.sort()` sorts in place (`slices.Sort(*names)` or the private-list form), the other sort variants likewise
- [ ] `val u = find(); assertNotNull(u); println(u.name)` compiles without `!!`
- [ ] `docs/dialect.md` Bytes and collections sections + docs site (`guide/strings.mdx`, `guide/collections.mdx`, `guide/testing.mdx`, `reference/agents.md`) updated; `pnpm run publish`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-10
- Summary: `stdlib/src/kotlin/Array.kt` bytes section: `String.toByteArray()` (`rt.EncodeToByteArray`), `List<Byte>.decodeToString()` (`rt.DecodeToString`, one conversion, no `slices.Clone`). `stdlib/src/kotlin/text/Strings.kt`: top-level `String(bytes: ByteArray)` in `kotlin.text` (`rt.DecodeToString`; resolved without import, the golden passes). `stdlib/src/kotlin/collections/MutableCollections.kt`: `MutableList<T : Comparable<T>>.sort()` (`slices.Sort`, `rt.SortInPlace` for a class), `sortDescending()`, `sortBy { }`, `sortByDescending { }` (inline over `sortStableInPlace`, stable). `sortWith` already existed. `stdlib/src/kotlin/test/Assertions.kt`: `kotlin.contracts.contract` import; `returns() implies (actual != null)` on both `assertNotNull` overloads; `returns() implies actual` / `!actual` on `assertTrue` / `assertFalse`.
- Deviations: `sortDescending` / `sortBy` use the stable Kotlin comparator (no `slices.Reverse` form), so a `Double` NaN is not placed last / first as in `DoubleArray.sortDescending()`: see Q497. `String.toByteArray(charset)` is not added (Q496). `List<Byte>.toByteArray()` keeps `slices.Clone` (it is a copy by contract).
- Findings added: Q497 (NaN order of MutableList descending sorts), Q498 (dead `if false` branch from the inlined `messagePrefix` with a literal message, in `assertNotNull(x, "m")` and the other message overloads).
- Goldens added: `bytes_strings_jvm_forms` (`list.decodeToString()` emits `rt.DecodeToString(list)`), `mutable_list_sort` (`slices.Sort(names)`, `slices.SortStableFunc` for the others), `test_assert_not_null` (`assertNotNull(u); u.name` with no `!!`, plus `assertTrue` / `assertFalse`). `.out` files written from the run of the generated module.
- Verification:
  - `goldenTest -Pcase=bytes_strings_jvm_forms`, `-Pcase=mutable_list_sort`, `-Pcase=test_assert_not_null` → PASS
  - full `goldenTest` → 379 passed, 1 failed: `with_index_map` (`[]` vs `[b, c]`, `withIndex` / fusion path, not touched by this ticket; P-150 area)
  - `gradlew build` → fails in `launcherCheck` (`gokt/` stale: `CommandTable.go`, `GradleTasks.go` are P-145's uncommitted edits) and `:cli:test` (P-145's uncommitted `cli/` work); compile and the other JVM tests not affected by this ticket
  - `pnpm run publish` in `../gokotlinDocs` → 64 pages, copied to `documentation-static/`
