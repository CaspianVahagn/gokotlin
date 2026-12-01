# S2-01 · IR inliner integration (`inline`, `reified`, `crossinline`, `noinline`)

| Field | Value |
|---|---|
| Stage / WP | S2.1 (plan) |
| Depends on | S1-07 |
| Route | scout |
| Spec | docs/spec/03-core-language.md#inline-first-stdlib-s2; docs/spec/01-pipeline.md#lowering-order |

## Goal
Run the Kotlin IR inliner over user code and stdlib so `inline` functions and their lambdas vanish from the output.

## Scope
- in: `inline fun` with lambda params inlined at call sites; `noinline`, `crossinline` semantics; `reified` type params (substituted at inline site, usable in `is`/`as`)
- in: non-local `return` and `return@label` from inline lambdas → assignment + `break`/`goto`/labeled block (via returnable-block lowering)
- in: inline functions declared in stdlib (compiled source module) and in user code, same module
- in: temporaries for inlined arguments evaluated once, in order
- in (moved from S1-04): `repeat(n) { println(it) }` inlined to `for it := 0; it < n; it++` (the loop variable is the lambda parameter), no closure allocated; golden `tests/golden/loops_repeat.kt`; reuse the S1-04 counting-loop shape (`GoktOrigins.RANGE_FOR`, see `ForLoopsLowering`)
- out: scope functions content → S2-02; collections → S2-03..05; `@GoIntrinsic` → S2-06; lambdas with receiver → S3-15
- out: inline functions across separately compiled klibs (pre-inlined bodies) → follow-up after ADR-0001 option (a)
- out: inline properties, inline class methods → S3-14

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/InlinePhase.kt` (new) – wires `FunctionInlining` / `PreSerializationFunctionInlining` into the phase list
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/Phases.kt` (extend) – inliner placed first (spec 01-pipeline order)
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ReturnableBlockLowering.kt` (new) – returnable block → statements
- ~~`stdlib/src/kotlin/Inline.kt`~~ not needed: the goldens declare their own `inline fun`s; `repeat` lives in `Standard.kt` (S2-02)
- `tests/golden/inline.kt` + `.out` + `.go` (new) – asserts helper absent from `.go`
- ~~`tests/golden/inline_reified`~~ moved to S3-08
- `tests/golden/inline_nonlocal_return.kt` + `.out` (new)

## Acceptance criteria
- [x] Generated `.go` contains no call to the inlined stdlib function(s) and no closure for inlined lambdas
- [x] `inline fun twice(f: () -> Unit) { f(); f() }`; `twice { println("x") }` → two `fmt.Println` calls inline, no `twice`, no func literal
- [ ] ~~`reified` + `is T` golden~~ moved to S3-08 (needs `Any` and type operators; effort: the inliner substitutes reified types already, the rest is S3-08's `Any` mapping)
- [x] Non-local `return` from the lambda returns from the enclosing function (`.out` proves it)
- [x] `crossinline`/`noinline` lambdas passed on become func literals; others stay inlined (golden `inline_noinline`: `a` inlined and `noinline b` a func literal passed to `Store`; `crossinline c` inside the non-inline `run2 { c() }` is a func literal containing the inlined body; a `noinline` lambda called in the inline body is a local `_t2 := func(){...}; _t2()`)
- [x] Lambda argument with side effects evaluated once and in order
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `compiler/ir/ir.inline/` (`FunctionInlining`, `PreSerializationFunctionInlining`, `SyntheticAccessorLowering`), `CommonLoweringPhases.kt`; Wasm phase list for ordering
- flag `-Xklib-ir-inliner=intra-module` in the stdlib build (research doc)
- pitfall: Go unused variable errors for inlined parameter temps that are never read; drop or `_ =`
- pitfall: temp-name collisions when inlining the same function twice in one scope (`_t<n>` counter must be per Go function, not per inline site)
- pitfall: `Unit`-returning lambdas inlined into expression context produce no value (D9)
- pitfall: Go has no generic methods; `reified` is resolved before codegen, not via Go generics
- pitfall: stdlib recompiled each build (ADR-0001 option b); keep inliner input in a single IR module
- dialect.md: inline/reified semantics, no closure allocation guarantee

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `InlinePhase` (first lowering) runs Kotlin's `FunctionInlining` over the single stdlib+user module with an own `InlineFunctionResolver` and `PreSerializationLoweringContext`; lambda arguments of inline parameters are first upgraded to `IrRichFunctionReference` (the only form the inliner inlines, Q59). `ReturnableBlocks` turns the result into plain blocks: call-site `//line` offsets, hygiene renames of callee variables, collapse of trivial argument variables, result temporary `_t` and a `for { ... break }` wrapper only for non-tail returns, erasure casts of generic inline functions removed (Q60). `IrToGo` emits an `inline fun` only if a reference remains. `repeat` is a stdlib inline function and becomes `for it := 0; it < n; it++` through `ForLoopsLowering`. Non-local return needs no support code (Q49 resolved). `irDump -Pphases=N` shows the IR after N lowerings. `spikes/` and its Gradle include are deleted (Q25 resolved).
- Deviations from ticket/spec: no `ReturnableBlockLowering.kt` / `Inline.kt` (named `ReturnableBlocks.kt`; test helpers live in the goldens). `reified` golden moved to S3-08. `FunctionInlining` is used instead of `PreSerialization*` (internal). Inlined `//line` = call site (Q61). No ADR (ADR-0001 got an "Implemented in S2-01" note).
- Findings / open questions added to docs/open-questions.md: Q59, Q60, Q61, Q62 (Q25, Q49 resolved)
- Verification: `./gradlew build` and `./gradlew check` pass (35 golden cases: 34 PASS, int64_semantics SKIP; unit tests incl. new `InlineTest`); `grep -L "func twice\|func let\|func also" tests/golden/inline.go tests/golden/scope_fns.go` lists both files; no existing golden changed; 36 golden cases after adding `inline_noinline` (see review fix).
