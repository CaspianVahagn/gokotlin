# ADR research: collections (P-497, P-498, P-499, P-502, P-503, P-506, part of P-496)

Date: 2026-12-25, on 0.19.0-alpha. Reading only: nothing was compiled or measured. "Inferred" marks a conclusion from reading code. Go below is a sketch, not output.

## 1. Summary

- Most of the gaps are functions nobody has written yet. P-498, P-502, most of P-499 and P-503 and the inline part of P-497 fit today's ADRs.
- P-497: the inliner already gives an `Iterable` body the static type of its argument when the argument is a plain variable. It does not when the argument is a call (`setOf(1, 2).first()`). Closing that hole is the cheapest way: one body per function, no interface, no copy.
- Needs an amendment: a `Set` as an `Iterable` **value** (ADR-0021), an ordered `LinkedHashMap` (D14 / Q197 / Q370), `ArrayDeque` (ADR-0004), ranges as receivers of more functions (P-440 owner limit).
- Should stay unsupported: a `Set` stored as a `Collection`, write-through `subList`, `keys` / `values` / `entries` as live views, `setValue` of an entry, `withDefault`, nullable keys.
- `m += pair` on a `val` map is a missing operator only.
- `sortedMapOf`, `toSortedMap`, `merge`, `compute*`, `replaceAll`, `removeIf` are JVM-only API; the site calls JVM-only parts "outside the dialect". The scope needs one owner word.

## 2. Why it is missing today

| Gap | Recorded reason | Source | Still true? |
|---|---|---|---|
| Functions exist per receiver | `Iterable` was `[]E` and a set is a Go map, so one body could not take both | ADR-0004 §1, §3; Q372 (closed "drop, documented behaviour") | Half. `Iterable` is an interface since ADR-0021, and a `for` over an inlined receiver is lowered by its static type |
| `setOf(..).first()`: "a set is a Go map, not a slice" | "A `Set` as `Iterable` stays reported", without a further reason | ADR-0021 Q124; `IrToGo.kt:5835`; P-415 note | Left over, for `Iterable`. For `Collection` (`[]E`) it is still blocked |
| `Iterable` has only 17 function names, `Set` 20, `List` 93 (own count) | P-214 added "the everyday" ones; the rest is listed as "not yet" | P-214 note; `docs/dialect.md` "Iterable receivers" | Never got to it |
| `Set.containsAll` | "add the other forms when a user needs them" | Q519 (open) | Never got to it |
| `(1..5).fold`, `take`, `zip` ... | P-123 added five functions; a range is no value | `RangeCollections.kt` header; P-123 | Never got to it, for a range written at the call |
| `val r = 1..5; r.map { }`, a range parameter | Owner limited P-440 to the getters | Q1126 (2026-12-21) | Decided |
| `(1..5) == (1..5)`, `toString()` | No recorded reason beyond "a range is never a value" | `Ranges.kt` header | Computable from the bounds |
| Map order, `linkedMapOf`, `LinkedHashSet` | Owner: plain Go maps; "an ordered map would be a second map type at every boundary" | D14; Q197 (2026-12-02); site `decisions/collections` | Decided. The boundary cost is real, see A2 |
| `LinkedHashMap()` compiles without order | Alias; "a real ordered map would be a runtime type and a new ADR" | Q370; CHANGELOG won't-fix row Q197, Q370; P-62 | Decided and documented |
| `toSortedMap` | "a sorted map is not a Go map" | P-22 note; Q207; P-24 ("only if a representation fits") | Decided |
| `keys.removeAll`, `values.removeAll`, `entries.removeAll` | `keys` / `values` are copies; `entries` is a `List` of struct values | Q197; Q208 (2); `Collections.kt` | Decided |
| `subList().clear()` | "a mutable view would need a view type, not a slice" | Q593 (open); P-231 | Blocked still, for a stored view |
| `asReversed` | None (listed as a gap) | Q646 (open) | Never got to it; a live view is blocked by ADR-0004 |
| `iterator().remove()`, `ListIterator` | None; the interfaces are empty shells | `Collections.kt` | Never got to it; not blocked, `rt.PtrIterable` (P-215) already walks the box |
| `MutableSet.addAll` returns `Unit` | An unused flag would be an unused Go local | Q780 (open); P-318 | Probably not: `MutableList.removeAll` already drops an unused result (P-449, `ReturnableBlocks`) |
| `m += pair` on a `val` map | None. `Map.plus(pair)` exists, `MutableMap.plusAssign` does not, so Kotlin reads `m = m + pair` | `MapTransforms.kt`, `MutableCollections.kt`; same case for lists in Q434, for sets in P-395 | Never got to it |
| `ArrayDeque`, `putAll`, `removeFirst`, `reverse` ... | None | — | Never got to it |
| `naturalOrder`, `reverseOrder` | Listed as "not in this section yet" | `docs/dialect.md` Transforms | Never got to it |
| Functions of primitive arrays, `+` | "One `inline fun` per type over `asList()`"; "a ticket when a program needs them" | Q664, Q592 (open) | Never got to it |
| `Random`, `roundToInt` | Out of scope of S2-10; "not yet" | S2-10; `docs/dialect.md` math | Never got to it |
| `Boolean` order, `Nothing` in `runCatching` (P-496) | None | — | Bugs |

**Q198, the snapshot rule.** A `MutableList` kept as a `List` is the slice at that moment: later `add`s do not show, later writes to an index show until an `append` reallocates. Reason: ADR-0004 §3 dereferences the `*[]T` so that a `List` stays a plain `[]T`. Q198 closed it with "documented, no representation change".

## 3. What the ADRs demand of an implementation

| Rule | Source |
|---|---|
| `List` = `[]T`, `MutableList` = `*[]T` or a private `[]T`; `Map` = `map[K]V`; `Set` = `map[T]struct{}` | D13-D15, ADR-0004 |
| Convert at the boundary; Go types stay concrete; no uniform `any` | ADR-0021 |
| Results are new and never nil | ADR-0019 |
| Data class keys are key structs; other keys are `rt.HashMap` / `rt.HashSet`; an operation without a form is a diagnostic | ADR-0024, ADR-0043 §5 |
| No second map form inside generic code, no `Map` interface | ADR-0043 §6 and rejected alternatives |
| A chain is one loop only behind the effect gate; stages are matched by name and **declared** receiver class | ADR-0044 §1; `CollectionChainFusion.kt` `TABLE` |
| Where Go has a rule Go wins (map order is named); else Kotlin's contract; a deviation for cost is a decision of its own, documented, "never a silent result" | ADR-0059 §1-3 |
| Stdlib is inline Kotlin first; `@GoIntrinsic` only when clearly better | CLAUDE.md |

## 4. Fits today's ADRs

### P-497: the ways

How it works now (read in `ReturnableBlocks.collapse`, `ForLoopsLowering.rangeOver`): the receiver of an inlined body becomes a variable of the declared type `Iterable<T>`. If the argument is a variable, it replaces the parameter and `for` sees its real type, `Set`, so it emits `for x := range s`. If the argument is a call, the variable stays, is typed `Iterable<T>`, and the set reaches the diagnostic. Inferred, see E1.

| Way | Fusion (ADR-0044) | Readable Go | Stdlib compile time per program | Overload resolution of existing programs |
|---|---|---|---|---|
| **W1. Lower by the static type of the argument**: the receiver variable takes the argument's type; bodies use only `for` | Unfused until the table reads the argument's type; then the same rows serve all receivers | Same as today: `range s`, counting loop, `range xs` | Small: about one body per missing function, under 1,000 lines (estimate) | Unchanged: `List` / `Set` overloads are more specific and stay |
| W2. Variants generated from one source | Rows per receiver | Same as W1 | Largest: 149 `List` overloads times 4-5 receivers, about 8,000-10,000 more lines (estimate); the stdlib has 9,408 today | More candidates per call; the IDE lists all |
| W3. `rt.Iterable` as the value | None | Bad inside functions: `HasNext()` / `Next()` | Small | Unchanged |
| W4. Replace the `List` functions by `Iterable<T>.x` | The table must be rewritten | Worse for lists: intrinsics, `len` hints and index forms go | Smallest | Same results; most goldens change |

ADR-0032 measured about 0.4 s warm for a frontend run over a 5.7k-line stdlib. W2 could therefore cost the same again on every build; this is an extrapolation (E2).

**Suggestion: W1, with the `List` overloads kept** where they use an intrinsic, an index or a size. W3 is only the answer for values (A1).

```go
first := 0                       // setOf(1, 2).fold(0) { a, x -> a + x }
for x := range map[int]struct{}{1: {}, 2: {}} { first = first + x }
```

- `Map` is not an `Iterable` in Kotlin either. Its few functions (`maxByOrNull`, `minOf`, `onEach`, `firstNotNullOf` ...) stay separate, one `for k, v := range m` each.
- `first`, `elementAt`, `indexOf`, `zip`, `chunked`, `take`, `joinToString` of a set follow Go's random order (D14, ADR-0059 §1). They compile, but their result differs between runs. The probes cannot match the JVM; the docs must say so.
- `addAll(set)`, `containsAll(set)`: overloads or W1, no `Collection` value needed.

### The other parts

| Part | Go it would give |
|---|---|
| P-498 reading functions | inline loops; `binarySearch` with Kotlin's negative result, as an `rt` helper |
| `asReversed()` of a `List` | a copy. It matches Q198 (a kept `List` is a snapshot) but Kotlin documents a view: name it in `dialect.md`, as ADR-0059 §3 asks. Using it as a `MutableList` does not compile |
| `m += k to v`, `m -= k`, `putAll` | `m[k] = v`; `delete(m, k)`; `maps.Copy(m, other)` |
| `removeFirst()`, `removeLast()`, `reverse()`, `fill`, `shuffle` | value read, then `slices.Delete`; `slices.Reverse`; loops |
| `iterator().remove()`, `ListIterator` | an `rt` iterator over the `*[]T` box; taking it makes the list shared (ADR-0004 §2) |
| `m.iterator()` as a value | an iterator over a snapshot of the keys |
| `MutableSet.addAll` as `Boolean` (Q780) | `before := len(s)`, loop, `len(s) > before`; the comparison is dropped when unused |
| `hashMapOf`, `buildSet` | as `mutableMapOf`, `buildMap` |

**Comparators (P-502): no decision needed.**
- `naturalOrder` / `reverseOrder` must be `inline`, so that `T` is concrete and P-468's typed compare applies. As a plain generic function they would stay `rt.CompareValues`, which boxes and throws `ClassCastException` for a class (P-468 note).
- `compareBy(a, b)`: a `vararg` of selectors returns `any` and boxes. Add inline overloads for 2, 3 and 4 selectors; keep the `vararg` form for more.
- `sortedBy` with a nullable key: the selector type becomes `K?`. Goldens change from `<` / `>` to `cmp.Compare`.
- Order of `String` stays Go's (P-417).

**Numbers and arrays (P-503): no decision needed, except `Random`.**
- `roundToInt`: `Int` has 64 bits (D1), so it saturates at the `Long` range, as `toInt()` does (`docs/dialect.md:59`). NaN throws. Not `math.Round`, which gives -3 for -2.5.
- `sort` stability: `slices.Sort` is used only for ordered primitives and `String`, where equal elements cannot be told apart. All other sorts are stable already.
- `sum` / `average`: Kotlin's types (`Byte` and `Short` sum to `Int`, `Float` to `Float`, `average` is `Double`). `Int` sums wrap at 64 bits (D1).
- Primitive arrays: forwarding over `asList()` (Q664). Eight types times about 40 functions is the largest growth of the stdlib in this batch. Measure first (E2).
- `Random(seed)`: Kotlin says the algorithm is "not part of the API contract"; only the same sequence for the same seed within one version is promised. A seeded `math/rand/v2` generator meets that. **The ticket's "cannot give the JVM's numbers" is wrong**: Kotlin uses its own `XorWowRandom`, which could be ported to `rt` with `int32`. Choice, not an ADR matter: `rand.New(rand.NewPCG(seed, 0))` reads like Go; the port gives equal test data. Suggested: `math/rand/v2`, documented.

**P-496:** no decision. An `IndexedValue` already exists as `rt.IndexedValue[T]` (P-129).

## 5. ADR amendments to discuss

### A1. A `Set` as an `Iterable` value (ADR-0021, Q124)

- **Now:** "A `Set` as `Iterable` stays reported." No reason beyond the Go type.
- **Proposed:** "A `Set` given where an `Iterable` is expected is the view `rt.SetIterable[T](s)`; its order is Go's. A `Set` or `Map` is still never a `Collection` (ADR-0004 §3)." The amendment must also cover `rt.HashSet` and key structs (ADR-0024).
- **Cost:** `Iterator()` over a Go map needs a copy of the keys, O(n) once per walk. Existing programs do not change.
- **Alternatives:** keep the diagnostic (`toList()` is the way out, no cost); a set as a `Collection` by copy: rejected, `contains` becomes O(n) and later changes are lost silently.
- **Recommendation:** accept, after W1. It is small and independent of it.
- **Question:** May a `Set` be passed as an `Iterable`, with one copy of its elements per walk?

### A2. `LinkedHashMap` keeps its order (D14, Q197, Q370, CHANGELOG row)

- **Now:** D14: "Iteration order is **not** insertion order (Go semantics). Provide `LinkedMap` in stdlib if needed." Q197: "keep plain Go maps (D14), no ordered map."
- **Judged by ADR-0059:** formally allowed. The deviation is documented, and ADR-0059 "does not reopen documented decisions". In spirit it fails: §1 lets Go win where Go has a rule, and Go has none for a type whose name promises an order. The program gets no message.
- **`mapOf` too:** Kotlin's docs promise the given order for `mapOf`. That remains the D14 deviation.

What happens when an ordered map meets `Map<K, V>`, `map[K]V` in every signature:

| Option | Passed as `Map` / `MutableMap`, stored in a property | Given to Go | Verdict |
|---|---|---|---|
| **a. Distinct type `*rt.LinkedMap[K, V]`, no implicit conversion** | diagnostic: "loses its order; use `toMap()`, or declare it `LinkedHashMap<K, V>`" | the same; `toMap()` is a `map[K]V` | Never silent. Ordinary Kotlin (`val m: MutableMap<..> = linkedMapOf()`) is rejected |
| b. Implicit copy | order lost; for `MutableMap`, writes go to the copy and are lost | copy | Silently wrong |
| c. `rt.HashMap` (ADR-0043) as the carrier | as a; it has the order already | as a | Works, but each lookup runs `rt.HashCode` and `rt.Equals`, slower than a Go map |
| d. `Map` as an interface | works everywhere | converted at every call | Gives up D14 and readable Go; rejected in ADR-0043 |

- For keys that are hashed anyway (`List`, `Double`), `Map<K, V>` already is the ordered `*rt.HashMap`. There a `LinkedHashMap` converts freely.
- Option a in detail: in the frontend `LinkedHashMap` is a real class below `MutableMap`, no longer a `typealias`, so inline `Map` functions resolve. With W1 they run over the ordered type (`for k, v := range m.All()`). Non-inline uses hit the diagnostic. `rt.LinkedMap[K comparable, V]` is an entry slice plus `map[K]int`; the operations follow the table of `HashedCollections.kt`. Data class keys need the key struct at each operation.
- **What breaks:** the launcher returns a `LinkedHashMap` as a `Map` (`launcher/src/main/kotlin/Serve.kt:306`, `Binding.kt:589`); golden `collection_aliases` has `val typed: MutableMap<String, Int> = lm`. All become `mutableMapOf()`.
- **Proposed wording, D14:** "`Map` / `MutableMap` are `map[K]V`, no insertion order. `LinkedHashMap` / `LinkedHashSet` (`linkedMapOf`, `linkedSetOf`) are types of their own that keep it, and do not convert to a `Map` / `Set` without `toMap()` / `toSet()`."
- **Sorted maps:** `sortedMapOf` and `toSortedMap` are JVM-only in Kotlin. Go has no sorted map; it would be a sorted slice with O(n) inserts. `m.keys.sorted()` covers the reading case. Suggest leaving them out, or a second step with the same type rule.
- **Cheaper alternative (ticket option 2):** a diagnostic for `LinkedHashMap`, no new type. It ends the silence at almost no cost, and programs that need order keep a list of keys.
- **Recommendation:** option a. If the demand is doubtful, do the diagnostic first; it is a subset of a, so nothing is lost.
- **Question:** Should `LinkedHashMap` / `linkedMapOf` be an ordered type that must be converted by hand to become a `Map`, or only a diagnostic for now?

### A3. `ArrayDeque` (ADR-0004)

- **Now:** nothing recorded. ADR-0004 names a struct type as "the natural step if `MutableList` ever needs real methods".
- **Problem:** in Kotlin an `ArrayDeque` **is** a `MutableList`; here that is `*[]T`, and a ring buffer is not one slice.

| Option | Gives | Costs |
|---|---|---|
| **a. `*rt.ArrayDeque[E]`, a ring buffer, an `Iterable` with its own members** | O(1) at both ends; the P-497 functions through W1 | not a `List`: passing it as one is a diagnostic, `toList()` copies |
| b. Alias of `MutableList` | converts everywhere, `==` with lists; `q = q[1:]` for `removeFirst` is Go's usual queue | `addFirst` is O(n), against the purpose of the type; `removeFirst` must zero the slot, visible in a snapshot (Q198) |

- **Proposed wording:** "A collection whose storage is not a slice or a Go map (`ArrayDeque`, `LinkedHashMap`) is an `rt` type of its own; it converts to `List` / `Map` only by an explicit copy."
- **Recommendation:** a, in one new ADR together with A2.
- **Question:** May an `ArrayDeque` be a type of its own that is not a `MutableList`?

### A4. Ranges as receivers (P-440 limit, Q1126)

- **Now:** a range is no value; the owner limited P-440 to the getters.
- **Proposed:** all `Iterable` functions, `contains`, `==`, `toString()` for a range **written at the call**. The local `val r` (`r.map { }`, `x in r`) follows by the template `RangeValueLowering` already uses for `for`. Parameters, properties and `var`s stay a diagnostic.
- **Alternative:** `rt.IntRange` as a struct value: works everywhere, but adds a type to signatures for a rare use.
- **Recommendation:** accept, including the local `val`.
- **Question:** Do the functions also work on a range in a local `val`, or only written at the call?

### No amendment: keep as diagnostics

| Function | Collides with | Way out to name in the message |
|---|---|---|
| `subList(a, b).clear()` | ADR-0004: no write-through view (Q593) | build a new list. The direct call could later become `slices.Delete(xs, a, b)` |
| `keys` / `values` / `entries` `.removeAll { }` | they are copies (Q197). Typing `keys` as a `MutableSet` would change the copy silently | an explicit loop with `m.remove(k)`. The direct call could later become `maps.DeleteFunc(m, ...)` |
| `e.setValue(v)` | an entry is a struct value `rt.Entry` | `m[k] = v` |
| live `asReversed()` of a `MutableList` | ADR-0004 | `reverse()` or `reversed()` |
| `withDefault { }` | a Go map cannot carry the lambda | `getOrElse(k) { }` |
| nullable keys (`mapOf<String?, Int>`) | ADR-0043 §2 | — |

## 6. Experiments for later

| # | Build or measure | Meaning of the result | Effort |
|---|---|---|---|
| E1 | `val s = setOf(1, 2); s.first()` against `setOf(1, 2).first()`; the same with `m.keys`; read the Go | the first compiles: W1 is one typing rule in `ReturnableBlocks`. It does not: W1 needs more, compare with W2 | 1 h |
| E2 | Build time of `hello` and `nats-gokt`, cold and warm, with 1,000 / 3,000 / 10,000 extra stdlib lines | above about 5 % at 3,000: no variants, thin out the array functions | half a day |
| E3 | W1 prototype with `fold`, `max`, `zip`; a set, `m.keys`, `m.values`, a range; run all goldens | golden changes in existing cases show side effects of the typing rule | 1-2 days |
| E4 | Fusion table keyed by the argument's type | chains from `m.values` / a set become one loop without new rows | 1 day |
| E5 | `rt.LinkedMap` against `map[K]V` and `rt.HashMap`: put, get, walk with 1,000 `String` keys | close to a Go map: justifies its own type; close to `rt.HashMap`: use that one (option c) | half a day |
| E6 | Count uses of `LinkedHashMap` as a `Map` in launcher, goktmark, genki, nats-gokt | many: start with the diagnostic only | 1 h |

## 7. Docs pages

**`guide/collections.mdx`**

| Section | Wrong after the tickets | Replace with / new example |
|---|---|---|
| Maps and sets | "A `LinkedHashMap` is a Go map as well ... keeps no insertion order" | the ordered type, `toMap()`; example `linkedMapOf` |
| Arrays | "`+` of the other arrays is not there yet"; "`List.slice` is not there"; the list of array functions | the new list; example `intArrayOf().map` |
| Pipelines, Limits | the row "a `Set`, an `Array` or a range after the first call" | only if E4 is done |
| Types | "They return `Unit`, not Kotlin's `Boolean`" (`addAll`); the `Iterable` row | returns the change; add the set view (A1) and `ArrayDeque` |
| Order of maps and sets | stays | add: `first()`, `joinToString()`, `zip` of a set differ between runs, although printing is sorted |
| What is available | "The other calls (`fold`, `firstOrNull`, ...) are not on an `Iterable` yet" | one table: function by receiver; examples `groupingBy`, `ArrayDeque`, comparators |
| Differs from JVM Kotlin | "`LinkedHashMap` is the same Go map"; "`toSortedMap()` is the only missing map function" (wrong today already); "Not available: ... `LinkedHashSet`" | the diagnostics of section 5; `asReversed()` is a copy |

**Other pages**

| Page | Change |
|---|---|
| `decisions/collections.mdx` | "Why maps are not ordered" and the alternative "An insertion-ordered map": add A2; new part on types of their own (A2, A3) |
| `decisions/index.md` | the D14 row; a row for the new ADR |
| `decisions/numbers.mdx` | `roundToInt` saturates at the `Long` range; seeded `Random` |
| `decisions/equality.mdx` | equality of `LinkedHashMap` and `ArrayDeque` with a map or a list, if they are added |
| `reference/not-supported.md` | "Limits": `LinkedHashSet`, `toSortedMap`; the range row; new rows from section 5 |
| `reference/agents.mdx` | lines 210, 229, 275, 324, 325 |
| `guide/control-flow.mdx` | line 130 says `(1..5).toList()` is not available and contradicts line 128: **wrong today** |
| `docs/dialect.md` | D14 row; lines 242, 418, 426, 518, 649, 702; "`Iterable` receivers" |

## 8. Corrections to the tickets

- **P-497:** the receiver-typing rule is the core; the "generate variants" alternative costs build time. Move nullable keys and `mapOf("a" to null)` out (ADR-0043; P-496). `putAll` and `+=` are P-499. Order-dependent set probes need sorted checks. `(1..5 step 0)`: the site says a step must be a positive constant.
- **P-498:** depends on W1 only. `"b" to 1` lists into a `toMap().toList()` have no order.
- **P-499:** split: operators, `putAll`, list functions (no decision); `ArrayDeque` (A3); views (diagnostics). `merge`, `compute*`, `replaceAll`, `removeIf` are `java.util` members. Precedent for adding such a one: `putIfAbsent` (P-395).
- **P-502:** needs no decision and no other ticket; it can go first. Name the fixed-arity `compareBy` overloads in the scope.
- **P-503:** correct the `Random` sentence. The `coerceIn(range)` and `random()` probes of ranges depend on A4.
- **P-506:** `sortedMapOf`, `toSortedMap`, `sortedSetOf`, `withDefault` do not belong to the insertion-order decision; split them off or drop them. `probes`: `LinkedHashSet` needs the set twin of the type.
- **P-496:** closes Q780; independent of everything here.
- **Order:** P-496, P-502, then E1-E3, P-497, P-498, P-499 (first part), P-503; A2 and A3 in one ADR afterwards.
