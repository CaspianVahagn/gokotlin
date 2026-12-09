# P-142 · Fused loops for eager collection chains, gated on effect-free lambdas

| Field | Value |
|---|---|
| Stage / WP | S2.4 (plan), follow-up of S2-04 / P-130 |
| Depends on | — (P-130, P-141 done) |
| Route | scout |
| Spec | docs/spec/03-core-language.md#inline-first-stdlib-s2, docs/dialect.md "Transforms (S2-04)" |

## Goal
A chain of eager collection operations whose lambdas have no effects (`books.filter { it.pages > 300 }.map { it.title }`) compiles to one Go loop with no intermediate slice; a terminal (`count`, `sumOf`, `first`, `any`, ...) allocates no slice at all and stops early where Kotlin would.

## Scope
- in: a backend lowering that runs **before** `InlinePhase` and rewrites a call chain `recv.s1 { }.s2 { }...` (calls of the gokotlin stdlib list transforms, receiver a `List` / `Array` / `Set` / `IntRange` whose loop exists today) into one loop built from a small table of stage templates; the lambdas are still inlined by the existing inliner (or spliced by this pass), no closure
  - stages: `filter`, `filterNot`, `filterNotNull`, `filterIsInstance<T>`, `map`, `mapIndexed`, `mapNotNull`, `withIndex`, `take(n)`, `takeWhile`, `onEach` (only when its lambda passes the gate)
  - stage templates: `filter` → `if !p(x) { continue }`; `map` → `y := f(x)`; `mapNotNull` → `y := f(x); if y == nil { continue }`; `filterIsInstance` → type assertion plus `continue`; `take(n)` → counter plus `break`; `takeWhile` → `if !p(x) { break }`; indexed stages → an index variable counted per element that reaches that stage
  - terminals (end of the fused segment): list result (`toList` or end of chain), `count()` / `count { }`, `sum()` / `sumOf { }`, `fold(init) { }` / `reduce { }` (reduce on an empty result throws the same exception as today; the terminal lambda itself does not need the gate), `any { }` / `all { }` / `none { }`, `first()` / `first { }` / `firstOrNull` / `find`, `forEach { }`, `joinToString`, `toSet()`, `associate*`, `groupBy` as terminal; `first` / `any` / `all` / `none` / `find` / `take` stop the loop early
  - barriers: `sorted*`, `reversed`, `distinct*`, `chunked`, `windowed`, `zip`, `flatMap`, `groupBy` as a middle stage end the fused segment; the segment after the barrier is fused again
- in: **effect gate**: a chain is fused only when every lambda in the fused segment is effect-free and cannot throw; otherwise the output is exactly today's (no diagnostic, no warning). Effect-free and total means the lambda body contains only:
  - reads of locals, parameters, `val` / `var` properties without a custom getter (a `var` read is allowed because no stage of a gated chain writes anything), Go struct field reads
  - arithmetic except `/` and `%` (allowed when the divisor is a non-zero constant), comparisons, `&&` / `||` / `!`, `==` on primitives and strings, string templates and string `+`, `if` / `when` over these
  - calls of a whitelist of pure, non-throwing intrinsics (`String.length`, `isEmpty`, `startsWith`, `uppercase`, `List.size`, `contains`, data class `equals` / `component<n>`, ...); the whitelist lives next to the pass, one place
  - safe calls `?.` and `?:` with gated operands
  - not allowed: any other call (user, stdlib non-whitelisted, Go interop), `!!`, `as` (`as?` is fine), indexing, `throw`, assignments other than to the lambda's own locals, labelled or non-local `return`, a lambda body with more than one statement other than local `val`s (first version; extend later if needed)
- in: capacity rule: a segment with no filter-like stage (`filter*`, `mapNotNull`, `takeWhile`) gets `make([]R, 0, len(src))` (`take(n)`: `min(n, len(src))`); a segment with one gets `[]R{}`
- in: re-bless the goldens whose output changes, update docs (dialect, spec diagram, docs site)
- out: static fusion of `Sequence` chains (`asSequence()...toList()` into the same loop instead of `iter.Seq` closures): not ticketed yet, follow-up after this one
- out: a dialect rule that fuses effectful lambdas (changes the interleaving of side effects; rejected in favour of the gate)
- out: fusing across statements (`val a = xs.filter { }; val b = a.map { }`), merging adjacent loops in the Go AST

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/CollectionChainFusion.kt` (new) – chain matcher, stage/terminal/barrier table, effect gate, loop builder
- `compiler/backend/src/main/kotlin/gokotlin/backend/Phases.kt` – the pass before `InlinePhase`, KDoc of the phase order updated
- `compiler/backend/src/test/kotlin/.../CollectionChainFusionTest.kt` (new) – unit tests of the effect gate (accepted / refused lambda bodies)
- `tests/golden/collection_fusion/` (new) – fused shapes: `filter.map`, `map.map` (second `it` renamed), `mapNotNull`, `filterIsInstance.map`, `take(n)` early exit, `withIndex` / `mapIndexed` after a filter, terminals `count`, `sumOf`, `first`, `any`, `joinToString`, a barrier (`filter.sorted().map`) with two fused segments
- `tests/golden/collection_fusion_gate/` (new) – chains that must **not** fuse, with stdout proving Kotlin's order: `println` in `filter` and in `map` (output `f a, f b, m a, m b`), `!!`, `/ x`, a user function call, `return@filter`, a write to an outer `var`
- `docs/adr/NNNN-collection-chain-fusion.md` (new) – fusion replaces S2-04's "one loop per stage, no fusion" for gated chains; the gate as the reason the semantics stay Kotlin's
- `docs/dialect.md` "Transforms (S2-04)" and "Straight-line results (P-130)", `docs/spec/03-core-language.md` diagram "Inline-first stdlib (S2)", docs site pages in `../gokotlinDocs/src/content/docs/` (guide collections page, landing page example, `decisions/` for the ADR), then `pnpm run publish`

## Acceptance criteria
- [x] golden `readable_collection_chain` (`books.filter { it.pages > 300 }.map { it.title }`) emits one loop: `result := []string{}`, `for _, it := range books { if it.Pages > 300 { result = append(result, it.Title) } }`, `return result`; no intermediate slice, no nil check on a non-null element type, no `_t`
- [x] `collection_fusion`: every case is one loop per fused segment; terminals allocate no slice; `first` / `any` / `take` contain a `break` or `return`; stdout equals Kotlin's
- [x] `collection_fusion_gate`: every chain keeps today's one-loop-per-stage output; stdout equals Kotlin's (interleaving of side effects unchanged)
- [x] unit tests of the gate cover each allowed and each refused construct listed in Scope
- [x] Kotlin local names kept: the lambda's parameter name (`it` or the given one); a stage whose value differs from the previous one and has the same name gets the usual clash suffix (`it_1`)
- [x] each fused statement carries the `//line` of its lambda (filter condition → the `filter` line, append → the `map` line); `tests/debug` case stepping through a fused chain stops on both lines
- [x] compile time: no measurable change in `./gradlew goldenTest` wall time (the pass is linear in the chain length, the gate is one walk of each lambda body)
- [x] all other goldens either unchanged or re-blessed with every diff reviewed (shorter or equal, stdout unchanged, gofmt / vet clean); list them in the completion note
- [x] `./gradlew check` green
- [x] Definition of Done (CLAUDE.md) satisfied, docs site published into `documentation-static/`

## Benchmark (baseline, before P-142)
Bench project `tests/bench/collection_chains/` (12 chains in `src/main/kotlin/Chains.kt` over `List<Book>` of 100, 10 000, 100 000 elements; `chains_check_test.go` pins the results so the fused code must compute the same values). Run: `./gradlew :cli:installDist && mise exec -- tests/bench/collection_chains/bench.sh <label>`, table: `tests/bench/collection_chains/summarize.sh <label> [<label-after>]`. Raw output in `results/baseline/`.

Machine: AMD Ryzen 7 3700X (16 threads), Linux 7.2.9, go1.27.2, commit 8d6197c, 2026-12-09. Medians of 5 runs.

**Compile time** (`gokt build --no-cache` wall time, JVM start included; `go build` of the generated package only, dependencies cached):

| project | gokt build | go build (package) | generated Go lines |
|---|---:|---:|---:|
| collection_chains (12 chains) | 5472 ms | 55 ms | 443 |
| stress (the same 12 chains x 40 = 480 chains) | 7489 ms | 292 ms | 14240 |

**Execution** (`go test -bench . -benchmem -count 5`):

| chain / n | ns/op | B/op | allocs/op |
|---|---:|---:|---:|
| filterMap/n=100 | 1514 | 3288 | 7 |
| filterMap/n=10000 | 192785 | 334936 | 16 |
| filterMap/n=100000 | 2828843 | 3898457 | 25 |
| mapFilter/n=100 | 1260 | 1880 | 6 |
| mapFilter/n=10000 | 100839 | 169176 | 14 |
| mapFilter/n=100000 | 807149 | 1963224 | 22 |
| fourStages/n=100 | 1710 | 2744 | 11 |
| fourStages/n=10000 | 255514 | 438552 | 30 |
| fourStages/n=100000 | 3405501 | 5009690 | 47 |
| filterMapSum/n=100 | 1534 | 2688 | 6 |
| filterMapSum/n=10000 | 186367 | 277568 | 15 |
| filterMapSum/n=100000 | 2691457 | 3341377 | 24 |
| filterCount/n=100 | 730.1 | 960 | 4 |
| filterCount/n=10000 | 95240 | 154688 | 13 |
| filterCount/n=100000 | 1735359 | 2169920 | 22 |
| mapReduce/n=100 | 442.9 | 896 | 1 |
| mapReduce/n=10000 | 44353 | 81920 | 1 |
| mapReduce/n=100000 | 317832 | 802816 | 1 |
| filterFold/n=100 | 807.3 | 960 | 4 |
| filterFold/n=10000 | 109489 | 154688 | 13 |
| filterFold/n=100000 | 1806930 | 2169920 | 22 |
| mapFirst/n=100 | 715.7 | 1096 | 4 |
| mapFirst/n=10000 | 76741 | 121416 | 12 |
| mapFirst/n=100000 | 588034 | 1291465 | 19 |
| filterTake/n=100 | 461.3 | 296 | 4 |
| filterTake/n=10000 | 25860 | 17576 | 10 |
| filterTake/n=100000 | 361762 | 310440 | 17 |
| filterSumOf/n=100 | 847.7 | 960 | 4 |
| filterSumOf/n=10000 | 95607 | 154688 | 13 |
| filterSumOf/n=100000 | 1883733 | 2169921 | 22 |
| mapNotNullMap/n=100 | 1135 | 1464 | 6 |
| mapNotNullMap/n=10000 | 133590 | 234712 | 16 |
| mapNotNullMap/n=100000 | 1008460 | 2995416 | 25 |
| filterSortedMap/n=100 | 2219 | 1144 | 6 |
| filterSortedMap/n=10000 | 653144 | 146520 | 14 |
| filterSortedMap/n=100000 | 8892567 | 2030681 | 23 |

Acceptance for the after-run: the same commands with label `after`; `TestResults` passes; gokt build of `stress` within noise of the baseline (the pass must not cost more than ~2 %); the speedup table (`summarize.sh baseline after`) appended to the completion note.

## Notes
- Why the gate: Kotlin's list operations are eager, so `filter` runs on every element before `map` runs on any. Fused, the order is `filter(a), map(a), filter(b), map(b)`. With effects (printing, writes, a throw in `map` on element 1 versus a throw in `filter` on element 3) the program would differ. Effect-free, total lambdas make the two orders indistinguishable.
- Run before `InlinePhase`: afterwards the chain is gone (inlined blocks), matching loops in the IR or the Go AST needs def-use analysis and is fragile. Before it, the chain is a nested `IrCall` tree whose callees are known stdlib symbols.
- The receiver is evaluated once (as today); a receiver that is itself a non-fusable call is a temporary named as today (`result`, ...).
- `filter` followed by `map`: the map lambda's parameter is the same element as the filter's, so `it` is reused, no copy. After a `map` the next stage's parameter is a new local.
- `mapNotNull` / `filterNotNull` on a nullable primitive (`Int?` is `*int`, see the nullable representation): the dereference after the nil check as in today's `mapNotNull`.
- `forEach` with an effectful lambda as the terminal is fine: only the stages **before** the terminal need the gate (the terminal runs last in both orders). Same for `associate*` / `groupBy` / `joinToString { }` terminals. Document this in the ADR.
- `take(n)` with `n` not a constant: evaluate `n` once before the loop, as Kotlin evaluates the argument before `take` runs; its expression must pass the gate too or be evaluated before the receiver's stages (check Kotlin's order: receiver chain first, then the argument; if the argument has effects, do not fuse).
- Reuse: no backend.common lowering does this; Kotlin/JVM does not fuse either. Keep the stage table data-driven so a new stdlib transform is one table entry.
- Found in a review of the landing-page example (2026-12-09).

## Completion note
- Date: 2026-12-09
- Summary: new pass `CollectionChainFusion` (first in `Phases`, before `InlinePhase`) with the effect gate `FusionGate` (whitelist in one place). A chain of the table's stages (`filter`, `filterNot`, `filterNotNull`, `filterIsInstance`, `map`, `mapIndexed`, `mapNotNull`, `take`, `takeWhile`, `onEach`, `toList`) and terminals (`count`, `sum`, `sumOf`, `fold`, `reduce`, `any`, `all`, `none`, `first`, `firstOrNull`, `find`, `forEach`, `joinToString`, `toSet`, `associate*`, `groupBy`) over a `List` (first call also `Set`, `IntProgression`, `Array` for `filterNotNull`) whose lambdas pass the gate is one loop in fir2ir's `for` shape (ForLoopsLowering makes the `range` / counting loop), nested `if`s, `break` for `take` / `takeWhile` / `first` / `any` / `all` / `none` / `find`; each lambda is applied through the new inline `gokotlin.internal.fusedApply(2)`, so the existing inliner splices it (lambda lines kept, parameter collapsed into the loop variable). Barriers end a segment and the stages on each side are fused separately. Names: loop variable = the lambda's parameter, a new stage value gets the clash suffix (`it_1`), locals before the loop (`result`, `count`, `total`, `found`, `first`, `taken`, the accumulator named after the lambda parameter) unique in the function; `ReturnableBlocks` treats the made-up ones (`FusedLocals`) as hoisted locals, not user names, so other inlined calls keep `result` / `element`. The locals before the loop and the loop map to the first call of the chain, the `if` of a `filter` to its line, the `append` to the `map` line. A source that passes the gate (`this.books`) is read in the `range` directly. Capacity (review of P-142, overrules the ticket's rule): every fused list result starts at `make([]R, 0, len(src))`, with or without filter-like stages; `take(n)`: `min(n, len(src))`, `max(min(n, len(src)), 0)` for a non-constant `n`; a set / range source: its length; `[]R{}` only without a cheap length (Q489). New stdlib: `List.filterIsInstance<R>()`, `List.onEach { }`.
- Goldens: new `collection_fusion` (all stages and terminals, a barrier with two fused segments, names `it_1` / outer `x_1`, a chain inside a non-fused lambda, ranges, a set, a method, the exceptions of `first` / `reduce`, a terminal with effects after fused stages; stdout produced with the pass disabled, i.e. today's Kotlin-equal output, then compared with the pass on), `collection_fusion_gate` (println in filter and map: `f a, f b, m a, m b`; `!!`; `8 / (it - d)`; a user function; `return@filter`; a write to an outer `var`: the `.go` is byte-identical with and without the pass), debug case `tests/debug/fused_chain` (stepping: filter line, map line with `it.Title` = "Dune", filter line, map line with `it.Pages` = 657, filter line, return). Re-blessed (each diff reviewed: shorter, same stdout, gofmt / vet clean; after the capacity change of the review the fused results of `collection_chain`, `enum_entry_bodies`, `readable_collection_chain` (`titles := make([]string, 0, len(books))`), `with_index_map`, `debugger_tour`, `fused_chain`, `collection_fusion` start at `make(..., len(src))`): `readable_collection_chain` (one loop, `titles := []string{}`), `collection_chain`, `nullability` (`filterNotNull().sum()`, `mapNotNull { }.sum()`: no list), `array_filter_not_null`, `enum_entry_bodies`, `generics_stdlib` (`map { }.joinToString()`: one loop; other `result_N` renumbered), `map_data_class_keys` (`map { }.toSet()`), `with_index_map` (`filter { }.map { }` after `withIndex()`), `tests/debug/debugger_tour` (`map { }.filter { }`, script unchanged and passing); `gokt/Readiness.go` regenerated by `launcherSync` (`missing.take(3).joinToString()`: one loop).
- Deviations from ticket/spec (+ ADR link): [ADR-0044](../../docs/adr/0044-collection-chain-fusion.md). (1) A terminal is gated as well, not only the stages (ticket note said the terminal lambda needs no gate): `xs.filter { it !in seen }.forEach { seen.add(it) }` keeps duplicates in Kotlin and would drop them in one loop, and a terminal that writes into the source list changes what later iterations read; an impure terminal (or one that hashes / prints values whose `equals` / `toString` may be user code) runs after the fused stages over their one list. (2) `withIndex()` is not a fused stage (a barrier; `mapIndexed` after a filter is covered), Q488. (3) The gate refuses a local `var` in a lambda altogether (stricter than "assignments to the lambda's own locals"); a lambda is local `val`s plus one value. (4) Stage templates use nested `if`s instead of `continue` (same semantics, no labels needed). (5) The gate unit tests are in `compiler/driver/src/test/.../CollectionChainFusionTest.kt` (they need the frontend to build IR), not in `compiler/backend/src/test`. (6) No fusion in a property initializer, an `init` block or a parameter default value (Q488). (7) Capacity rule changed in review: the ticket's "a segment with a filter-like stage gets `[]R{}`" made `filterMap` slower than the baseline (0.71x / 0.88x at n = 10 000 / 100 000); every list segment now gets `len(src)` (ADR-0044 point 7, Q489 resolved).
- Findings / open questions added to docs/open-questions.md: Q488 (left-over scope: `withIndex` stage, multi-statement lambdas, impure terminals, initializers / default values, `Set` / `Array` receivers only as the first call, `take(n)` capacity for non-constant `n`, a non-constant separator evaluated per element; and the pre-existing failure of an inline lambda in a parameter default value), Q489 (`filterMap` regression from the ticket's capacity rule; resolved in the review).
- Verification: `./gradlew build` (inside `check`), `goldenTest -Pcase=collection_fusion`, `collection_fusion_gate`, `readable_collection_chain`, `fused_chain` PASS; `./gradlew check` BUILD SUCCESSFUL (goldenTest 367 passed, launcherCheck, unit tests incl. `CollectionChainFusionTest` 5/5); `./gradlew e2eTest` 21 passed; `:cli:installDist` + `bench.sh after`: `TestResults` ok; docs site published (`pnpm run publish`).
- Compile time (`results/after/compile.txt` of the final run, after the review's capacity change, medians of 5):

| project | gokt build baseline | gokt build after | go build (package) baseline | after | generated Go lines baseline | after |
|---|---:|---:|---:|---:|---:|---:|
| collection_chains (12 chains) | 5472 ms | 5754 ms | 55 ms | 59 ms | 443 | 346 |
| stress (480 chains) | 7489 ms | 8026 ms | 292 ms | 207 ms | 14240 | 10360 |

  The bench's gokt numbers move with JVM start and machine load (the previous after-run, before the capacity change, measured 6090 / 7730 ms). An A/B on the same machine state (stress project, 9 runs each, CLI rebuilt with and without the pass): **7803 ms with the pass, 7887 ms without** (min 7580 / 7650, max 8127 / 8081): no measurable cost; the capacity change adds one expression per fused list.
- Execution (`summarize.sh baseline after`, final run). `filterMap`: 2.64x / 2.08x / 3.51x at n = 100 / 10 000 / 100 000, B/op 1816 / 163864 / 1605656 (baseline 3288 / 334936 / 3898457), 2 allocs. `filterSortedMap` is not fused (each segment is one call) and moves within noise.

| chain / n | ns/op baseline | ns/op after | speedup | B/op baseline | B/op after | allocs baseline | allocs after |
|---|---:|---:|---:|---:|---:|---:|---:|
| filterCount/n=100 | 730.1 | 62.03 | 11.77x | 960 | 0 | 4 | 0 |
| filterCount/n=10000 | 95240 | 6479 | 14.70x | 154688 | 0 | 13 | 0 |
| filterCount/n=100000 | 1735359 | 69614 | 24.93x | 2169920 | 0 | 22 | 0 |
| filterFold/n=100 | 807.3 | 69.84 | 11.56x | 960 | 0 | 4 | 0 |
| filterFold/n=10000 | 109489 | 6680 | 16.39x | 154688 | 0 | 13 | 0 |
| filterFold/n=100000 | 1806930 | 68125 | 26.52x | 2169920 | 0 | 22 | 0 |
| filterMapSum/n=100 | 1534 | 62.91 | 24.38x | 2688 | 0 | 6 | 0 |
| filterMapSum/n=10000 | 186367 | 6518 | 28.59x | 277568 | 0 | 15 | 0 |
| filterMapSum/n=100000 | 2691457 | 69072 | 38.97x | 3341377 | 0 | 24 | 0 |
| filterMap/n=100 | 1514 | 574.1 | 2.64x | 3288 | 1816 | 7 | 2 |
| filterMap/n=10000 | 192785 | 92565 | 2.08x | 334936 | 163864 | 16 | 2 |
| filterMap/n=100000 | 2828843 | 807012 | 3.51x | 3898457 | 1605656 | 25 | 2 |
| filterSortedMap/n=100 | 2219 | 1849 | 1.20x | 1144 | 1144 | 6 | 6 |
| filterSortedMap/n=10000 | 653144 | 623238 | 1.05x | 146520 | 146520 | 14 | 14 |
| filterSortedMap/n=100000 | 8892567 | 8983097 | 0.99x | 2030681 | 2030681 | 23 | 23 |
| filterSumOf/n=100 | 847.7 | 58.65 | 14.45x | 960 | 0 | 4 | 0 |
| filterSumOf/n=10000 | 95607 | 6259 | 15.28x | 154688 | 0 | 13 | 0 |
| filterSumOf/n=100000 | 1883733 | 64307 | 29.29x | 2169921 | 0 | 22 | 0 |
| filterTake/n=100 | 461.3 | 213.4 | 2.16x | 296 | 104 | 4 | 2 |
| filterTake/n=10000 | 25860 | 246.2 | 105.04x | 17576 | 104 | 10 | 2 |
| filterTake/n=100000 | 361762 | 254.3 | 1422.58x | 310440 | 104 | 17 | 2 |
| fourStages/n=100 | 1710 | 421.6 | 4.06x | 2744 | 920 | 11 | 2 |
| fourStages/n=10000 | 255514 | 41881 | 6.10x | 438552 | 81944 | 30 | 2 |
| fourStages/n=100000 | 3405501 | 329434 | 10.34x | 5009690 | 802840 | 47 | 2 |
| mapFilter/n=100 | 1260 | 437.3 | 2.88x | 1880 | 920 | 6 | 2 |
| mapFilter/n=10000 | 100839 | 38469 | 2.62x | 169176 | 81944 | 14 | 2 |
| mapFilter/n=100000 | 807149 | 312204 | 2.59x | 1963224 | 802840 | 22 | 2 |
| mapFirst/n=100 | 715.7 | 46.66 | 15.34x | 1096 | 8 | 4 | 1 |
| mapFirst/n=10000 | 76741 | 48.91 | 1569.02x | 121416 | 8 | 12 | 1 |
| mapFirst/n=100000 | 588034 | 49.76 | 11817.40x | 1291465 | 8 | 19 | 1 |
| mapNotNullMap/n=100 | 1135 | 456.7 | 2.49x | 1464 | 920 | 6 | 2 |
| mapNotNullMap/n=10000 | 133590 | 44955 | 2.97x | 234712 | 81944 | 16 | 2 |
| mapNotNullMap/n=100000 | 1008460 | 381936 | 2.64x | 2995416 | 802840 | 25 | 2 |
| mapReduce/n=100 | 442.9 | 57.48 | 7.71x | 896 | 0 | 1 | 0 |
| mapReduce/n=10000 | 44353 | 5734 | 7.74x | 81920 | 0 | 1 | 0 |
| mapReduce/n=100000 | 317832 | 64334 | 4.94x | 802816 | 0 | 1 | 0 |
