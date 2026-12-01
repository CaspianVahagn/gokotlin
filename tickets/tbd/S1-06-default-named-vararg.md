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
- [ ] `fun greet(n: String, g: String = "Hi")`; `greet("A")` → `greet("A", "Hi")`
- [ ] `f(b = x(), a = y())` calls `x` before `y` (source order) while passing positionally
- [ ] `fun sum(vararg xs: Int)`; `sum(1, 2)` → `sum(1, 2)`; `sum(*arr)` → `sum(arr...)`
- [ ] `fun f(a: Int, b: Int = a * 2)` default sees `a`
- [ ] Declaration has no synthetic `$default` function in output
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `DefaultArgumentStubGenerator` (generates $default stubs; likely not wanted, spec wants call-site fill)
- pitfall: Go variadic must be last param; Kotlin allows vararg anywhere, use named args then; otherwise emit diagnostic (finding)
- pitfall: Go passes `xs...` by aliasing; Kotlin copies for `*arr`; document or copy
- pitfall: function references to defaulted functions
- dialect.md: default argument evaluation at call site

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
