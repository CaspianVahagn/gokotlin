# P-141 · Readable output, third pass: dispatcher builders, `val x = if/when` temporaries, beta reduction with name clashes

| Field | Value |
|---|---|
| Stage / WP | post-POC, left over by P-138 (Q485) |
| Depends on | P-138 |
| Route | scout |
| Spec | docs/open-questions.md Q485, CLAUDE.md Definition of Done (readable output) |

## Goal
The last common shapes that still print a `_t` temporary in generated Go print the code a Go developer would write.

## Scope
- in: (1) `launch(Dispatchers.X) { }` / `async(Dispatchers.X) { }` (the context overloads, intrinsic ignores the context argument) splice the block literal like the plain `launch { }` instead of `_t4 := func(ctx, _this1) {...}; this.Launch(_t4)` (golden `cancellation`); (2) `val x: T? = if (...) a else b` / `when` assigns `x` directly (`var x *T; if ... { x = ... } else { x = nil }`) instead of `var _t1; ...; x := _t1` (golden `cancellation`, `late := _t1`); (3) `ReturnableBlocks.betaReduce` renames the clashing locals of the body (via `FunctionPass.claim`) instead of skipping the reduction, so the call no longer stays `_t1(w, r)`
- out: semantic changes; new ADRs

## Acceptance criteria
- [ ] golden per item (`readable_dispatcher_builders`, `readable_val_if_when`, `readable_beta_clash`), output equal to Kotlin JVM; re-blessed goldens reviewed one by one
- [ ] Q485 set to `resolved (P-141)`
- [ ] `launcherSync` + `launcherCheck` green; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
