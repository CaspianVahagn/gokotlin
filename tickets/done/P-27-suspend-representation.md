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
- [x] `suspend fun f(a: Int): Int` is `func F(ctx context.Context, a int) int`; a call in a suspend body is `F(ctx, 1)`; a suspend lambda has its own `ctx` parameter
- [x] golden `suspend_basic`, `suspend_main` pass; `suspend_unsupported` reports the diagnostics with positions
- [x] a user parameter named `ctx` in a suspend function compiles (renamed)
- [x] `go vet` clean, no unused `ctx` in a suspend function that never uses it (`_ = ctx` or the parameter named `_`: decide, the output stays vet-clean)
- [x] Q247 (ctx-less `suspend` today) closed
- [x] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [x] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Spike evidence: the FIR to IR path keeps `suspend` as a flag, no `Continuation` needed (ADR-0029). The extension function type `@[ExtensionFunctionType] SuspendFunction1<CoroutineScope, T>` arrives with the receiver as the lambda's `$this$builder` parameter. A `ctx` that the body never reads must not trip Go's unused rules (parameters never do; locals do).

## Completion note
- Date: 2026-12-03
- Summary: `suspend` is `func(ctx context.Context, ...)`. `FuncTypes` maps `kotlin.coroutines.SuspendFunctionN` to the Go func type with `context.Context` first (the extension receiver of `suspend CoroutineScope.() -> T` follows it); `TypeMapper.contextType()` / `CoroutineScope` is `*rt.Scope`. `IrToGo.signature` puts the parameter `ctx` first for every suspend function, method, lambda and local function; `callArgs` and the suspend `invoke` pass the innermost `ctx` (a suspend lambda's own parameter shadows the outer one), so top-level calls, member calls, interface and abstract members, overrides, generic lifted members, extension functions and function values all follow with no further change; `overriddenSignature` of a generic supertype adds the context, and suspend members stay out of the erased star-projection interface. `GoNaming` reserves `ctx` (a user parameter, local or lambda parameter becomes `ctx_`) and `context` (an import qualifier). `suspend fun main()` is `func main() { defer rt.Uncaught(); rt.RunMain(func(ctx context.Context) { ... }) }`. `suspend inline` and suspend lambdas of inline functions go through InlinePhase unchanged. New: `stdlib/src/kotlinx/coroutines/Coroutines.kt` (`CoroutineScope`, `runBlocking`), `rt/scope.go` (`Scope`, `RunBlocking`, `RunBlockingUnit`, `RunMain`; root scope only) with `rt/scope_test.go`, and the `GoIntrinsic.unitTarget` template (a block without a Go result cannot instantiate a generic `func(...) T`: `runBlocking { println() }` is `rt.RunBlockingUnit`). Diagnostics (golden `suspend_unsupported`): callable reference to a suspend function, `suspend operator fun`, SAM conversion to a `fun interface` with a suspend method; a suspend delegate operator is already rejected by the frontend (`'operator' modifier is not applicable to function: must not be suspend`), and a suspend call from non-suspend code is the frontend's too.
- Deviations from ticket/spec (+ ADR link): `GoIntrinsic.unitTarget` added (ADR-0029 amendment, Q253); `context` is also an import qualifier now (a local of that name is `context_`); `suspend_unsupported` has no `.race` marker (it never runs). No new ADR.
- Findings / open questions added to docs/open-questions.md: Q253 (Unit twins of generic builders), Q254 (package-level `ctx` / `context`), Q255 (trailing `return` after `= runBlocking`), Q256 (no widening adapter for suspend function values); Q247 resolved.
- Verification (green): `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` (235 golden cases), `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)`; goldens `suspend_basic`, `suspend_main` (both `.race`), `suspend_unsupported`; all 232 earlier cases byte-identical.
