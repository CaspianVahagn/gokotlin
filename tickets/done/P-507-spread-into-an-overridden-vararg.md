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
- [x] goldens with the output of JVM Kotlin for the shapes above; no copy where no body writes
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `VarargWrites` (new, backend `codegen/`) decides for a call `f(*arr)` over every body it can reach: the declaration behind a fake override, all overrides below the called member, members that `I by b`
  passes on, lambdas and references converted to a `fun interface`, the one body of a `super` call. A body keeps the array when it does more than read it (index, `size`, `for`, a stdlib call that gives a
  scalar or a new collection, a read-only alias, a spread into another reading function). Copy where a member can be overridden outside: a header class, library mode, exported packages, no `main`.
  A library header says it per function: role `writes=<param>` (ADR-0045 table), also collected over `@file:GoBuild` variants.
- Small check: `override fun put(vararg xs: Int)` of `put(vararg xs: T)` with `T = Int` is no override in Kotlin (`IntArray` / `Array<Int>`). Kotlin's own error at the override was hidden when a call of the member
  was ambiguous; it is reported now, with the reason and the way out (golden `vararg_override_array_error`).
- Goldens: `vararg_spread_overrides`, `vararg_spread_kept`, `vararg_spread_packages` (header), `vararg_override_array_error`; `override_vararg_delegation`, `override_vararg_generic`, `vararg_any_box` lost copies of reading callees,
  `override_vararg_generic` got one for a `super` call of a writing body. Unit test: `BuildVariantsTest` (shared file, one variant writes).
- Deviations from ticket/spec: none
- Findings: P-521 (a reading callee sees a write through another name of the array during the call)
- Verification: `./gradlew goldenTest` 849 passed, 0 failed; `:compiler:backend:test :compiler:driver:test :compiler:goast:test :compiler:frontend-bridge:test` and `launcherCheck` successful (launcher Go unchanged); `rt`: `go vet`, `go test` ok; the probes also with `--prod`. The new goldens fail with the compiler of HEAD (eca996a2). Docs site sources edited, not published
