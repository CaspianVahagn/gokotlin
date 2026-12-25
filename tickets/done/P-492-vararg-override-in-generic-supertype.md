# P-492 · An override with a `vararg` of a member of a generic supertype is rejected

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-480 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`interface C<T> { fun all(vararg xs: Int): T }`, `class IC : C<Int> { override fun all(vararg xs: Int): Int = xs.sum() }` compiles.

## Evidence (reproduced with 0.19.0-alpha, found by P-487)
A false diagnostic: `unsupported: override of all with another Go signature than the member it overrides (a covariant result type; Go has no covariance)`. `ClassCodegen.overriddenSignature` maps
the parameter of a generic supertype by its array type (`[]int`), `signature` of the override by its element type (`int`, a Go variadic). A supertype without type parameters is right.

## Scope
- in: `vararg` as the last parameter, of a concrete type and of `T`, interfaces and classes, together with a `T?` (P-487)
- out: —

## Acceptance criteria
- [x] goldens with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `ClassCodegen.overriddenSignature` has a last `vararg` as the Go variadic of its element type, as `signature` of the override does, and the two are compared with their variadic flag. A member that the compiler makes
  for `I by b` passes its `vararg` on (`b.All(xs...)`), which was a diagnostic with and without type parameters
- A `vararg` that overrides an `Array` parameter, or the other way round, stays a diagnostic with a message of its own (it said covariant)
- Goldens: `override_vararg_generic`, `override_vararg_delegation`, two cases in `override_nullable_t_errors`. No existing golden changed
- Deviations from ticket/spec: delegation added, it is the same construct
- Findings: P-507 (silently wrong, not new: `o.f(*arr)` changes `arr` when an override writes to its `vararg`), P-509 (a lambda for a `fun interface` with a `vararg`)
- Not changed: `vararg xs: T?` needs a nullable type argument (ADR-0021)
- Verification: with P-487 (its completion note)
