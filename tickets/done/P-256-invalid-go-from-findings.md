# P-256 · Generated Go that does not compile or fails `go vet` (Q605, Q609, Q613), and wrong `println` of a list of enums (Q608)

| Field | Value |
|---|---|
| Stage / WP | findings of DOC-05 and P-251 (owner 2026-12-12: "fix the new findings that produce uncompilable Go") |
| Depends on | — |
| Route | major |
| Spec | docs/open-questions.md Q605, Q609, Q613; CLAUDE.md DoD 2 (`go vet` clean) |

## Goal
Three natural Kotlin shapes that today give Go which `go build` rejects or `go vet` flags compile to valid, vet-clean Go (or, where the shape cannot be supported, a `GoktDiagnostic` at the Kotlin line; never invalid Go).

## Scope
- in:
  - **Q613 (`go build`: missing return):** an expression-bodied function whose body is a `when` with an `else` branch that calls a function returning `Nothing` (`fun kind(x: Int): String = when (x) { 1 -> "one"; else -> fail("bad") }`, `fail` returning `Nothing`, also `error(..)`, `throw` inside a called helper, `TODO()`): the Go `switch` has no terminating statement. The same call as the last statement of a block body works.
  - **Q609 (`go build`: too many return values):** `fun main() = runBlocking { try { coroutineScope { launch { error("..") }; launch { } } } catch (e: IllegalStateException) { println(..) } }`: the block's type is inferred as `Any` (Job | Unit) and the expression-bodied `main` returns it. `main` (and any `Unit` function given a non-Unit expression body by inference) drops the value.
  - **Q605 (`go vet`: unreachable code):** a statement after a `select` whose every case jumps (`return` in each `onReceive` and in `default`), which Kotlin requires (`return null` after the `select`): treat such a `select` as terminating and drop what follows, as P-234 did for `while (true)` without `break`.
  - while at it: search the lowering for the same family (a Go terminating statement followed by code; an expression body of `Nothing` type in other positions: `if` / `try` / elvis branches with a `Nothing` call) and cover what the same fix covers.
  - **Q608 (silently wrong output, owner 2026-12-12: same round):** `println(OrderStatus.entries)` prints `[PLACED PAID SHIPPED DELIVERED]` (Go's `fmt` of a slice) instead of Kotlin's `[PLACED, PAID, SHIPPED, DELIVERED]`: the call is `fmt.Println(OrderStatusEntries)` without `rt.ToString`. Find why this argument skips the conversion that other lists get (the static type of `entries` / `values()`, an `EnumEntries`, a Go-side value) and check the neighbours: `values()`, `entries` in a string template, `toString()`, `joinToString` default, `print`, a `List<Enum>` built otherwise, `Array<Enum>` (`contentToString`).
- out: stdlib gaps (Q606, Q610, Q615); Q614 (diagnostic, not invalid Go).

## Acceptance criteria
- [x] goldens (new): `nothing_when_branch` (Q613 and the related positions), `run_blocking_main_value` (Q609), `select_all_cases_return` (Q605), `enum_entries_print` (Q608); each builds, is `go vet` clean and its `.out` matches Kotlin/JVM semantics
- [x] no other golden `.go` changes unless the change removes dead code (list them), no `.out` changes
- [x] Q605, Q608, Q609, Q613 closed (moved to `docs/close_questions.md`)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-12)
- **Q613 (`missing return`):** the end of a function with a result only got `panic(rt.Unreachable())` when the *last IR statement of the body* was a call of a `Nothing` function. A `when` / `if` value at the `return` (P-242) puts the call into the last branch of a `switch` / `if`, where it is an expression statement, which is no Go terminating statement. Fix in `IrToGo`: the Go statement of every call of a `Nothing` function is remembered by identity (`nothingCalls`), and at the end of a function with a result `endNothingCalls` appends `panic(rt.Unreachable())` after such a call when it ends the body or a last statement list of an `if` / `else`, a `switch` with `default`, a type switch (whose `default` `terminate` adds), a `select`, a block or a labelled statement. It replaces the old last-statement check (same output there). Lambdas and members share the body path. `error()` / `TODO()` were panics already.
- **Q609 (`too many return values`):** `fun main() = runBlocking { ... }` with a non-Unit block makes Kotlin infer `main: Any`; the Go `main` had no result but its body still returned the value. `IrToGo` records such a program entry (`droppedResults`) and `hasNoResult(f)` replaces `TypeMapper.isNoResult(f.returnType)` where the body is generated (`functionBody0`, `returnOf`, the result temporary of a `try` closure, `TryShapes.tail(hasResult = ...)`): the value is a statement, its result dropped. Kotlin/JVM would not take a `main` returning a value as the entry point; gokotlin does (dialect.md).
- **Q605 (`vet: unreachable code`):** `cannotComplete` (LowerUtil) now knows a `select { }` whose every case block ends in a jump (`return`, `throw`, a `Nothing` call, `break` / `continue` of an outer loop, or an `if` / `else` / `when` with `else` of those) and has no `return@case` (which ends only the case); the code after it is dropped by ExpressionToStatementLowering. That lowering skipped bodies with no other work, so it now also runs when a statement other than the last one cannot complete. Same family, also fixed by it: an inlined lambda whose `select` returns from it in every case (`queues.map { q -> select { ...return@map ... }; "never" }` lost a `_t1 = "never"; break loop` after the `select`).
- **Q608 (silently wrong text):** `TypeMapper.isCollection` did not include `kotlin.enums.EnumEntries` (only `isSliceView` did), so `println(Color.entries)` was `fmt.Println(ColorEntries)`, a template and `entries.toString()` were diagnostics, and `==` was not `rt.Equals`. Now `EnumEntries` is a collection there, and its `toString` / `equals` / `hashCode` fake overrides go to `anyCall` like the collections'. Neighbours checked in the golden: `print`, template, `toString()`, `joinToString()` default and with a transform, `values().toList()`, `values().contentToString()`, a `List<Enum>` parameter, a `List<Enum>` built with `listOf`, `==` with a filtered list and with `values().toList()`, `entries` as `Any`, a list of lists. `StringBuilder.append(entries)` does not compile (no `append(Any?)` in the stdlib: a stdlib gap, not touched).
- **Also checked (ticket "while at it"):** `Nothing` calls in `if` / elvis / `try` / nested `when` / block branches, a `return when` in a block body, a member, a lambda with a result, a sealed type switch (golden `nothing_when_branch`); a `select` inside a `try`, nested `select`s, a `select` whose `default` is empty (completes, code kept), a block-bodied `when` / `if` statement with a `Nothing` branch, a labelled `while (true)` with a `Nothing` branch, `fun main(args) = if (...) {...; 0} else 1` (all build and are vet clean; scratch case, not kept).
- Goldens (new): `nothing_when_branch`, `run_blocking_main_value`, `select_all_cases_return`, `enum_entries_print`; each `.out` written from Kotlin semantics (no kotlinc on the machine). No existing golden `.go` or `.out` changed. `gokt/` unchanged after `launcherSync`.
- Deviations: none. No ADR (no dialect rule changed; behaviour documented in `docs/dialect.md`).
- Findings added: none.
- Verification (2026-12-12, targeted):
  - `./gradlew goldenTest -Pcase=<each new case>` PASS
  - `./gradlew goldenTest` PASS (482 passed, 0 failed, 0 skipped; without `-PupdateGolden`, so no existing `.go` differs); `git diff --stat -- 'tests/**/*.out' 'tests/**/*.go'` empty
  - `./gradlew :compiler:backend:test :compiler:driver:test` PASS (backend 20, driver 274 with 1 skipped)
  - `./gradlew launcherSync` -> `gokt/` unchanged
