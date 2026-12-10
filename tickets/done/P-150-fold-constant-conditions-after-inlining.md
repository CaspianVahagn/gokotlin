# P-150 · Dead branches from inlined constant arguments (`if 1 < 0 {`)

| Field | Value |
|---|---|
| Stage / WP | readable output (DoD #3), found reviewing P-146 on 2026-12-10 |
| Priority | high (owner 2026-12-10: fix in the current batch) |
| Depends on | — |
| Route | scout |
| Spec | `compiler/backend/src/main/kotlin/gokotlin/backend/Phases.kt` (Constants S0-09c note), `docs/research/s0-09-int-folding.md`, [ADR-0044](../../docs/adr/0044-collection-chain-fusion.md) |

## Goal
When an inline function is called with a constant argument, the inlined comparisons on it are decided at compile time and the dead branches disappear: `args.drop(1)` has no `if 1 < 0 {`.

## Scope
- in: a gokotlin lowering after inlining that, **only inside code that comes from inlining** (inlined function bodies, `IrInlinedFunctionBlock` / returnable blocks of the inliner, fused loops), folds
  - comparisons `<`, `<=`, `>`, `>=`, `==`, `!=` of two integer / char / boolean constants (64-bit semantics: `Int` is Go `int`, D1; no 32-bit arithmetic anywhere, S0-09),
  - `!`, `&&`, `||` with constant operands,
  - `if` / `when` branches whose condition is now constant (drop false branches, a true branch becomes the else / the whole expression),
  - and simplifies what is left so the Go stays readable (e.g. `val start = if (n < 0) 0 else if (n < size) n else size` with `n = 1` is `if (1 < size) 1 else size`).
- out:
  - user-written constant conditions (`if (true)` in the user's own code stays as written; Kotlin warns about it already)
  - arithmetic folding (`1 + 2`), which stays forbidden by S0-09 unless a later ADR allows 64-bit folding
  - `ConstEvaluationLowering` / `runConstOptimizations` stay off (tripwire in `StdlibSources`)
  - nicer forms such as `min(1, len(args))` (follow-up if wanted)

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/InlinedConstantConditions.kt` (new) or an extension of an existing pass, registered in `Phases.lowerings` right after the inline/fusion passes; Phases.kt doc comment updated (the S0-09c note: what is folded and why it is 64-bit safe)
- golden `inline_constant_conditions` (new): `xs.drop(1)`, `xs.take(0)`, `xs.take(-1)`, `args.drop(1)`, a user inline function with `if (flag)` called with `true` / `false`, a user-written `if (true)` that must stay, a non-constant argument that must keep its branches
- updated goldens: at least `collection_transforms`, `array_slice_ops`, `math`, `everyday_calls`, `collection_fusion_inline`; review every hunk

## Acceptance criteria
- [ ] no golden contains a condition that compares two literals or is a literal `true` / `false` that came from inlining (`grep -rn "if [0-9-]* [<>=!]* [0-9-]* {" tests/golden` empty; remaining `if true {` / `if false {` are user-written, listed in the completion note)
- [ ] the side effects and evaluation order of the dropped branches' conditions are kept (a condition with a call is never dropped; only pure constant expressions are)
- [ ] `//line` mappings of the kept statements unchanged
- [ ] no folding with 32-bit semantics (unit test: `2147483647 < 2147483648L`-style and large `Int` literals compare as 64-bit)
- [ ] `./gradlew goldenTest` and `./gradlew e2eTest` green; `gofmt -l` empty, `go vet` clean
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Example today (`tests/golden/array_slice_ops/array_slice_ops.go`, from `List.drop` in `stdlib/src/kotlin/collections/Transforms.kt:240`):
  ```go
  var start int
  if 1 < 0 {
      start = 0
  } else if 1 < len(_t1) {
      start = 1
  } else {
      start = len(_t1)
  }
  ```
- 14 goldens contain `if <lit> <op> <lit> {` / `if true {` / `if false {` today (`grep -rlE "if [0-9]+ [<>=!]+ [0-9]+ \{|if (true|false) \{" tests/golden`); check which are user-written.
- Run before ExpressionToStatementLowering (which must stay last), so the `when` is still an expression.

## Completion note (2026-12-10)

New pass `InlinedConstantConditions` (`compiler/backend/.../lower/InlinedConstantConditions.kt`), registered right after the full `InlinePhase()` in `Phases.lowerings`; Phases.kt doc comment updated.

- **Rule.** A comparison (`<`, `<=`, `>`, `>=`, `==`, and `!` over it) is decided only when an operand is a constant that reached it through an inlined parameter (`IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER`, followed through the argument temporaries and implicit casts to the literal). So a user-written `if (true)` / `1 < 2` is never touched. Operands compare as `Long` / `Char` code / `Boolean`; `String` and `null` for `==` only (`ConstCompare`, unit-tested in `ConstCompareTest`: `2147483647 < 2147483648L`, `4294967296 != 0`, no 32-bit truncation). No arithmetic is folded.
- **Purity.** Only reads of `val`s with a constant initialiser are followed, a variable that is ever the target of an `IrSetValue` is never followed (the fusion declares its `withIndex` counter as a `val` and increments it; first attempt folded `it.index > 0` to false, golden `with_index_map` caught it). An inlined predicate block `{ val it = c; return cond }` is decided only when it declares nothing but reads of constants. A call in a condition is never decided.
- **Branches.** `when` branches decided false are dropped; a decided true first branch replaces the whole `when` by its result (a `Unit` `when` takes the statement in a block that is spliced into the parent block); statements after a decided `return` / jump in the same block are dropped (go vet rejects unreachable code); `&&` / `||` with a decided left operand become the right operand or a constant.
- **Goldens.** New `inline_constant_conditions` (drop/take with 1, 0, -1, `args.drop(1)`, user inline fun with true/false, `&&`/`!`, constant message overload, negative cases: non-constant argument, fused `withIndex().filter { it.index > 0 }`, `for ((i, x) in withIndex())` in an inline function, user-written `if (true)`). Updated: collection_fusion_inline, collection_transforms, everyday_calls, generics_stdlib, go_arrays, inline, math, numeric_members, preconditions, scope_fns, string_api_more, string_slice_constants, test_assertions, test_coroutines (work_test.go), plus the P-146/P-151 goldens in the tree (array_slice_ops, test_assert_not_null). `preconditions.kt` now gets its null from a function call: a literal null into `requireNotNull` is now a plain `panic` with code after it, which `go vet` flags as unreachable.
- **Remaining literal conditions in goldens.** `grep -rnE "if (true|false) \{"` finds only `todo_nothing` (user-written `if (false) TODO()`). One comparison of literals is left: `if 3 > 9 {` in `unsigned_more` (`maxOf(3u, 9u)`): unsigned compares are `compareTo(..) < 0` calls, not covered; follow-up if wanted.
- **Findings.** Q498 resolved. `gokt/` regenerated with `launcherSync` (JdkChoose.go, Launcher.go lose their `if 6 < 0` / `if 1 < len` arms, about 10 lines; CommandTable.go / GradleTasks.go diffs predate this ticket, from P-145).
- **Verification.** `./gradlew goldenTest` 380 passed 0 failed; `e2eTest` 23 passed; `launcherSync` then `launcherCheck` green; `:compiler:backend:test` (ConstCompareTest, 3 tests) green. `:cli:test` fails with `java.io.EOFException` from Gradle's test result store (`Test.getPreviousFailedTestClasses`), unrelated to the compiler change and reproducible after deleting `cli/build/test-results`.

### Review round (2026-12-10)
- Unreachable code after a decided `throw`: a statement one of whose operands never completes because of a throw (`println(requireNotNull(null-literal))`) is replaced by that operand, and what follows a never-completing statement is dropped; this runs on blocks and function bodies. A returnable block that something returns from is never marked as never-completing (first attempt cut the rest of `main` after an inlined `elementAt`). `preconditions.kt` is back to its original input and passes `go vet`.
- `//line`: no kept statement lost a directive. The printer omits a directive when the line implied by the preceding directive plus newlines equals the statement's Kotlin line (`LineDirectivePolicy.onChange`), so the second `Println` in test_assertions maps to 21 by construction.
- `test_failure/check_test.go`: the `if false {` hits were stale; the regenerated file has none.
- Q499 (unsigned `compareTo` constants) and Q500 (fusion counter `isVar = false`) added to docs/open-questions.md.
