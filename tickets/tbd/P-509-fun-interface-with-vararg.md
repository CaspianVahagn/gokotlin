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
- [ ] goldens with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
