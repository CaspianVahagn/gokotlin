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
- [ ] goldens (new): `nothing_when_branch` (Q613 and the related positions), `run_blocking_main_value` (Q609), `select_all_cases_return` (Q605), `enum_entries_print` (Q608); each builds, is `go vet` clean and its `.out` matches Kotlin/JVM semantics
- [ ] no other golden `.go` changes unless the change removes dead code (list them), no `.out` changes
- [ ] Q605, Q608, Q609, Q613 closed (moved to `docs/close_questions.md`)
- [ ] Definition of Done (CLAUDE.md) satisfied
