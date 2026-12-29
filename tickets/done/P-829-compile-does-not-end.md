# P-829 · The compiler does not end for nested `map` with `?.let`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | P-797 |
| Route | major |
| Spec | docs/research/2026-12-compare-with-jvm.md, docs/dialect.md |

## Goal
This program compiles in a normal time:

```kotlin
fun main() { println(listOf<List<List<Int>?>?>(null).map { xs -> xs?.let { it.map { v -> v?.let { it.map { 1 } } } } }) }
```
Today the compiler was stopped after 165 s.

## Scope
- in: find the pass whose time grows with the depth (stack dumps show `SelectValueLowering`); measure depth 1, 2, 3, 4, before and after
- in: a test that fails when the time grows exponentially again

## Acceptance criteria
- [x] The small programs as golden cases, same output as the JVM, normal and `--prod`
- [x] The lines of the causes are gone from `tests/compare/known.txt` and `causes.txt`, and `./gradlew compareJvm` finds nothing new
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-797 (2026-12-29) with generated programs, not caused by 0.22.0-alpha as far as known.
- Cause in `causes.txt`: `endless-compile`. Seed 2, program 11.

## Completion note
- Date: 2026-12-29
- Cause: `SelectValueLowering.visitContainerExpression` handed all statements of a block to `list`, which transforms each of them, and then transformed the last one, the value, again. Every block with a value around an expression doubled the work, and an inlined `map` or `let` is several of them. The nullable parts of the ticket's program do not matter; plain `map` in `map` doubled too. The second visit is gone.
- The lines came with P-541 (commit 3d5b6b66), so 0.20.0-alpha, 0.21.0-alpha and 0.22.0-alpha have it. This was read from the history, no old compiler was run.
- Time for one compile (busy machine, load 15 to 25; a small program takes 3 to 6 s there), by levels inside an outer `map`:

| | 1 | 2 | 3 | 4 | 6 |
|---|---|---|---|---|---|
| `v.let { it.map { } }` before | 3.6 s | 58.8 s | stopped at 60 s | stopped at 60 s | |
| after | 9.9 s (first compile) | 5.7 s | 4.2 s | 3.6 s | 3.1 s |
| `v?.let { it.map { } }` before | 6.4 s | stopped at 60 s | stopped at 60 s | stopped at 60 s | |
| after | 3.6 s | 3.9 s | 3.5 s | 3.3 s | 3.3 s |
| `v.map { }` before | 6.8 s | 5.4 s | 5.2 s | 33.2 s | |
| after | 3.9 s | 3.8 s | 3.5 s | 3.3 s | 3.1 s |

- Other passes: 19 shapes of nested expressions (`if`, `when`, `try`, `?:`, `?.let`, `let`, `also`, `run`, lambdas, `fold`, `sumOf`, objects, calls, templates, `&&`) and nested `select`s compile at depth 14 in the time they need at depth 2, so no other pass showed the pattern.
- Golden: `nested_let_map`. Test: `NestedLambdasCompileTimeTest` (30 s for each source). No line of `known.txt` named the cause (seed 1 has no such program); it is gone from `causes.txt`, and `compareJvm -Pseed=2 -Ponly=11`, the program that hung, is the same on both sides, normal and `--prod`.
- Verification: `goldenTest` and `goldenProdTest` of the case, `NestedLambdasCompileTimeTest`. The full runs were made once after P-832, see there.
