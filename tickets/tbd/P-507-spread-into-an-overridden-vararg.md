# P-507 · A spread array is changed by an override that writes to its `vararg`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-492 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`o.f(*arr)` never changes `arr`, as in Kotlin, whichever body runs.

## Evidence (reproduced with 0.19.0-alpha)
**Silently wrong.** `interface I { fun grow(vararg xs: Int): Int }`, `class C : I { override fun grow(vararg xs: Int): Int { xs[0] = 9; return xs[0] } }`, `val a = intArrayOf(1, 2); (C() as I).grow(*a); println(a[0])`
prints `9`, Kotlin `1`. The copy (`slices.Clone(a)...`, Q51) is only made when the called function itself has a body that writes: `IrToGo.mayWriteVararg` answers false for a member without a body, and does not look at

- an abstract or interface member (above), and an open member whose own body only reads while an override writes
- a fake override (`super.f(*xs)` or `B().f(*c)` where `B : A()` only inherits `f`): it has no body, the one of `A` writes

P-492 makes more programs reach it (an override of a member of a generic supertype compiles now).

## Scope
- in: the real declaration behind a fake override; the overrides of the member in the program, or a copy where they are not all known (a library)
- out: a member that the compiler makes for `I by b` passes the array on, as Kotlin does

## Acceptance criteria
- [ ] goldens with the output of JVM Kotlin for the shapes above; no copy where no body writes
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
