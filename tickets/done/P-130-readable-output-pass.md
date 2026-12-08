# P-130 · Idiomatic Go output pass: collection chains, temporaries, wrappers

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 |
| Depends on | — |
| Route | scout |
| Spec | docs/open-questions.md (Q215, Q217, Q431, Q432, Q442, Q443), CLAUDE.md Definition of Done |

## Goal
Common Kotlin shapes produce Go that a Go developer would write: no `var _t1; { result := ... ; _t1 = result }` blocks for collection chains, no lambda temporaries called once, no wrapper closures that only forward.

## Scope
- in: chained inline collection calls (`books.filter { }.map { }`) emit straight-line statements (`result := ...; for ...`, the next step reads the previous slice) instead of a block plus a temporary per step (found on the docs landing page "Kotlin in, Go out"); `use { w, r, next -> }` middleware without the `_t3 := func` temporary (Q432); a noinline lambda spliced in more cases (Q431); implicit receiver names (`_this_<type>`, Q442); `runSuspending(gctx) { f(id) }` as the plain call (Q443); discarded constructor calls and remaining dead statements (Q215, Q217)
- out: changes of semantics; anything needing a new ADR (ticket it)

## Acceptance criteria
- [x] golden `readable_collection_chain` (the landing-page example: `books.filter { it.pages > 300 }.map { it.title }`) emits at most ~10 lines of Go with no `_t` temporary
- [x] every re-blessed golden diff reviewed; `launcherSync` + `launcherCheck` green; landing page example re-generated in `../gokotlinDocs` (`src/content/docs/index.mdx`; publishing is left to the sentinel)
- [x] each listed Q row set to `resolved (P-130)`, `drop` with the documented reason, or split into a follow-up ticket
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: the collection chain is straight-line Go. `ReturnableBlocks.convert`: a value-wanted inlined block whose only exit is its final `return v` (previously `var _t T; { ...; _t = v }; _t` when it declared locals) now returns `{ decls; stmts; v }` and the later expression-to-statement pass hoists the declarations into the enclosing statement list; `claim` renames them (`result`, `result_1`, ...) against the user's variables and earlier hoisted blocks. `ReturnableBlocks.collapse`: an inlined argument that is such a block ending in a read of its own `val` (the receiver of the next call in a chain) is spliced in place and the `val` is the argument, so no `_t` temporary. Golden `readable_collection_chain` (landing-page example): 14 lines of Go for the whole file, none a `_t`. `IrToGo`: a discarded constructor call is the Go call `NewBroken()` (Q217, golden `discarded_constructor`). Landing page example in `../gokotlinDocs/src/content/docs/index.mdx` regenerated (not published).
- Re-blessed goldens (83, each stdout still equal to Kotlin and gofmt / vet clean; every diff reviewed, all shorter or equal, none with more `_t`): array_api, array_api_2, array_filter_not_null, cancellation, chunked_lists, collection_aggregates, collection_aliases, collection_chain, collection_empty, collection_groupby, collection_search, collection_sumof, collection_transforms, collections_core, collections_map_set, concurrent_coroutine_interop, ctx_http, destructuring, enum_entry_bodies, enums, everyday_calls, export_errors, export_types, flow, fun_interface_sam, generics, generics_list_widening, generics_more, generics_stdlib, go_arrays, go_field_writes, go_func_values, go_generics_slices, go_member_references, go_tags, go_tags_multi, http_dsl, http_dsl_smoke, inline, lateinit_check, launch_async, list_factory_and_range_map, list_plus_list, map_data_class_keys, map_iteration_api, map_lookup_no_rt, nullability, nullable_collections, nullable_collections_more, pair_transforms, pairs, result, scope_fns_nested, sequences_basic, sequences_lazy, sequences_terminal, sequences_types, set_operations, sort_descending, stdlib_collection_gaps, stdlib_hash_set, string_api_more, string_builder, string_slice_constants, stringbuilder_chain, strings, strings_utf8, structured, sumof_overloads, suspend_basic, suspend_main, sync_withlock_readable, test_assertions, test_coroutines, timeout_nested, try_stdlib, widen_nullable_primitive_list, debugger_tour (tests/debug), and the P-129 cases collection-using goldens `mutable_list_plus_assign`, `typealias_basic`, `with_index_map`, `comparator_compare_by`, `generic_set_element`. `http_dsl` also carries the uncommitted `uint16(...)` change of the binder work.
- Deviations from ticket/spec (+ ADR link): Q431, Q432, Q442, Q443 and Q215 are not done here; they are split to P-138 (they need the lambda / receiver lowerings, not the block hoisting). The docs site pages other than the landing page still show older collection output with `_t` temporaries in some snippets.
- Findings / open questions added to docs/open-questions.md: Q217 resolved; Q215, Q431, Q432, Q442, Q443 split to P-138.
- Verification: see the scout report (`./gradlew build check e2eTest launcherCheck`, `launcherSync`, rt `go vet` / `go test`).
