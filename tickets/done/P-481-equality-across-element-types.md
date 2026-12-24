# P-481 · **Silently wrong.** Equality of lists, sets and maps with different static element types

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | P-476 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`==` of two collections depends on their elements, not on the static element type that the Go slice or map got.

## Evidence (reproduced with 0.18.0-alpha, silently wrong)
- Q1186: `val xs: List<Int?> = listOf(1, 2); val ys: List<Any?> = listOf(1, 2); val zs: List<Any> = listOf(1, 2); val ws: List<Int> = listOf(1, 2)`: `xs == ys`, `ws == xs`, `ws == zs` are false, Kotlin true. The same for maps (`Map<String, Any>` with `Map<String, Int>`), two lists held in an `Any`, nested lists, value classes. `collectionEquals` in `rt/equals.go` compares the Go types first
- Q1185: `class X(val n: Int) { override fun equals(other: Any?) = other is Int && other == n }`, `fun <A, B> eq(a: A, b: B) = a == b`, `eq(X(5), n)` with `n: Int?`: false, Kotlin true (the `equals` gets the box)
- Q1162: `listOf<UByte>(200u).hashCode()` is -25, Kotlin hashes the unsigned value; check that `==` and `hashCode` agree for a `List<UByte>` and a `List<Any>` of the same values

## Scope
- in: `==`, `equals`, `contains`, `indexOf`, keys and values of maps, `assertEquals`, properties of data classes; `hashCode` consistent with it
- in: `Int` 1 and `Long` 1L stay different, as in Kotlin
- in: the typed comparisons of P-472 (`slices.Equal`, `rt.EqualsRef`) stay for equal static types: no cost there (numbers before and after). No new reflection where the types are known; `rt.Equals` of two `any` already reflects
- in: `Any?.hashCode()` (0 for null) is missing in the stdlib, unlike `Any?.toString()` (P-462): add it
- in: `setOf<Any>(..)` stays the diagnostic it is

## Acceptance criteria
- [x] every case above is a golden (or a row of one) with the output of JVM Kotlin; variants of the same shape probed, new failures fixed here or reported as a finding
- [ ] no Go that does not type-check and no silent difference is left for these shapes; what stays unsupported is a diagnostic with a position Met but for Q1221, moved to P-486.
- [x] the Q rows are closed, `docs/dialect.md` and `CHANGELOG.md` updated
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-24
- Summary: `rt.collectionEquals` compares elements when the Go types differ (`[]int`, `[]*int`, `[]any`; Go maps with each other and with `HashMap` / `HashSet`), a nil inside a value is null unless the static type says otherwise (`TypeMapper.equalityNulls` / `hasNonNullInside`, `rt.EqualsNulls`). A hand-written `equals` that tests its argument for a value type or passes it on starts with `rt.Unbox[T]` / `rt.Erase` (`EqualsArgument.kt`). Two instances of a generic data class with different type arguments compare their properties (`partsOfBox()`). Arrays as elements compare by identity (`rt.SameArray`, `rt.EqualArrayLists`). The entries of a map are a set (`rt.EntrySet`). `Any?.hashCode()` in the stdlib. The typed comparisons of P-472 are unchanged for equal static types.
- Q1162: the ticket's premise was wrong. `UByte.hashCode()` of the JVM is the signed byte, so -25 is Kotlin's hash of `listOf<UByte>(200u)`. Wrong were the hash of a single `UByte` / `UShort` (200, now -56) and the text of the list (`[-56]`, now `[200]`).
- Goldens: `collection_equality_types`, `equals_argument_box`, `nullable_hash_code`, `array_element_identity`, `for_loop_element_type`, `collection_stored_as_wider_element` (output of JVM Kotlin 2.4.21). A generated table of the pairs of static types (2401 rows) equals the JVM but for 4 identity hashes of enums.
- Deviations: line 23 of `data_class_typed_members.out` changed (1130 to 874): that case imports Go packages, so its output was never the JVM's; JVM Kotlin gives 874 for the class alone.
- Not met: an array in an `Any`, a `Pair`, a type parameter value or two lists deep is still compared by its elements (JVM: identity), as before this ticket: Q1221, documented in `docs/dialect.md`.
- Findings: Q1220 and Q1223 (Go that did not compile, fixed here), Q1221 (open).
- Verification: `rt`: gofmt, `go vet ./...`, `go test ./...` pass. `:compiler:goast:test`, `:compiler:backend:test`, `:compiler:driver:test`, `:cli:test` pass. `goldenTest` 788 passed, 0 failed, 0 skipped; `interopTest`, `launcherSync`, `launcherCheck` pass (`gokt/` unchanged). Copies of the five demo projects: generated Go identical to the start state, vet and tests pass; parity goktmark 1944/0, nats-gokt 25/0, gokt-mqqt 31 same / 6 documented / 0 different; gokt-realword differs in one response, `/health` (commit hash of the build, the copy has no `.git`), the same with the start-state compiler. After that run one line of `rt.collectionEquals` changed (the byte check only for different Go types): `rt` tests and six equality goldens rerun, pass.
- Benchmarks (medians of 6, start state / now, not an idle machine): `slices.Equal` 6.5 / 7.1 ns, `rt.EqualsRef` list 12.9 / 11.0 ns, `rt.Equals` class 22 / 19 ns, value class 19 / 20 ns, boxes 25 / 30 ns (25 / 26 in the run before; that path did not change), list of 4 classes 176 / 194 ns, list of ints 409 / 309 ns. Allocations unchanged.
