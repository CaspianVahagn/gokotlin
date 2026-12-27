# P-701 · Go that does not compile: a write of a `lateinit var` of a companion, a call of a `suspend` or bounded function value

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
Both programs compile and print what JVM Kotlin prints.

## Evidence
Found by the triage of Q216 and Q591, 2026-12-27.

1. `class Q { companion object { lateinit var t: String } }; Q.t = "q"`: `cannot use "q" (untyped string constant) as rt.Lateinit[string] value in assignment` (a `lateinit var` of an `object` works).
2. `val f: suspend (Long?) -> Unit = { println(it) }; f(n)` with `n: Long`, and `f(4L)`: `cannot use n (variable of type int64) as *int64 value` (`IrToGo.invokeArgs` skips a `suspend` callee).
3. `fun <F : (Long?) -> Unit> g(f: F) = f(5L)`: `cannot call f (variable of type F constrained by any)`.

## Acceptance criteria
- [x] Golden with the three programs and the output of JVM Kotlin (or a diagnostic for 3, not Go that does not compile)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: a `lateinit var` of a companion is the holder `rt.Lateinit[T]`, as a top-level one, also where the companion is lazy (accessors start it first; `TypeMapper.isPackageLateinit`, `ClassCodegen.lazyCompanionProperty`). `IrToGo.invokeArgs` converts the arguments of a `suspend` function value too. A value of a type parameter whose bound is a function type is a diagnostic where it is called or made a function (`IrToGo.typeParameterAsFunction`): Go can call `f` of `F func(*int64)` only with a constraint `~func(..)`, which Go's inference and the erased forms of `F` do not carry.
- Deviations: none (the ticket allows the diagnostic for the third part).
- Findings: Q591 closed. New ticket P-713 (`strings` not imported for a type).
- Verification: probe against JVM Kotlin (43 lines, also `--prod`); goldens `companion_lateinit_suspend_values`, `bounded_function_value_unsupported` (new).
