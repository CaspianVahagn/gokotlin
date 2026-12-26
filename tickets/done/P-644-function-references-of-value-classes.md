# P-644 · `V::dot` and `v::dot` of a value class

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), after 0.20.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
A reference to a member of a value class is a function value, as it is for a data class.

## Evidence
GG-002 (`~/development/gokotlin/gokt-gg/ray-trace/docs/gokotlin-findings.md`): `vs.zip(vs, V::dot)` and `v::dot` are refused with a diagnostic. GG-003 beside it: `listOf(1.0, 4.0).map(::sqrt)` is refused with a clear message, the limit is not in `docs/dialect.md`.

## Scope
- in: unbound and bound references to members of value classes; the limit of references to intrinsic stdlib functions in `docs/dialect.md`, or references to those that are one Go function (`math.Sqrt`)

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: `ClassCodegen.memberReference` makes `V.Dot` and `v.Dot` for a value class. `BoundReferenceLowering` (new) turns a bound property reference and a bound reference with an adapter into the lambda it stands for, with the receiver evaluated once where the reference is. `kotlin.reflect.KPropertyN` is a Go func type, so `val x = V::x` works. A function of the stdlib that is one Go function of the same type is that function (`::sqrt` is `math.Sqrt`, `IntrinsicSpec.goFunction`). A function value that nobody reads evaluates its receiver only.
- Also fixed, for all classes: a bound reference with an adapter (`val f: () -> String = c::show` with a default left out) was Go that does not compile; `listOf(C::split).contains(C::split)` was `false` (Kotlin: `true`) for a member whose reference needs a func literal, now the diagnostic of P-461; a bound reference in front of an operand that jumps counted as free of effects.
- Deviations: `::sqrt` of `Float` and the references listed in `docs/dialect.md` stay a diagnostic.
- Findings: P-661 (the remaining callable references).
- Verification: `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:test checkStdlib` pass; six new goldens with the output of Kotlin/JVM (`data class` for `value class` there), each also compared as a `--prod` build, and `callable_reference_unsupported`; 219 goldens that use a reference, a value class or a Go package, 90 of them also `--prod`; no expected file of an existing golden changed. The full gate is run by the sentinel.
