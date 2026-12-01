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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
