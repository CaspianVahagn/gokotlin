# P-842 · `?:` as an operand of a calculation

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-830 |
| Route | major |
| Spec | see scope |

## Goal
`(a ?: b) + c` compiles whatever `a` is, and gives what the JVM gives.

## Scope
Reproduced with 0.22.1-alpha, internal error, the Go does not compile:

```kotlin
fun main() { val x = 2; val n = (x.takeIf { a -> a != 10 } ?: 42) + 10; println(n) }           // cannot convert _t1 (variable of type *int) to type int
fun main() { val x = 7; if ((x.takeIf { it > 3 } ?: 42) % 2 == 1) println("odd") }             // the same
fun main() { var a = 0; val m = (emptyList<Int>().minOrNull() ?: (run { if (run { a = 3; true }) return; a } % 1000)) to 1.0; println(m) }
// cannot convert struct{}{} (value of type struct{}) to type int
```

- These work with 0.22.1: `x.takeIf { } ?: 42` alone, `println((x.takeIf { } ?: 42) % 10)`, `takeUnless`, `Long`, an expression body, `val y = x.takeIf { }; (y ?: 42) % 10`, `xs.firstOrNull { } ?: 42`. So the place of the expression decides, not only its form
- in: the cause; `Int`, `Long`, `Double`, `Boolean`, `String`, value classes; left and right operand; comparison, argument, template, index, condition, `return`
- in: the third program, a `return` inside the right side, may have another cause; `s2p0679` and `s2p0938` of `compareJvm -Pseed=2`

## Acceptance criteria
- [x] Golden with the forms above; the output is the one of the JVM, normal and `--prod`
- [x] `compareJvm -Pseed=2 -Ponly=679,938` shows no difference
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-30
- Cause 1 (first two programs): not the place of the expression decides, but whether the compiler can tell that the left side is not null. `x` is a `val` with a constant, so the inlined `takeIf { it != 10 }` always gives `x`, and `InlinedConstantConditions` drops the null test of the `?:`. What stays is the `else` of the elvis: its temporary, an `Int?`, in the place of an `Int`. Of a `when` that stays, each branch is converted where it is stored; of a decided one nothing did it, and an operand has no declared type that would. `println((x.takeIf { } ?: 42) % 10)` failed on the unchanged compiler too when `x` is such a `val`; with a parameter every form works.
- Fix 1: `InlinedConstantConditions.asResult` gives the result the type of the `when`, with the cast of a smart cast (`unboxed`), only when the nullable Go type is a box. `n := x + 10` is the Go of the first program: no box, no pointer.
- Cause 2 (third program): its own. `cannotComplete` did not know that a condition that does something and is then `true` (`run { a = 3; true }`) is always `true`, while `ExpressionToStatementLowering` makes just that of it. The operand was found to have no value when the call around it was already being written.
- Fix 2: `cannotComplete` (`LowerUtil.kt`) reads such a condition as `true`, also of a `do { } while`, and does not ask the branches behind it. `ExpressionToStatementLowering.branches` leaves those branches out; before, `if (run { ..; true }) return 9 else 3` compiled with code that `go vet` calls unreachable.
- Two forms of P-833 have cause 1 and are gone with it: `elvis-condition` (`if (true.takeIf { e -> e } ?: ..)`) and `s.orEmpty().padStart(3, 'x')`, `"b".orEmpty().drop(5)`. The line of `s1p0058` is out of `tests/compare/known.txt`; the golden cases of P-833 for them, and its line in `causes.txt`, are left to P-833.
- Golden: `elvis_operand`, `jump_in_operand`, output from JVM Kotlin 2.5.0. No existing golden changed.
- Deviations: none. `docs/dialect.md` and the docs site: no change, nothing there described the error.
- Verification: full `goldenTest` 1274 passed, 0 failed; full `goldenProdTest` 1259 passed, 0 failed, 15 skipped; `:compiler:backend:test` 60, `:compiler:driver:test` 359 (2 skipped), `:compiler:frontend-bridge:test` 98, 0 failed; `:stdlib:checkStdlib` passed (up to date, no change in `stdlib`); `compareJvm` seed 1, 1000 programs: 970 of 990 the same (969 in the note of P-830), nothing new; `compareJvm -Pseed=2 -Ponly=679,938`: 2 of 2 the same. Not run: `e2eTest`, `launcherCheck`, `launcherSync`, the sample projects.
