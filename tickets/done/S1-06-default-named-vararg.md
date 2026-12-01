# S1-06 · Default & named args, `vararg`

| Field | Value |
|---|---|
| Stage / WP | S1.6 (plan) |
| Depends on | S0-06 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#functions--lambdas-s1-06--s1-09 |

## Goal
Resolve default and named arguments at the call site and map `vararg` to Go variadics.

## Scope
- in: defaults evaluated at call site in declaration order; named args reordered to positional with temporaries if side effects could be reordered
- in: `vararg x: T` → `x ...T`; element list → `f(a, b, c)`; spread `*arr` → `f(arr...)`; mixed spread+elements → temp slice
- in: defaults referencing earlier parameters
- out: defaults in constructors → S3-01; defaults on interface/override methods → S3-05/S3-06; `@GoOverloads` exports → post-POC (S6)
- out: `vararg` of primitive arrays (`IntArray`) beyond `Array<T>`/`IntArray` spread basics

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/DefaultArgsLowering.kt` (new) – call-site filling (or adaptation of `DefaultArgumentStubGenerator` to inline at call sites)
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/CallCodegen.kt` (extend) – variadic/spread emission
- `tests/golden/args.kt` + `.out` + `.go` (new)
- `tests/golden/args_order.kt` + `.out` (new) – named args reorder with side effects

## Acceptance criteria
- [x] `fun greet(n: String, g: String = "Hi")`; `greet("A")` → `greet("A", "Hi")`
- [x] `f(b = x(), a = y())` calls `x` before `y` (source order) while passing positionally
- [x] `fun sum(vararg xs: Int)`; `sum(1, 2)` → `sum(1, 2)`; `sum(*arr)` → `sum(arr...)`
- [x] `fun f(a: Int, b: Int = a * 2)` default sees `a`
- [x] Declaration has no synthetic `$default` function in output
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `DefaultArgumentStubGenerator` (generates $default stubs; likely not wanted, spec wants call-site fill)
- pitfall: Go variadic must be last param; Kotlin allows vararg anywhere, use named args then; otherwise emit diagnostic (finding)
- pitfall: Go passes `xs...` by aliasing; Kotlin copies for `*arr`; document or copy
- pitfall: function references to defaulted functions
- dialect.md: default argument evaluation at call site

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `lower/DefaultArgsLowering.kt` fills omitted default arguments at the call site (copy of the default with earlier parameters substituted, offsets of the call, temporaries `_t<n>` in an `ARGUMENTS_REORDERING_FOR_CALL` block when a default reads an argument that is not a constant/`val`, or when a default calls something and a passed argument could run in the wrong order); runs first in `Phases`. Named arguments need nothing (fir2ir already evaluates them in source order into temporaries). `vararg` is a Go variadic in `IrToGo` (`signature`, `userCall`, `sliceOf`): elements, `f(arr...)`, mixed `append(append([]T{a}, arr...), b)...`; `Array<T>`/`IntArray`.. are `[]T` (`TypeMapper`, stdlib `Array.kt` with `size`/`get`/`set`/`...ArrayOf`). Fixed the dropped-call bug: `expr()` and `statement()` in IrToGo now report a diagnostic whenever they produce nothing without one, and the omitted-argument paths report explicitly. Goldens `defaults_regression`, `args`, `args_order`.
- Deviations from ticket/spec (+ ADR link): `CallCodegen.kt` is not a file of its own: the call emission lives in `IrToGo` next to the other call kinds (needs `expr`, `ident`, `imports`). `DefaultArgumentStubGenerator` evaluated and rejected (it emits `$default` functions). Defaults of local functions work now (the S1-07 restriction was removed). Minimal array support added because `vararg` is unusable without it (Q53).
- Findings / open questions added to docs/open-questions.md: Q51 (spread aliasing), Q53 (arrays), Q52 (surrogate pairs in string literals, found on the way); Q47/Q48 rows updated.
- Verification: `mise exec -- ./gradlew build` pass; `./gradlew check` pass (27 PASS incl. new `defaults_regression`, `args`, `args_order`, `toplevel_props`, `templates`; `int64_semantics` SKIP); `cd rt && gofmt -l . && go vet ./... && go test ./...` pass; new unit tests in `CallLoweringTest`; `LineCoverageTest` extended with the five cases (and with `var` / `const` declarations and the literals that initialise them). Changed existing goldens: `primitives.go` only (`println` of Double/Float now goes through `rt.FormatDouble` / `rt.FormatFloat`, Q39; its `.out` is unchanged).
