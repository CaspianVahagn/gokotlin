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
- [ ] one golden per item, output equal to Kotlin JVM; the goldens listed above re-blessed on purpose and every diff reviewed
- [ ] each listed Q row set to `resolved (P-138)` or `drop` with the reason
- [ ] Definition of Done (CLAUDE.md) satisfied; `launcherSync` + `launcherCheck` green

## Notes
P-130 made the collection chain itself flat (`ReturnableBlocks.convert` hoists the declarations of a value-wanted inlined block, `collapse` splices an argument block that ends in a read of its own `val`), and discarded constructor calls (Q217). The names to keep unique when blocks hoist are in `FunctionPass.claim`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
- leftover alias: a chain assigned to a val ends in `titles := result_1` (golden readable_collection_chain); name the last hoisted result after the val instead (sentinel review of P-130).
- hashed sets: `println(s.add(x))` becomes `_t := !s.Has(x); s.Add(x)` (ExpressionToStatementLowering), although `HashSet.Add` returns the bool: use it directly (sentinel review of P-25, golden set_of_lists).
