# P-138 · Readable output, second half: lambda temporaries, receiver names, forwarding wrappers, dead locals

| Field | Value |
|---|---|
| Stage / WP | post-POC, follow-up of P-130 |
| Depends on | P-130 |
| Route | scout |
| Spec | docs/open-questions.md (Q215, Q431, Q432, Q442, Q443), CLAUDE.md Definition of Done |

## Goal
The rest of the idiomatic-Go pass that P-130 left: no temporary for a lambda that is called or passed once, no `_this_<type>` receiver names, no wrapper closure that only forwards.

## Scope
- in: the `noinline` lambda splice of `ReturnableBlocks.collapse` for a Kotlin callee and for a use inside another lambda that is used once (Q431, Q432: goldens `cancellation`, `ctx_http`, `inline_noinline`, `timeout_nested`, the `use { w, r, next -> }` middleware); the receiver of a lambda with receiver that an inline function calls named after the user's lambda parameter or a short derived name (`_this_group` -> `gctx`, Q442); `runSuspending(gctx) { f(id) }` as `F(gctx, id)` (Q443, the block's suspend calls pass the implicit `ctx`: bind that name to the argument); a local that is read only in a statement that the generator drops (`var first = true; for (..) { if (!first) s += ""; first = false }`) gets `_ = first` or loses its stores (Q215, `go vet` rejects it as "declared and not used")
- out: changes of semantics; anything needing a new ADR

## Acceptance criteria
- [x] one golden per item, output equal to Kotlin JVM; the goldens listed above re-blessed on purpose and every diff reviewed
- [x] each listed Q row set to `resolved (P-138)` or `drop` with the reason
- [x] Definition of Done (CLAUDE.md) satisfied; `launcherSync` + `launcherCheck` green

## Notes
P-130 made the collection chain itself flat (`ReturnableBlocks.convert` hoists the declarations of a value-wanted inlined block, `collapse` splices an argument block that ends in a read of its own `val`), and discarded constructor calls (Q217). The names to keep unique when blocks hoist are in `FunctionPass.claim`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: (1) Q431: `ReturnableBlocks.passedOnce` takes the single read of a `noinline` lambda as an argument of any call (Kotlin callee, intrinsic, constructor, the P-100 bridge), so it is the func literal there (`Store(func() {...})`, `rt.WithTimeoutPair(ctx, 50, func...)`); a lambda that is called stays a local. (2) Q432: `ReturnableBlocks.betaReduce`: a lambda that is called once in place (`mw(w, r, next)` in the `HandlerFunc` literal) becomes its body there, its parameters bound to the arguments (trivial ones replaced), its `return`s left by `convertBody` (the former `convert`, now parameterised by the return target); skipped when a name the body declares is declared elsewhere in the function. (3) Q442: `ReturnableBlocks.nameReceivers`: the receiver variable of a lambda with receiver (`$this$group`) is called like the inline function's own variable it aliases (`mux`, `srv`, `builder`, `g`), or after its type (`sb`, `list`, last camel hump, never an import qualifier), distinct per function (`mux_1`); it is no longer a user name that makes the callee's variable `mux_1`. (4) Q443: `IrToGo.splicedSuspending`: `callSuspending(gctx, block)` whose block is one expression with only user suspend calls (no intrinsic, no literal) prints that expression with `gctx` as the implicit `ctx` (`UserName(gctx, id)`). (5) Q215: `IrToGo.readsOf` skips the test of an `if` that only appends `""` (`dropsAsEmptyAppend`), so the local is declared and used (`_ = first` after its declaration). (6) Sentinel review of P-130: `titles := result_1` at the end of a chain: `ExpressionToStatementLowering.nameHoistedAfter` names the hoisted local after the `val` and `IrToGo.variable` prints the `val` as the same Go variable; `HoistedNames` (called in `IrToGo.generate` once `MutableLists` is known) gives a boxed `MutableList` (`*[]T`, which has to be dereferenced) its own name back. (7) Sentinel review of P-25: `ExpressionToStatementLowering.formKey` has no value form for `add` / `remove` of an `rt.HashSet`, `IrToGo.intrinsicCall` accepts the Boolean-returning hashed spec: `fmt.Println(seen.Add([]int{1, 2}))`; the Go map set path is unchanged.
- Goldens: new `readable_noinline_splice`, `readable_receiver_names`, `dead_local_read` (one per item; the alias, the hashed set and the suspend bridge are `readable_collection_chain`, `set_of_lists`, `concurrent_suspend_bridge`). 39 `.go` files re-blessed by name, every diff reviewed (shorter or equal, same stdout; the changes are names `result_1` -> the val's name, `_this_x` -> `mux` / `srv` / `g` / `builder`, fewer `_t`): debugger_tour, array_api, array_api_2, cancellation, collection_chain, collection_groupby, collection_transforms, collections_core, collections_map_set, comparator_compare_by, concurrent_coroutine_interop, concurrent_group, concurrent_suspend_bridge, ctx_http, destructuring, enum_entry_bodies, everyday_calls, generics_stdlib, http_dsl, http_dsl_server, http_dsl_smoke, inline_noinline, launch_async, list_factory_and_range_map, list_plus_list, map_custom_equals, map_data_class_keys, pair_transforms, readable_collection_chain, set_of_lists, set_operations, stdlib_hash_set, string_builder, stringbuilder_chain, structured, sumof_overloads, suspend_main, test_coroutines (work.go), timeout_nested. `gokt/` regenerated by `launcherSync` (9 files, same naming changes). Docs: `docs/dialect.md` (runSuspending), site pages `guide/concurrency.mdx`, `guide/builders.mdx` (not published).
- Deviations from ticket/spec (+ ADR link): none; no ADR. The `async(Dispatchers.Default) { }` / `launch(Dispatchers.Unconfined) { }` temporary and `x := _t1` of a `when` value are not part of the listed items: Q485.
- Findings / open questions added to docs/open-questions.md: Q215, Q431, Q432, Q442, Q443 resolved (P-138); Q485 (leftovers).
- Verification: `./gradlew build check e2eTest interopTest` (check = goldenTest 359 cases + launcherCheck) green; `./gradlew launcherSync launcherCheck` green (gokt/ regenerated).
