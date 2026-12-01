# S0-07 · `//line` source mapping + Delve debug tests

| Field | Value |
|---|---|
| Stage / WP | S0.4 (plan) |
| Depends on | S0-05, S0-06 |
| Route | scout |
| Spec | docs/spec/02-go-ast-and-emitter.md#line-emission, docs/spec/07-test-harness-and-cli.md#debug-cases-testsdebug |

## Goal
Panics and debugger breakpoints refer to `.kt` file:line, and Delve shows Kotlin local names.

## Scope
- in: IR offsets → `SourcePos` in codegen, printer emission per flowchart, runner stage for `tests/debug` (`.dlv` script + `.dlv.expect`), resolution of open question Q3 (relative vs absolute paths) and Q9 (`X:nodwarf5`)
- out: exception traces via `rt.Throwable` (S4-06)

## Deliverables
- `tests/debug/panic.kt` + `panic.panic` (expects `panic.kt:<line>`)
- `tests/debug/fib.kt`, `break.dlv`, `break.dlv.expect`: `break fib.kt:3`, `continue`, `locals` shows `n`
- runner Delve stage, SKIP when `dlv` missing
- `docs/debugging.md` (new, short): Delve CLI usage; VS Code `debug.allowBreakpointsEverywhere`

## Acceptance criteria
- [x] plan S0.4 both bullets pass locally with Delve installed
- [x] every generated statement with a Kotlin origin is covered: test walks generated Go and asserts no statement inside a function body lacks a mapping since the last directive
- [x] goldens regenerated; `.go` files show directives only on position change
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- `//line` must start at column 1 and be followed by a newline; gofmt keeps them
- a `//line` before `func` changes the reported position of the declaration itself; verify stack traces show the Kotlin function line

<!-- On completion: append below, then `git mv` this file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `LineDirectivePolicy` (operand `file:line:col`, `onChange` policy) + `Printer` writing `//line` at column 1 (inline `/*line*/` form when not at line start); the printer tracks the implied Kotlin position (+1 per newline), so directives appear only where the Go line stops mapping. Driver option `LinePaths.RELATIVE|ABSOLUTE` (`compile --line-paths=`), default relative to the root. Runner: `.panic` expects `file.kt:line` again (fixtures updated), Delve stage per `<script>.dlv` + `.dlv.expect` (`# case:` header binds a script to its case), SKIP without `dlv` (PATH, then `$(go env GOPATH)/bin`), `goldenTest` runs `tests/golden` and `tests/debug`. Cases `tests/debug/{fib,panic}`, goldens `hello/fib/debug fib/panic .go` with directives, `docs/debugging.md`. Coverage test `LineCoverageTest` walks the Go AST (every FuncDecl and statement has a pos) and checks printed lines map back to Kotlin lines.
- Deviations from ticket/spec (+ ADR link): (1) flowchart compares with the last emitted pos; implemented against the implied pos because the literal rule maps lines wrongly (Q34). (2) `break.dlv` uses `args` for `n` and `next` + `locals` for `prev`, since Delve's `locals` excludes arguments (Q35); the debug `fib.kt` therefore has a `val prev` line. (3) A debug case whose Delve stage is skipped is reported SKIP although its golden stages ran. No ADR needed.
- Findings / open questions added to docs/open-questions.md: Q3 and Q9 resolved (rows edited), Q31 updated, Q34, Q35 added.
- Verification: `./gradlew build` pass; `./gradlew check` pass (goldenTest: fib, hello, debug fib with Delve PASS, panic PASS; int64_semantics SKIP belongs to S0-09); `./gradlew goldenTest -Pcase=fib` pass.
