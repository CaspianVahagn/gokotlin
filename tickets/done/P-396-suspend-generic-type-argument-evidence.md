# P-396 · Type-argument evidence of a generic `suspend` call is read one argument off (Q950)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta) |
| Depends on | P-394 |
| Route | major |
| Spec | docs/dialect.md#generics |

## Goal
A generic `suspend` call keeps or drops its Go type arguments by the same evidence as a non-suspend call; the `ctx` that `callArgs` puts first is not taken as evidence.

## Scope
- in: verify Q950 with a golden first (`suspend fun <T> f(v: T)` called as `f<Long>(3)`, `f(2.5f)`, `f(3u)`, a two-parameter `suspend fun <T> g(a: Int, v: T)`, an extension `suspend fun <T> T.h()`), then fix the evidence index in `typeArguments` (IrToGo) if it is wrong.
- out: everything else in `typeArguments` (P-394 done).

## Deliverables
- `tests/golden/suspend_generic_type_argument/` (new)
- `compiler/backend/.../IrToGo.kt` if the golden shows the bug

## Acceptance criteria
- [x] golden prints Kotlin's result (`v is Long` true for `f<Long>(3)` etc.), gofmt / vet clean
- [x] if not reproducible: the golden stays as a regression test, Q950 closed with the reason
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q950 row in docs/open-questions.md. P-394's `contradictsInference` already skips the `ctx`.

## Completion note (2026-12-19)
- Summary: reproduced, and silently wrong (not only a missed optimisation): the evidence loop of `typeArguments` (IrToGo) read the Go of argument i-1 for a suspend callee, so the always-typed `ctx` counted as evidence and Go inferred its default type: `f<Long>(3)` was `F(ctx, 3)` (`v is Long` false), `f(2.5f)` a `float64`, `f(3u)` an `int`, `g<Long>(n, 3)` read the typed `n`, the extension `3L.h()` read the `ctx` for its receiver, the lifted generic suspend member `Box(n).pair<Long>(5)` the `ctx` for `r`. The other direction was noise: `g(1, l)` read the untyped `1` for `v` and kept `G[int64]`. Fix: the loop starts at `firstValueArg(callee)` (1 after the `ctx` of a suspend function, else 0), now shared with P-394's `contradictsInference`. All three callers of `typeArguments` (`userCall`, `liftedCall`, `constructorCall`) pass the `GoArgs` of `callArgs`, which is where the `ctx` comes from, so the offset holds for each. Now `F[int64](ctx, 3)`, `F[float32]`, `F[uint]`, `G[int64](ctx, n, 3)`, `Any_h[int64](ctx, 3)`, `Box_pair[int, int64](...)`; `F(ctx, 3)`, `F(ctx, n)`, `G(ctx, n, l)`, `G(ctx, 1, l)`, `Any_h(ctx, n)`, `Box_pair(NewBox(l), ctx, n)` stay without type arguments, `F[any](ctx, l)` (P-394) is kept.
- Golden: `tests/golden/suspend_generic_type_argument/` (new; expected output written by hand from Kotlin semantics; before the fix it printed `3 Int false` on line 1). No other golden `.go` changed.
- Deviations: beyond the ticket's forms, also a generic suspend member of a generic class (lifted call, receiver evidence plus the `ctx`) and the noise direction (`g(1, l)`). No user-visible documented behaviour changed (the fix makes the output match docs/dialect.md#generics), so no docs update.
- Findings added: none. Q950 moved to docs/close_questions.md (resolved P-396); CHANGELOG `## Unreleased` / `### Fixed` entry.
- Verification: `goldenTest -Pcase=<c>` PASS for `suspend_generic_type_argument`, `generic_any_typed_argument`, `any_element_constant_type` and every golden whose `.kt` mentions `suspend` / `runBlocking` / coroutines (31 cases: cancellation .. timeout_nested, incl. `suspend_basic` and `export_throws_generic`, the two with a generic `suspend fun`); `:compiler:backend:test` pass (34 tests). Full gate left to the sentinel.
