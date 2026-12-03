# P-27 · `suspend` as `func(ctx context.Context, …)`, suspend lambdas, `runBlocking`, `suspend fun main`

| Field | Value |
|---|---|
| Stage / WP | S7.1 (plan) |
| Depends on | ADR-0029 accepted |
| Route | scout |
| Spec | docs/adr/0029-coroutines-on-goroutines.md (section 1) |

## Goal
A `suspend fun`, a suspend method and a suspend lambda compile to Go functions with `ctx context.Context` first, calls pass the innermost `ctx`, and `runBlocking` / `suspend fun main` start the root.

## Scope
- in: TypeMapper (`SuspendFunctionN` to func types, extension-function suspend types with the receiver as the second parameter), IrToGo (function signature, call sites, lambdas, method and interface declarations and overrides, `suspend inline` through InlinePhase), `GoNaming` reserves `ctx`, a minimal `kotlinx.coroutines` stdlib file with `runBlocking` and `CoroutineScope` marker (`*rt.Scope`), `rt.RunBlocking` / `rt.RunMain` with a plain root scope (no children yet), `suspend fun main`
- in: diagnostics (`GoktDiagnostic`, `.kt:line:col`) for callable references to suspend functions, `suspend` operators / delegates, `suspend` lambda conversion of a SAM; the frontend already reports a suspend call from non-suspend code
- out: builders and cancellation (P-28, P-29), channels (P-30), Go calls with context (P-34)

## Deliverables
- `stdlib/src/kotlinx/coroutines/Coroutines.kt` (new): `CoroutineScope`, `runBlocking`
- `rt/scope.go` + `rt/scope_test.go` (new): root scope only
- golden cases: `suspend_basic` (S7.1: suspend funs calling each other, method, interface override, suspend lambda parameter, `suspend inline`), `suspend_main`, `suspend_unsupported` (diagnostics, `.err` expectations)
- `docs/dialect.md`: section "Coroutines" (representation only)

## Acceptance criteria
- [ ] `suspend fun f(a: Int): Int` is `func F(ctx context.Context, a int) int`; a call in a suspend body is `F(ctx, 1)`; a suspend lambda has its own `ctx` parameter
- [ ] golden `suspend_basic`, `suspend_main` pass; `suspend_unsupported` reports the diagnostics with positions
- [ ] a user parameter named `ctx` in a suspend function compiles (renamed)
- [ ] `go vet` clean, no unused `ctx` in a suspend function that never uses it (`_ = ctx` or the parameter named `_`: decide, the output stays vet-clean)
- [ ] Q247 (ctx-less `suspend` today) closed
- [ ] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [ ] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Spike evidence: the FIR to IR path keeps `suspend` as a flag, no `Continuation` needed (ADR-0029). The extension function type `@[ExtensionFunctionType] SuspendFunction1<CoroutineScope, T>` arrives with the receiver as the lambda's `$this$builder` parameter. A `ctx` that the body never reads must not trip Go's unused rules (parameters never do; locals do).
