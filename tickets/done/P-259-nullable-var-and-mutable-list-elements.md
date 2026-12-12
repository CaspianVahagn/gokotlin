# P-259 · Generated Go that does not compile: a non-null value assigned to a top-level `var x: String?`, the elements of a `List<MutableList<T>>`; `MutableList?` safe calls

| Field | Value |
|---|---|
| Stage / WP | backend (dogfooding findings of the native `gokt`) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (nullable types, ADR-0003; nullable collections, ADR-0019); Q631 |

## Goal
Three constructs that the launcher's binder port (P-253) hit compile to Go that builds (or are compiled at all):
1. `private var cached: String? = null` at top level, then `cached = id` with `val id: String`: the Go is `cached = id` for a `var cached *string` (`cannot use id (variable of type string) as *string value`); `gokt build` exits 0 and `go build` fails. The same assignment to a `String?` property of a class compiles (`rt.Ptr`).
2. `val out = ArrayList<MutableList<String>>()` and `for (b in out) b.size`, `"a" in b`, `listOf("x") + b`: the loop variable is the `*[]string` of the box and is used as a slice (`invalid argument: b (variable of type *[]string) for built-in len`); `gokt build` exits 0.
3. `m[k]?.distinct()` with `m: HashMap<String, MutableList<String>>`: `unsupported: implicit cast from kotlin.collections.MutableList? to kotlin.collections.List (S3-08)`; a diagnostic, not wrong Go, but a plain Kotlin call.

## Scope
- in: the three, a golden case each (with `go vet` of the output), the launcher's work-arounds removed (`generatorId` member instead of a top-level `var` in `launcher/src/main/kotlin/Binding.kt`, the `List<List<String>>` batches of `GoBinder.probe`, the `?: return` of `PackageIndex.interfacesSatisfiedBy` in `StubTypes.kt`), `launcherSync`.
- out: —

## Acceptance criteria
- [x] goldens: a top-level nullable `String`, `Int` and class var assigned a non-null value (and read back); a `for` over a `List<MutableList<T>>` / `ArrayList<MutableList<T>>` using `size`, `in`, `+`, indexing; a safe call of a collection function on a `MutableList?` / `List?` map value
- [x] `gokt build` of a construct that would give Go that does not compile reports a diagnostic instead (CLAUDE.md: never silently wrong Go)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Repro (a project with only this `Main.kt`, `gokt-jvm build`, then `go vet ./gen/...`):
```kotlin
private var cached: String? = null
fun remember(s: String): String { val known = cached; if (known != null) return known; val id = s + "!"; cached = id; return id }
fun batches(): Int { val out = ArrayList<MutableList<String>>(); out.add(ArrayList()); var n = 0; for (b in out) n += b.size; return n }
fun main() { println(remember("x")); println(batches()) }
```

## Completion note
- Date: 2026-12-12
- Summary:
  1. **Top-level nullable `var`.** A write of a package variable converts the value to the property's type, as the write of a class field already did: `IrToGo.setField` (the backing field of a top-level or companion property, also inside a custom setter) and the default setter call (`CalleeKind.PropertyWrite`, also a lazy companion's and a top-level `lateinit` write) use `exprAs(value, <property type>)` instead of `expr(value)`. `cached = id` of a `String?` is `cached = rt.Ptr(id)`, `big = 5` of a `Long?` is `big = rt.Ptr[int64](5)`; a class-typed `var origin: Point?` was already right and stays `origin = p`. An object's property (`Cache.hits = n`) was already a field write with `exprAs`.
  2. **Elements of a `List<MutableList<T>>`.** `MutableLists` (ADR-0004 analysis) no longer takes the variables of a range loop (`RANGE_VALUE` / `RANGE_KEY` / `RANGE_PAIR`: list, array, map values and `(k, v)`, set, sequence, channel, `withIndex()`, an inlined `forEach { b -> }`) for private lists: the loop has no initializer for them, so the analysis saw no non-fresh store, but they hold the box the collection holds. Now `len(*b)`, `slices.Contains(*b, x)`, `range *b`, `(*b)[0]`, and `b.add(x)` is `*b = append(*b, x)`, which changes the element in the outer collection as in Kotlin (before, had it compiled, the append would have been lost).
  3. **`MutableList?` safe calls.** `IrToGo.typeOperator`: the implicit cast (smart cast) of a `MutableList<T>?` to the read-only `List<T>` / `Collection<T>` of a receiver (`m[k]?.distinct()`, `n?.map { }`, `joinToString`) is the slice in the box (`_t3 := *_t1`), to a `List<T>?` `rt.ListOrNil(box)`; it applies only when the Go element types are equal, any other cast keeps the S3-08 diagnostic.
  4. **Launcher stand-ins removed:** `GoBinder.generatorId` (the identity is cached in a top-level `private var generatorIdentity: String?` of `stubGeneratorIdentity()`), the start-index batches of `GoBinder.probe` (now an `ArrayList<MutableList<String>>`, same batching), the `?: return` of `PackageIndex.interfacesSatisfiedBy` (now `satisfied[qualified]?.distinct()?.sortedWith { } ?: emptyList()`). `:cli:installDist launcherSync` regenerated `gokt/Binding.go` and `gokt/StubTypes.go`.
- Goldens: `toplevel_nullable_var` (`String?`, `Int?`, a class, `Long?` constant, a public `String?` written `null` and back, a companion's and an object's property, each read back), `mutable_list_elements` (`for` over `ArrayList<MutableList<String>>` and `List<MutableList<Int>>` with `size`, `in`, `+` on both sides, indexing, `add` through the loop variable seen in the outer list, nested `for`, `withIndex()`, `(k, v)` and `values` of a `HashMap<String, MutableList<String>>`, a destructured `Pair<MutableList<Int>, String>` element, inlined `forEach`; an `Array<MutableList<String>>` and a `List<MutableList<Int>>` result of a function were checked in a scratch case, not kept), `nullable_mutable_list_safe_call` (`distinct`, `size`, `contains`, `joinToString`, `forEach`, `isEmpty`, `toSet`, `sumOf`, `let`, `first`, `filter`, `indexOf`, `sorted`, `toList`, `add`, `last` on a `HashMap<String, MutableList<String>>` value present and missing; `sorted` / `first` on a `Map<String, List<Int>>` value; a `MutableList<Int>?` local with `sum`, `reversed`, `any`, chained `?.distinct()?.size`). Every `.out` was checked by hand against Kotlin semantics; `go vet` is clean (runner stage).
- Deviations: none. No request-format change (no compile-request field touched).
- Findings: Q646 (stdlib gaps met while writing the goldens: `List<T>?.orEmpty()`, `MutableList.asReversed()`, destructuring of a list). Q631 moved to `docs/close_questions.md` (resolved).
- Verification:
  - `./gradlew goldenTest -Pcase=<each new case>` -> PASS (3/3), `-PupdateGolden` wrote the `.go` files
  - `./gradlew :compiler:backend:test` -> pass
  - `./gradlew :cli:installDist launcherSync` -> gokt/ regenerated (Binding.go, StubTypes.go); `./gradlew launcherCheck` -> `check-launcher: OK`
  - `./gradlew goldenTest` (all cases) -> 485 passed, 0 failed, 0 skipped

