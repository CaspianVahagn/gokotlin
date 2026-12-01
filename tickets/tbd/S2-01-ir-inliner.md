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
- `stdlib/src/kotlin/Inline.kt` (new) – tiny test inline helpers (`inline fun twice(f: () -> Unit)`)
- `tests/golden/inline.kt` + `.out` + `.go` (new) – asserts helper absent from `.go`
- `tests/golden/inline_reified.kt` + `.out` (new)
- `tests/golden/inline_nonlocal_return.kt` + `.out` (new)

## Acceptance criteria
- [ ] Generated `.go` contains no call to the inlined stdlib function(s) and no closure for inlined lambdas
- [ ] `inline fun twice(f: () -> Unit) { f(); f() }`; `twice { println("x") }` → two `fmt.Println` calls inline, no `twice`, no func literal
- [ ] `inline fun <reified T> isT(x: Any) = x is T` at `isT<String>(v)` → `_, ok := v.(string)`-style check, no helper
- [ ] Non-local `return` from the lambda returns from the enclosing function (`.out` proves it)
- [ ] `crossinline`/`noinline` lambdas passed on become func literals; others stay inlined
- [ ] Lambda argument with side effects evaluated once and in order
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
