# P-509 · A lambda as a `fun interface` whose method has a `vararg` is Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-491 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`fun interface V<T> { fun f(vararg xs: T): Int }`, `V<String> { it.size }` compiles, or is a diagnostic with a position.

## Evidence (reproduced with 0.19.0-alpha)
`undefined: vFunc`, with and without a type parameter: `ClassCodegen.samFuncDecls` leaves out the func type of a method with a variadic, `samConversion` names it. The lambda takes the array, so the type could be
`type vFunc[T any] func(xs []T) int` with the method `func (f vFunc[T]) F(xs ...T) int { return f(xs) }`.

## Scope
- in: lambda, function reference, function value; default members next to it
- out: —

## Acceptance criteria
- [x] goldens with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `ClassCodegen.samFuncDecls` generates the func type of a method with a last `vararg` over the slice (`type vFunc[T any] func(xs []T) int`), the method `F(xs ...T)` gives it a non-nil array. A reference to a function
  with a `vararg` is wrapped (`func(p0 []any) { Out(p0...) }`).
- Goldens: `fun_interface_vararg` (generic, `T?` as `rt.Opt`, default members), `vararg_function_reference`, `fun_interface_vararg_packages` (library header)
- Deviations from ticket/spec: a `suspend` method of a `fun interface` stays the diagnostic it is
- Findings: none
- Verification: `./gradlew goldenTest` 849 passed, 0 failed; `:compiler:backend:test :compiler:driver:test :compiler:goast:test :compiler:frontend-bridge:test` and `launcherCheck` successful (launcher Go unchanged); `rt`: `go vet`, `go test` ok; the probes also with `--prod`. The new goldens fail with the compiler of HEAD (eca996a2). Docs site sources edited, not published
