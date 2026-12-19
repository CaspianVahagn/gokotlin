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
- [ ] golden prints Kotlin's result (`v is Long` true for `f<Long>(3)` etc.), gofmt / vet clean
- [ ] if not reproducible: the golden stays as a regression test, Q950 closed with the reason
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q950 row in docs/open-questions.md. P-394's `contradictsInference` already skips the `ctx`.
