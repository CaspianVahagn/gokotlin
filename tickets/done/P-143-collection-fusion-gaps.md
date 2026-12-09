# P-143 · Collection chain fusion: inline functions, remaining gaps, readable output, docs

| Field | Value |
|---|---|
| Stage / WP | S2.4 (plan), follow-up of P-142 |
| Depends on | P-142 |
| Route | major (IR rewrite + effect gate) |
| Spec | docs/adr/0044-collection-chain-fusion.md, docs/dialect.md "Transforms (S2-04)" / "Fused chains", docs/spec/03-core-language.md#inline-first-stdlib-s2 |

## Goal
Close the fixable gaps of the P-142 fusion (user `inline` functions and getters, chains in inline functions over the caller's lambdas, `withIndex`, lambdas with statements, readability leftovers), fix the `Unit` expression-body bug that blocks `= xs.forEach { }`, and document per case on the collections guide what fuses, what does not and how to write a chain that fuses.

## Gaps
Found while documenting P-142 (2026-12-09, scratch tests) and in Q488, Q490, Q491. Each gap below is either **in** (fixed by this ticket) or **out** (stays, documented as a limit on the guide page with the reason).

### Inline functions (found 2026-12-09)
| # | Kotlin | Today | Disposition |
|---|---|---|---|
| I1 | `inline fun isVip(o: Order) = o.total > 900`; `orders.filter { isVip(it) }.map { it.customer }` | two loops: the gate sees a call (the Go after inlining is `if it.Total > 900`) | **in**: the gate looks into a user `inline` function whose body is one expression (or local `val`s + one value) that passes the gate itself, its arguments passing the gate too; not recursive, depth limit 3, the visited bodies cached per run |
| I2 | `val Order.big: Boolean inline get() = total > 500`; `filter { it.big }` (also an `inline` member getter, a custom non-inline getter stays refused) | two loops | **in**: same look-through as I1 for an `inline` getter |
| I3 | `inline fun <T, R> List<T>.selectThen(p: (T) -> Boolean, f: (T) -> R) = filter { p(it) }.map { f(it) }`; `orders.selectThen({ it.paid }, { it.customer })` | two loops (`it_1`, `it_2`): inside the inline function `p(it)` is a call of a parameter | **in**: fuse at the call site once the caller's lambdas are known (for example: a chain inside a user inline function whose stage lambdas call inline function parameters is left for a second run of the fusion after the user inline functions are inlined, or the user inline function is inlined before the pass; pick one, write it in ADR-0044 as an amendment). An argument lambda that fails the gate keeps two loops |
| I4 | `inline fun paidNames(orders: List<Order>) = orders.filter { it.paid }.map { it.customer }` | fused, but the loop variable is `value_1` | **in**: the loop variable keeps the lambda's name (`it`) |
| I5 | a user `inline` function as a stage (`orders.keep { it.paid }.map { }`) | two loops | **out**: recognising arbitrary user functions as stages needs a contract (an annotation, a dialect change); document "write it with stdlib stages or put the whole chain in the inline function" |

### Left over by P-142 (Q488)
| # | Gap | Disposition |
|---|---|---|
| G1 | `withIndex()` is a barrier (`rt.WithIndex`) | **in**: a fused stage (index counted per element reaching it, `IndexedValue` destructuring substituted, no `IndexedValue` allocated when only `index` / `value` are read) |
| G2 | the gate accepts local `val`s + one value only; a lambda with an `if` statement or a local `var` that only the lambda writes is not fused | **in**: `if` / `when` statements and local `var`s confined to the lambda body pass the gate when every part passes |
| G3 | a terminal with an effect (`forEach { println(it) }`) runs after the fused stages on a finished list | **out** (by design, ADR-0044 point 4): document with the `seen` counterexample |
| G4 | a chain in a property initializer, an `init` block or a parameter default value is not fused | **in** for class property initializers and `init` blocks (they run in the constructor body, the loop's locals can be declared there) if the constructor body is available to the pass; **out** for top-level property initializers and default values (document) |
| G5 | an inline lambda in a parameter default value fails to compile (`fun f(xs: List<Int>, n: Int = xs.map { it }.size)`: `unsupported: return from an enclosing function inside a lambda`), with or without fusion | **out** of this ticket (not fusion); stays open in Q488 (4) |
| G6 | only the first call of a segment may have a `Set`, `Array` or range receiver | **out**: after the first call the value is a `List`; document |
| G7 | a non-constant separator / prefix / postfix of `joinToString` that passes the gate is evaluated per element | **in**: evaluated once before the loop into a local |

### Readability of fused output (Q491)
| # | Gap | Disposition |
|---|---|---|
| R1 | after a barrier the sorted list is copied into a temporary (`_t1 := result_1`) before the next fused loop | **in**: the next loop ranges over `result_1` |
| R2 | `mapNotNull { it }` copies the element (`value := it`) | **in**: no copy for a lambda that returns its parameter |
| R3 | `take(n)` checks the count before the append, so the loop runs on to the (n+1)-th match | **in**: `break` right after the n-th append (`taken++; if taken == n { break }`); `take(0)` / negative `n` keep an empty result without iterating |
| R4 | a lone `find { }` / `firstOrNull { }` prints `loop: for { for ... { break loop } ...; break }` | **in**: the fused terminal's shape (`var first *T; for ... { if ... { first = it; break } }`) for a single call too |

### Related bug (Q490)
| # | Gap | Disposition |
|---|---|---|
| B1 | a function with an expression body that is an inline call returning `Unit` fails: `fun c(xs: List<Int>) = xs.forEach { println(it) }` is `error: unsupported: block with origin INLINE_ARGS_CONTAINER` (also `= xs.filter { }.map { }.forEach { }`) | **in**: same Go as the block body `{ xs.forEach { println(it) } }` |

## Scope
- in: every gap marked **in** above
- in: a section "Inline functions and fusion" plus "How to write a chain that fuses" and "Limits" on `../gokotlinDocs/src/content/docs/guide/collections.mdx` (see Deliverables)
- out: every gap marked **out** above (documented, not implemented); G5 stays open in Q488

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/FusionGate.kt` – look-through of user inline functions / getters (I1, I2), statements and confined `var`s (G2)
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/CollectionChainFusion.kt` – I3, I4, G1, G4, G7, R1-R4
- the lowering that fails on B1 (find it from the `INLINE_ARGS_CONTAINER` diagnostic)
- `compiler/driver/src/test/kotlin/gokotlin/driver/CollectionChainFusionTest.kt` – gate tests for I1, I2, G2 (accepted and refused: a recursive inline function, an inline function with an effect, a non-inline custom getter, a `var` captured from outside)
- `tests/golden/collection_fusion_inline/` (new) – I1-I5 (I5 stays two loops), stdout equal to Kotlin
- `tests/golden/collection_fusion/` – extended for G1, G2, G4, G7, R1-R4; `tests/golden/<new>` for B1
- `docs/adr/0044-collection-chain-fusion.md` – amendment for I1-I3 (why looking into inline bodies keeps the gate sound), G1, G2
- `docs/dialect.md` "Fused chains" – the new cases and the limits
- `docs/open-questions.md` – Q488, Q490, Q491 resolved (or narrowed to the **out** items)
- `../gokotlinDocs/src/content/docs/guide/collections.mdx`:
  - "Inline functions and fusion": one Kotlin + Go pair per case I1-I5 (what fuses and what not, I5 with the reason)
  - "How to write a chain that fuses": short do / don't pairs, each with the Go it produces: the condition in the lambda instead of a non-inline helper (or make the helper `inline`); `filterNotNull()` / `mapNotNull` instead of `filter { it != null }.map { it!! }`; a print in the terminal (`forEach`) instead of a stage; divide by a constant or compute the divisor outside; the whole chain inside an `inline` function instead of an own stage function
  - "Limits": every **out** gap with a one-line reason
  - every Go block is the compiler's output (`//line` removed), every example compiled and its output compared with Kotlin; then `pnpm run publish`

## Acceptance criteria
- [x] I1, I2, I3, I4 fuse into one loop; I5 stays two loops; golden `collection_fusion_inline` pins all five
- [x] **Structural tests: calling an inline function in a chain gives one fused loop.** A test class (`CollectionChainFusionInlineTest` in `compiler/driver/src/test/...`, compiling Kotlin to Go in-process like `CollectionChainFusionTest`) asserts on the generated Go of each function: exactly one `for` loop per fused segment, no intermediate slice, no call of the inline function left. Cases, each its own test:
  - inline top-level function in `filter`, in `map`, in both stages, in a terminal (`sumOf { price(it) }`, `any { isVip(it) }`, `count { }`, `first { }`)
  - inline function calling another inline function (two levels) and three levels (the depth limit); four levels is refused and pinned as two loops
  - inline extension function (`it.isVip()`), inline member function of the element class, inline generic function (`inline fun <T : Comparable<T>> atLeast(x: T, min: T)`)
  - inline function with a default argument, and with a named argument
  - inline getter (extension and member)
  - inline function with local `val`s before its value
  - chain inside an inline function with fixed lambdas (I4), called from two functions: both fused, loop variable `it`
  - chain inside an inline function over the caller's lambdas (I3) with pure argument lambdas: fused per call site; with an argument lambda that prints: two loops
  - negative cases, each asserting two loops and Kotlin's stdout order: an inline function whose body prints, throws (`!!`, `/ x`), calls a non-inline function, writes an outer `var`, or is recursive (through a non-inline call)
  - every positive case also checks the result value against the Kotlin result (run the Go or compare with a golden `.out`)
- [x] the gate still refuses: an inline function with an effect, a recursive inline function, a non-inline custom getter, an inline function parameter call whose argument lambda has an effect (stdout of `collection_fusion_gate` unchanged)
- [x] G1, G2, G4 (class initializers / `init`), G7 fused as described; R1-R4 produce the shapes described; B1 compiles to the block-body Go
- [x] stdout of every golden and e2e app unchanged; re-blessed goldens listed with their diffs reviewed
- [x] benchmark: `mise exec -- tests/bench/collection_chains/bench.sh p143` with `TestResults` passing; no chain slower than `results/after/` beyond noise (`summarize.sh after p143` in the completion note); compile time of `stress` within noise
- [x] guide page sections as listed, every Go block verified against compiler output
- [x] `./gradlew check` and `./gradlew e2eTest` green
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- The gate's soundness argument (ADR-0044): fusion is invisible when every stage is effect-free and total. Looking into an inline body keeps that argument as long as the body itself passes the same gate with the arguments substituted; an inline function parameter call (`p(it)`) is only judged at a call site where the argument lambda is known.
- I3 pitfall: a user inline function called from several places fuses per call site; the output of each must be deterministic and named per the usual clash rules.
- B1 is not a fusion bug, but every guide example that ends a chain in `forEach` with an expression body hits it.

## Completion note
- Date: 2026-12-09
- Summary:
  - **I1-I4 (inline functions):** `Phases` starts with `InlinePhase(userOnly = true)` (the IR inliner restricted to inline functions declared in user files, applied to user files; skipped when no user file declares one), then `CollectionChainFusion`, then the full `InlinePhase`. The gate (`FusionGate`) judges an inlined body as it is after inlining: `RETURNABLE_BLOCK` / `INLINED_BLOCK` statements must pass as statements, the value must be the block's final `return`, depth at most 3 (`INLINE_DEPTH`, counted on inlined function blocks). A chain inside an inline function is a copy per call site with the caller's lambdas spliced in, fused or refused on its own (I3). The loop variable keeps the lambda's name (`FusedLocals.markNamed` / `keepsName` in `ReturnableBlocks`, I4). `kotlin.Comparable.compareTo` of two non-null plain values is whitelisted (the generic `atLeast` case).
  - **G2:** a lambda may have `var`s of its own (`lateinit` refused), assignments and increments to them, `if` / `when` statements; an assignment to a `var` declared outside stays refused.
  - **G1:** `withIndex()` is a stage (`FusionKind.WITH_INDEX`): a counter declared before the loop, incremented after the rest of the stages. Readers that only take `index` / `value` apart (`SPLIT_READERS`, followed through `filter`, `filterNot`, `takeWhile`, `take`, `onEach`, `toList`) get both as two lambda parameters through `fusedApply2`, named after the destructured names; otherwise `rt.IndexedValue[T]{Index: i, Value: x}` is built by the new intrinsic `gokotlin.internal.indexedValue`.
  - **G4:** property initializers and `init` blocks of a class (one constructor, not a companion / value class) are fused with the constructor as the host of the loop's locals.
  - **G7:** a `joinToString` separator that is not a constant or a read is a `separator` local before the loop.
  - **R1-R4:** the source temporary after a barrier collapses (`FusedLocals.markTemp`, `ReturnableBlocks`); `mapNotNull { it }` is a nil check without a copy; `take(n)` is `append; taken++; if taken == n { break }`, the loop wrapped in `if n > 0 { }` (`&&` for several takes) for a non-constant `n`, a constant `n <= 0` is not fused (stdlib shape, empty result); a lone `firstOrNull { }` / `find { }` is fused as the terminal (`var first *T` without `= nil`).
  - **B1:** `ExpressionToStatementLowering`: the return of a `Unit` function whose lowered value is a `Unit` block or loop emits it as statements and returns nothing (`fun each(xs) = xs.forEach { println(it) }` is the block-body Go).
  - **Names:** a local of the user's lambda hoisted with the lambda's body (P-130) keeps its name unless another user declaration has it (`points`, not `points_1`; `ReturnableBlocks.claim`).
- Goldens: new `collection_fusion_inline` (I1-I5 plus the negatives: an inline body that prints, throws `!!` / `/ x`, calls a non-inline function, writes an outer `var`, recursion through a non-inline call, four levels, an effectful argument lambda of `selectThen`; stdout produced by a CLI built without the fusion pass), new `expression_body_unit_inline` (B1: `forEach`, a chain ending in `forEach`, `if` / `else` body, `Map.forEach` destructured, `repeat`, nested `forEach`), `collection_fusion` extended (G1 x7, G2 x2, G4 `Library`, G7, R1-R4; stdout from the no-fusion CLI; the old 52 lines unchanged). Re-blessed, diffs reviewed: `collection_fusion` (R3 `take` shape, R4 `var first *int`), `everyday_calls` and `nullability` (R4: a lone `firstOrNull { }` is `var first *T; for ... { first = ...; break }` instead of `loop: for { ... }`, temporaries renumbered), `with_index_map` (G1: `rt.WithIndex` gone, `index` / `i` counters, `x` / `i` destructured names kept), `destructuring` (`p.let { (a, b) -> }`: `a`, `b` instead of `a_1`, `b_1`). `gokt/` regenerated by `launcherSync` (`CommandTable.go`, `Doctor.go`, `Launcher.go`: R4 shapes; `Readiness.go`: R3 `take`). Every stdout unchanged.
- Tests: `CollectionChainFusionInlineTest` (new, 27 tests: compiles one program with `Driver.compile`, runs it with `go run`, asserts per function one `for`, at most one list made, no call of the inline function left, and the printed value equal to Kotlin's; negatives assert two loops and Kotlin's stdout order). `CollectionChainFusionTest`: runs the user inline round before extracting the lambdas; 13 new accepted and 10 new refused gate cases (I1, I2, G2, depth, recursion, effectful parameter lambda, custom getter, outer `var`), and a test for the refusal reasons.
- Deviations from ticket/spec (+ ADR link): [ADR-0044 amendment](../../docs/adr/0044-collection-chain-fusion.md#amendment-p-143-2026-12-09-inline-functions-statements-withindex-constructors). (1) I1/I2 are not a look-through with a per-run cache in the gate: the user inline functions are inlined before the pass (the ticket's second option for I3, chosen for all three; one judge, the inliner resolves defaults, named arguments, receivers and getters). (2) A recursive inline function cannot reach the gate (the frontend refuses it); the "recursive" negative is recursion through a non-inline call, as the acceptance list says. (3) B1 also covers a value that lowered to a loop (`repeat`, `forEach` as the whole body). (4) The lambda-local name fix (`points` instead of `points_1`) was not in the R list; it is needed for readable G2 output and also changes the unfused `destructuring` golden. (5) After a stage, `withIndex().map { (i, o) -> }` names the element after the earlier stage's parameter (`it`), not `o` (the element already has a name in the loop).
- Findings / open questions added to docs/open-questions.md: Q488 narrowed to the out items (impure terminals, top-level / default-value initializers, `Set` / `Array` / range only as the first receiver, user inline function as a stage); Q490 and Q491 resolved; Q492 new (a top-level property initializer with an inline collection call does not compile at all, predates P-142) with ticket P-144.
- Docs: `docs/dialect.md` "Fused chains" (stages incl. `withIndex`, the gate with statements and own `var`s, inline functions, readable shapes, constructors, limits, B1) and the stale "inline property accessors not supported" line (they are inlined); ADR-0044 amendment; guide `collections.mdx`: three new sections "Inline functions and fusion" (I1, I2, I3 with the effectful counter-case, I4, I5 with the reason), "How to write a chain that fuses" (five do / don't pairs), "Limits" (table), plus a paragraph "An index, statements, constructors" in "Fused: one loop", `withIndex` taken out of the barrier lists, a pointer from the non-inline `isVip` example; the `TopCustomers`, `Discounted`, `FirstThreeBig` blocks regenerated; `decisions/collections.md` (why inline bodies keep the gate sound). Every Go block of "Pipelines in Go" (76 Kotlin / Go blocks) checked by script against the compiler's output with `//line` removed, every example's stdout compared with the no-fusion build; `pnpm run publish` done.
- Verification:
  - `./gradlew check` BUILD SUCCESSFUL (goldenTest 369 passed, debug 9 passed, launcherCheck, unit tests incl. `CollectionChainFusionTest` 6/6 and `CollectionChainFusionInlineTest` 27/27); `./gradlew e2eTest` 21 passed.
  - Scratch A/B: every new example built with and without the fusion pass, same stdout (inline cases 47 lines, features 33 lines, B1 13 lines, guide examples 28 + 22 lines).
  - `bench.sh p143`: `TestResults` ok; `summarize.sh after p143`: every chain within noise (0.94x to 1.14x; `filterMap` 0.94x / 0.94x / 0.98x with byte-identical Go for that chain, B/op and allocs equal everywhere); the only Go changes of the bench are `mapFirst` (`var first *int`) and `filterTake` (R3).
  - Compile time of `stress` (480 chains), A/B against commit 8c24d7b on the same machine state, 16 alternating runs each: **7937 ms median (min 7673) with P-143, 7846 ms (min 7632) before**: +1.2 % median, +0.5 % min, within noise. `results/p143/compile.txt`: stress 8181 ms, collection_chains 5622 ms (after-run: 8026 / 5754 ms).

| chain / n | ns/op after | ns/op p143 | speedup | B/op after | B/op p143 | allocs after | allocs p143 |
|---|---:|---:|---:|---:|---:|---:|---:|
| filterCount/n=100 | 62.03 | 65.24 | 0.95x | 0 | 0 | 0 | 0 |
| filterCount/n=10000 | 6479 | 6547 | 0.99x | 0 | 0 | 0 | 0 |
| filterCount/n=100000 | 69614 | 73275 | 0.95x | 0 | 0 | 0 | 0 |
| filterFold/n=100 | 69.84 | 63.80 | 1.09x | 0 | 0 | 0 | 0 |
| filterFold/n=10000 | 6680 | 6439 | 1.04x | 0 | 0 | 0 | 0 |
| filterFold/n=100000 | 68125 | 65649 | 1.04x | 0 | 0 | 0 | 0 |
| filterMapSum/n=100 | 62.91 | 64.26 | 0.98x | 0 | 0 | 0 | 0 |
| filterMapSum/n=10000 | 6518 | 6419 | 1.02x | 0 | 0 | 0 | 0 |
| filterMapSum/n=100000 | 69072 | 70940 | 0.97x | 0 | 0 | 0 | 0 |
| filterMap/n=100 | 574.1 | 611.0 | 0.94x | 1816 | 1816 | 2 | 2 |
| filterMap/n=10000 | 92565 | 98330 | 0.94x | 163864 | 163864 | 2 | 2 |
| filterMap/n=100000 | 807012 | 822004 | 0.98x | 1605656 | 1605657 | 2 | 2 |
| filterSortedMap/n=100 | 1849 | 1917 | 0.96x | 1144 | 1144 | 6 | 6 |
| filterSortedMap/n=10000 | 623238 | 636702 | 0.98x | 146520 | 146520 | 14 | 14 |
| filterSortedMap/n=100000 | 8983097 | 9121651 | 0.98x | 2030681 | 2030680 | 23 | 23 |
| filterSumOf/n=100 | 58.65 | 59.49 | 0.99x | 0 | 0 | 0 | 0 |
| filterSumOf/n=10000 | 6259 | 6132 | 1.02x | 0 | 0 | 0 | 0 |
| filterSumOf/n=100000 | 64307 | 63724 | 1.01x | 0 | 0 | 0 | 0 |
| filterTake/n=100 | 213.4 | 217.8 | 0.98x | 104 | 104 | 2 | 2 |
| filterTake/n=10000 | 246.2 | 232.8 | 1.06x | 104 | 104 | 2 | 2 |
| filterTake/n=100000 | 254.3 | 248.4 | 1.02x | 104 | 104 | 2 | 2 |
| fourStages/n=100 | 421.6 | 397.3 | 1.06x | 920 | 920 | 2 | 2 |
| fourStages/n=10000 | 41881 | 42152 | 0.99x | 81944 | 81944 | 2 | 2 |
| fourStages/n=100000 | 329434 | 325467 | 1.01x | 802840 | 802840 | 2 | 2 |
| mapFilter/n=100 | 437.3 | 415.9 | 1.05x | 920 | 920 | 2 | 2 |
| mapFilter/n=10000 | 38469 | 38719 | 0.99x | 81944 | 81944 | 2 | 2 |
| mapFilter/n=100000 | 312204 | 319691 | 0.98x | 802840 | 802840 | 2 | 2 |
| mapFirst/n=100 | 46.66 | 43.26 | 1.08x | 8 | 8 | 1 | 1 |
| mapFirst/n=10000 | 48.91 | 43.95 | 1.11x | 8 | 8 | 1 | 1 |
| mapFirst/n=100000 | 49.76 | 43.57 | 1.14x | 8 | 8 | 1 | 1 |
| mapNotNullMap/n=100 | 456.7 | 446.1 | 1.02x | 920 | 920 | 2 | 2 |
| mapNotNullMap/n=10000 | 44955 | 46571 | 0.97x | 81944 | 81944 | 2 | 2 |
| mapNotNullMap/n=100000 | 381936 | 371503 | 1.03x | 802840 | 802840 | 2 | 2 |
| mapReduce/n=100 | 57.48 | 57.73 | 1.00x | 0 | 0 | 0 | 0 |
| mapReduce/n=10000 | 5734 | 5774 | 0.99x | 0 | 0 | 0 | 0 |
| mapReduce/n=100000 | 64334 | 64212 | 1.00x | 0 | 0 | 0 | 0 |
