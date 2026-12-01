# S0-04 · Go AST model + printer + gofmt pass

| Field | Value |
|---|---|
| Stage / WP | S0.3 (plan), part 1 |
| Depends on | S0-00 |
| Route | scout |
| Spec | docs/spec/02-go-ast-and-emitter.md (all sections) |

## Goal
A pure-Kotlin Go AST (`:compiler:goast`, no Kotlin compiler dependency) with a printer whose output is gofmt-stable.

## Scope
- in: every node in the spec model table, `SourcePos`, ImportRegistry, printer, `Gofmt` wrapper invoking the `gofmt` binary, generated-file header
- out: `//line` emission logic (S0-07) — but reserve the hook (printer tracks last pos)

## Deliverables
- `compiler/goast/src/main/kotlin/gokotlin/goast/{Nodes,Types,Printer,Imports,Gofmt}.kt` (new)
- `compiler/goast/src/test/kotlin/...`: printer tests per node kind; property: `print(x) == gofmt(print(x))`

## Acceptance criteria
- [x] hand-built AST for hello and fib prints Go that `go run` executes with expected output (test may shell out to `go`)
- [x] gofmt-stability test passes for every node kind (switch, type switch, select, func literals, composite literals, labels)
- [x] identifiers validated: building an `Ident` that is a Go keyword throws (escaping happens upstream, S1-10)
- [x] no `HashMap` iteration in printer/import paths (deterministic)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- tabs for indentation, gofmt alignment of struct fields/comments is the tricky part: keep struct field alignment simple or rely on gofmt pass and document
- `gofmt` not on PATH → clear error naming the missing binary

<!-- On completion: append below, then `git mv` this file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `:compiler:goast` now holds the full Go AST (Nodes.kt, Types.kt: every kind in the spec table, types nested in `GoType`), a gofmt-matching `Printer` (precedence-based parens, go/printer binary-spacing rules, struct column alignment, label dedent, header forms, composite-literal parens in headers, generated-file header, `LineDirectivePolicy` hook + `lastPos` reserved for S0-07, no directives emitted), `ImportRegistry` (sorted, std first, `nameN` alias on clash), and `Gofmt` (stdin/stdout via ProcessBuilder, stderr in exception, missing binary named). Tests: PrinterTest (every node kind, asserts `print == gofmt(print)`), GofmtStabilityTest, ImportsTest, IdentTest, RunGoTest (hello, fib and a control-flow/generics program via `go run`).
- Deviations from ticket/spec (+ ADR link): none. Additions: `TypeExpr` (expression) and `GoType.Union` nodes; `ConstDecl.type`, `TypeDecl.alias`, `Call.targs`/`ellipsis`.
- Findings / open questions added to docs/open-questions.md: Q18, Q19
- Verification: `mise exec -- ./gradlew :compiler:goast:test` green (35+ tests); `mise exec -- ./gradlew build` green; grep for HashMap/HashSet in compiler/goast/src/main only hits LinkedHashMap/LinkedHashSet in Imports.kt.
