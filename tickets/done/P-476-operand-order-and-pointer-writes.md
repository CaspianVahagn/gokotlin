# P-476 · Evaluation order: a field read before an earlier call, a value changed through `ptr`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-473 |
| Route | major |
| Spec | docs/dialect.md (evaluation order), ADR-0059 |

## Goal
The arguments of a call have the values that Kotlin's order, left to right, gives them.

## Evidence (also 0.18.0-alpha, silently wrong)
- Q1170: `f(e(a), a.x, g(a))` reads `a.x` before it calls `e(a)`: prints `1/0/11`, Kotlin `1/1/11`. `operands` in `ExpressionToStatementLowering` copies the read and leaves the earlier call in place.
- Q1172: with `inline fun <T> late(x: T, block: () -> Unit): T`, `late(n) { sscan("42", ptr(n)) }` returns 42, Kotlin gives 1. Pointer-receiver methods of a Go value have the same problem.

## Scope
- in: when an operand is copied to a temporary, every earlier operand that runs code is evaluated before it (or the copy is not needed)
- in: a local whose address is taken is a shared variable for the "is it stable" test of the inliner's arguments
- out: more or fewer temporaries where the order is right already

## Acceptance criteria
- [x] golden for both cases and their variants (constructor, method receiver, template, vararg, named arguments, `&&`, an element read, a Go call)
- [x] temporaries per project before and after; the increase is explained
- [x] Q1170, Q1172 moved to `docs/close_questions.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-24.

- **Q1170.** `operands` (`ExpressionToStatementLowering`) decides from the last operand to the first: one that is copied brings every earlier operand along that has to come before it (`Effects.mustPrecede`: runs code, may fail, reads something a call may change). An operand after the last call, and one that nothing can change, stays in place.
- **Q1172.** New pass `AddressedValues` (after the full inliner) marks the locals and parameters whose address the program takes: `ptr(x)`, a pointer-receiver method of a Go value. The inliner's argument test, the copies, the append and index templates and the operands of a call treat them as changed by any call. The receiver of such a method is an address and is never copied. That was silently wrong too: `c.level.unmarshalText(if (loud) a else b)` changed a copy.
- **Q1173** (same rule, taken along): `xs.add(g())` where a lambda or local function assigns the local list `xs` evaluates `g()` in a statement before it.
- **Omitted default arguments** (`keepOrder` in `DefaultArgsLowering`), found by the generated tests: `f(n, inc())` with a default that reads the second parameter read `n` after `inc()`, and `settings.copy(layout = p.id())` read the defaults on the left before it called `p.id()`.
- `xs.subList(i, g())`, `xs.add(i, g())` read `i` before `g()` (`IntrinsicLowering`).
- Temporaries (`_t<n> :=` with the comma forms / `var _t<n>` / code lines), without test files, before = the state with P-464..P-473:

| project | before | after | new ones |
|---|---|---|---|
| gokt-realword | 72 / 54 / 2227 | 72 / 54 / 2227 | |
| goktmark | 271 / 50 / 14429 | 271 / 50 / 14429 | |
| nats-gokt | 275 / 81 / 5615 | 280 / 81 / 5620 | 1 call before a copied field (`runtime.Version()`, `s.port`), 4 `problems.add(...)` where a lambda appends to `problems` |
| gokt-mqqt | 395 / 114 / 7057 | 399 / 114 / 7061 | 4 locals filled by `rows.scan(ptr(x))` and read before a later call (Q1192) |
| eva-ui-task-manager | 471 / 186 / 12545 | 472 / 186 / 12546 | 6 calls or fields before a copied field; 5 fewer in `settings.copy(...)` |

- Goldens: new `operand_order` (expected output from Kotlin/JVM 2.4.21, except the key order of a printed map, D14), `operand_order_addressed` (expected output by hand, the JVM has no `ptr`), `operand_order_generated` (36 generated argument lists, each compared with its operands written as statements). 10 generated files of existing cases changed, no `.out`.
- Generated tests, not in the repository: 9000 cases in four runs with the final compiler, each built with and without Go's inlining, 0 different. The state before this ticket gives 72 different of 2500 (seed 23) and, with default arguments weighted, 173 of 2000 (seed 21); the final compiler was run on the same cases.
- Findings: Q1190 (Go that does not compile), Q1191 (a division by a local zero fails after later calls), Q1192 (copies of scanned locals).
- Verification: `goldenTest` 761 passed; `:compiler:backend:test` green; `:compiler:driver:test` 304 tests, 2 failures in `CallLoweringTest` that the state before this ticket has as well (they expect temporaries that P-473 removed; the main tree has the new expectation, which this output meets); `launcherSync`, `launcherCheck` green (`gokt/Init.go` has one new temporary, the append rule); the five projects build, `go vet` and `gofmt -l` clean, `gokt test` green; parity goktmark 2168 / 0 different, nats-gokt 25 / 25, gokt-mqqt 31 same, 6 documented, 0 different.
- Not run: `check`, `build`, `releaseDryRun`, `e2eTest` (batch gate); the NATS benchmark (the machine was busy; `server/Client.go` and `protocol/Parser.go` are byte-identical to before). The docs site is not updated: `guide/functions-and-lambdas.mdx` (evaluation order), `interop/pointers.mdx` (a local whose address is taken).
