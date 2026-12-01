# S3-15 · Lambdas with receiver / type-safe builders

| Field | Value |
|---|---|
| Stage / WP | S3.15 (plan) |
| Depends on | S3-01, S2-01 |
| Route | drone |
| Spec | docs/spec/03-core-language.md |

## Goal
Compile `T.() -> Unit` lambdas and DSL builders to Go funcs taking the receiver as the first parameter.

## Scope
- in: function types with receiver -> `func(this *T)`, lambdas with receiver (`this` and implicit member access), builder functions `html { head { title("x") } }`, `@DslMarker` accepted (checked by frontend), `apply`/`with`/`run` style (S2-02) on top, nested builders, extension-lambda stored in a field/param, receiver-lambda call `block(this)` / `this.block()`.
- out: scope functions themselves (S2-02), generic receiver types (S3-13), coroutine builders.

## Deliverables
- `tests/golden/dsl_builder.kt` + `.out` + `.go` (new) – HTML-builder DSL with nested tags and attributes
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ReceiverLambdaLowering.kt` (new) – maybe thin: IR already turns receiver into first param; verify with S1-07 closure codegen
- `docs/dialect.md` – "Lambdas with receiver"

## Acceptance criteria
- [ ] `fun html(init: Html.() -> Unit): Html` emits `func html(init func(this *Html)) *Html`
- [ ] nested lambdas bind implicit receivers correctly (inner `this` vs outer via `this@outer`)
- [ ] golden prints the rendered HTML string exactly
- [ ] closure captured variables observe mutation (Go capture by reference; no SharedVariables lowering)
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Receiver parameter is named `this` in Go output? `this` is not a Go keyword but keep readable: name it `this` for receiver lambdas, `_this1` when nested.
- Inline variants have no closure at all (S2-01).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: a lambda with a receiver is a Go function literal whose first parameter is the receiver, as the IR already has it (`IrToGo.funcLit` accepts `ExtensionReceiver`; it still rejects context parameters). `GoNames` names the receiver of a lambda (origin LOCAL_FUNCTION_FOR_LAMBDA) `this`, and `_this<depth>` for a lambda nested in receiver lambdas of the same function; other extension receivers keep their type-based name (S3-10 goldens unchanged). Implicit member access is a call on that name, `this@outer` the outer one. `DslMarker` is in `stdlib/src/kotlin/Annotation.kt`; an annotation class of the user's code emits nothing (`ClassCodegen.declare`, `supported`). Golden `dsl_builder` (HTML builder: nested tags and attributes, `this@body`, a stored receiver lambda called as `t.f()` and `f(t)`, `apply`/`run`, a local extension function, a captured `var`), added to `LineCoverageTest`. `docs/dialect.md`: "Lambdas with receiver and builders".
- Deviations from ticket/spec (+ ADR link):
  - `ReceiverLambdaLowering.kt` was not written: the IR already has the receiver as the first parameter, so the change is in `IrToGo.funcLit` and the naming in `GoNames`.
  - The sketch `func html(init func(this *Html)) *Html` is `func Html_2(init_ func(*Html)) *Html` in the golden: the top-level function `html` takes the Go name `Html` (D22, capitalised) and clashes with the type `Html`, so S1-10 mangles it to `Html_2`; the parameter `init` is escaped `init_`; and a Go function type carries no parameter names, so the `this` is in the lambda literal only (`func(this *Html) {...}`), Q120.
  - Context parameters of a lambda stay unsupported (a diagnostic).
  - Two driver tests that encoded the old rejections were updated: `DriverTest` (the `annotation class` example is now accepted, the nested class example replaces it) and `ExpressionLoweringTest` (a lambda with a receiver compiles, asserted positively).
- Findings / open questions added to docs/open-questions.md: Q120
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=dsl_builder` PASS; `mise exec -- ./gradlew check :stdlib:checkStdlib` 95 passed, 0 failed (BUILD SUCCESSFUL); rt gofmt/vet clean.
