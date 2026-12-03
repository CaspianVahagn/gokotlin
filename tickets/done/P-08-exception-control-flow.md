# P-08 · Exception and control-flow gaps

| Field | Value |
|---|---|
| Stage / WP | S4 / S1 (plan) |
| Depends on | R-01 |
| Route | scout |
| Spec | docs/open-questions.md (Q42 Q134 Q148 Q151) |

## Goal
Support `continue` in `do-while`, jumps out of `finally`, `defer` inside `try`, and constructor frames in traces.

## Acceptance criteria
- [x] Q42 `continue` in `do { } while (c)`; Q134 jumps out of `finally` and `return` in a constructor's `try`; Q148 constructor frames of a user exception subclass; Q151 `defer` in a `try`: each with a golden case
- [x] Q42 Q134 Q148 Q151 dispositioned; `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-03
- Summary: **Q42** (`ExpressionToStatementLowering.doWhileLoop`, `IrToGo.doWhileLoop` / `doWhileGoto`, `Labels.continueFor`): a do-while with a `continue` keeps its test in the header, `for _t1 := true; _t1; _t1 = c { }`, when `c` needs no statements and reads no variable of the body; otherwise the body is followed by `cont:` and the test, `continue` is `goto cont`, and the statements from the first `continue` on are a Go block when they declare something. A loop without `continue` is unchanged. **Q134**: `tryStatement` takes the jumps of `finally` as ways out of the closure; the deferred func of such a `finally` starts with `recover()` and re-panics at its end unless it jumped (`cancelingFinally`); a `return` in a `try` of a secondary constructor is a way out of the closure and the code after it returns the object (`constructorReturn`). **Q148**: `rt.constructorKinds` reads the embedded `<Super>Base` structs (cached per type) so `initAppError` of a superclass is dropped from the trace too. **Q151**: a function with a `defer` in a `try` declares `var _t1 []func()` and `defer rt.RunDeferred(&_t1)`, and each of its `defer { }` is an `append` (`defersInTry`, `rt/try.go`). Golden cases `do_while_continue`, `finally_jump`, `exception_subclass_trace`, `defer_in_try`; rt tests `TestRunDeferred`, `TestConstructorKinds`; `ExpressionLoweringTest` checks both do-while forms.
- Deviations from ticket/spec (+ ADR link): none. `return` is not allowed in an `init` block by Kotlin, so the constructor case is a secondary constructor. No ADR.
- Findings / open questions added to docs/open-questions.md: Q210 (Q42 Q134 Q148 Q151 resolved)
- Verification: `./gradlew check :cli:test e2eTest` green (197 golden cases); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` green. Removed the negative golden `try_unsupported` (its two diagnostics are features now) and the `inTry` function of `interop_unsupported` (its diagnostic and line numbers adjusted); no other existing `.go` / `.out` changed.
