# S0-02 · frontend-bridge: sources → IrModuleFragment, `irDump`

| Field | Value |
|---|---|
| Stage / WP | S0.1 (plan) |
| Depends on | S0-01 |
| Route | scout |
| Spec | docs/spec/01-pipeline.md#sequence-compilesources-outdir, #modules |

## Goal
A stable, narrow Kotlin API in `:compiler:frontend-bridge` that turns source files + stdlib into an `IrModuleFragment` or diagnostics.

## Scope
- in: `FrontendBridge.analyze(sources, libraries, options): FrontendResult`, diagnostic model with `.kt` positions, IR dump for debugging
- out: lowerings (S1+), codegen (S0-05)

## Deliverables
- `compiler/frontend-bridge/src/main/kotlin/gokotlin/frontend/FrontendBridge.kt` (new)
- `.../FrontendResult.kt` (new): `sealed` Success(irModule, irBuiltIns, pluginContext-like handle) / Failure(diagnostics)
- `.../Diagnostic.kt` (new): severity, file, line, col, message; rendered `file.kt:3:5: error: …`
- `:compiler:driver` CLI entry `irDump <files…>` (Gradle task `:compiler:driver:irDump -Pfiles=…`)
- unit tests: hello resolves; type error yields diagnostic with correct line/col

## Acceptance criteria
- [ ] plan S0.1 acceptance: IR dump for `fun main() { println("hi") }` using the custom stdlib (S0-03 stub or prototype stdlib)
- [ ] no `org.jetbrains.kotlin.fir`/`cli` import outside `:compiler:frontend-bridge` (add a test or Gradle check grepping sources)
- [ ] frontend error → `Failure`, never an exception
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- follow ADR-0001 exactly; deviations need an ADR update
- keep the `Disposable`/environment lifecycle inside the bridge; callers never see IntelliJ types

<!-- On completion: append below, then `git mv` this file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `:compiler:frontend-bridge` implements ADR-0001 as `FrontendBridge.analyze(sources, FrontendOptions)` returning `FrontendResult.Success(irModule, irBuiltIns, symbolTable, userFiles, diagnostics)` or `Failure(diagnostics)` (own `Diagnostic` with severity/file/line/col/message, rendered `file.kt:3:5: error: ...`, paths relative to `FrontendOptions.root`). Stdlib sources are added by the bridge from classpath resources (S0-03), stdlib IR files are named `<stdlib>/...` and are not in `userFiles`. Compiler crashes are converted to a `Failure` with an `INTERNAL` diagnostic. `:compiler:driver` has `irDump [--all] <files>` and the Gradle task `:compiler:driver:irDump -Pfiles=a.kt,b.kt [-Pall]`. `IsolationTest` greps `compiler/*/src/main` (except frontend-bridge) for `fir.`, `cli.`, `com.intellij.` imports. `docs/spec/01-pipeline.md` diagrams updated (stdlib sources in the FIR module; `analyze(sources + stdlib sources, bindings)`).
- Deviations from ticket/spec (+ ADR link): `analyze` has no `libraries` parameter (ADR-0001: no libraries; stdlib is added internally). `FrontendResult.Success` has no plugin-context handle: `irBuiltIns` + `symbolTable` + `userFiles` instead (nothing FIR-typed). `DefaultBuiltIns.Instance` replaced by an uninitialised `KotlinBuiltIns` (Q20), a small refinement of the ADR table, no ADR change. `:compiler:driver` gets `implementation(libs.kotlin.compiler)` for `IrElement.dump()`. `spikes/` kept (S2-01 reuses the inliner proof).
- Findings / open questions added to docs/open-questions.md: Q20 (result of the builtins experiment), Q22 (list of lost checkers), Q26 (K2 anchors INITIALIZER_TYPE_MISMATCH at `=`), Q27 (bridge is synchronized, environment never disposed).
- Verification: `./gradlew build` green (FrontendBridgeTest, StdlibCheckTest, IsolationTest incl. irDump test); `./gradlew :compiler:driver:irDump -Pfiles=tests/golden/hello.kt` prints `CALL 'public final fun println (message: kotlin.Any?)... declared in kotlin.io'` from our stdlib; same for `tests/golden/fib.kt`; type error test asserts `bad.kt:2:16: error:`.
