# P-361 · **Probably silently wrong.** `x is Box<*>` of a generic class tests the structural erased `BoxAny` interface (Q844)

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-354 |
| Depends on | P-354 |
| Route | major (type tests, generic class codegen) |
| Spec | docs/dialect.md (generics, type checks), ADR-0021 |

## Goal
`x is Box<*>` / `as Box<*>` / `when (x) { is Box<*> -> }` for a generic final or open class answer as Kotlin does (nominal).

## Problem
The erased `BoxAny` interface that the test uses is structural: any value whose type has the same erased members passes; for a class with no erased members the interface is empty and every value passes (found in P-354, not verified).

## Scope
- in: verify with a golden first; if wrong, give the erased interface a marker (the P-354 mechanism: `GoNames.marker`, `interfaceMarkers`) that only instantiations of `Box` declare.
- out: `is Source<*>` of a generic interface (unsupported, ADR-0021).

## Acceptance criteria
- [ ] golden `generic_class_nominal_type_test`: a `Box<*>` test against an unrelated class with the same members, an empty generic class against `Any` values, positive cases (several instantiations), `when`, `as` CCE, `as?`
- [ ] Definition of Done (CLAUDE.md) satisfied
