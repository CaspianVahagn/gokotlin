# P-848 · A jump in `finally` cancels a `return` of the `try`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | - |
| Route | major |
| Spec | compiler/backend |

## Goal
A `continue`, `break` or `return` in `finally` replaces the way out that the `try` or a `catch` has taken, as on the JVM.

## Scope
Silently wrong with 0.22.1-alpha; the JVM gives `end` for all three, here `ret`:

```kotlin
fun a(xs: List<Int>): String { for (x in xs) { try { return "ret" } finally { if (x > 0) continue } }; return "end" }
fun b(xs: Sequence<Int>): String { for (x in xs) { try { return "ret" } finally { if (x > 0) continue } }; return "end" }
fun c(xs: Sequence<Int>): String { for (x in xs) { try { return "ret" } finally { if (x > 0) break } }; return "end" }
```

- An exception in flight is cancelled correctly already (Q134, golden `finally_jump`): `try { error("boom") } finally { if (x > 0) continue }`
- in: `return`, `break` and `continue` in the `try` and in a `catch`, against `return`, `break` and `continue` in `finally`; nested `try`; labels; `use` and `withLock` around it
- `s3p0528` of `compareJvm -Pseed=3`

## Acceptance criteria
- [x] Golden with all pairs; the output is the one of the JVM, normal and `--prod`
- [x] No existing golden without a jump in `finally` changes
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-30
- Cause: a way out of a `try` closure sets a flag that the code after the call reads (ADR-0008). Where the `try` always leaves by a jump, its last way out needs no flag. A `finally` that took this last way out left the flag of the `return` of the body, which then won.
- Summary: a jump in `finally` sets the flag also for the last way out, when the body or a catch may have set it for another one (`TryFrame.flagged` in `IrToGo.kt`). One more assignment in Go, only there.
- Found on the way, the same construct: a `finally` that always jumps or throws ends the function, `cannotComplete` says so now (`try { g() } finally { return 7 }` was an internal error, `missing return`).
- Golden: `finally_cancels_jump`, output from JVM Kotlin 2.5.0: all nine pairs in the `try` and in a catch, several jumps, labels, nested `try`, `use`, an inline function with a `finally`, `run`, a `try` as a value. The dialect has no `withLock` without an import of Go; `guarded` is that form.
- Changed golden: `flow_emit_after_catch_shapes`, a `finally` that always jumps: its flag `_t1` was superfluous and is gone. `tests/compare/known.txt` had no line for seed 3, so none was removed.
- Probes: 1254 generated functions (jump of the body: none, `return`, `break`, `continue`, the same to an outer loop, `throw`; in the `try`, a catch or both; 24 forms of `finally`; five kinds of loop) and 51 by hand, the same as the JVM, normal and `--prod`.
- Deviations: none.
- Verification: see P-847, one run for both.
