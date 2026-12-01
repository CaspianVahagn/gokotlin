# 0008 · `try` / `catch` / `finally` is a func literal with `defer`, built in IR -> Go

## Status

Accepted

## Date

2026-12-01

## Context

S4-02 lowers `throw`, `try`, `catch`, `finally` to `panic` / `recover` (spec 05 `#try-lowering`). Open questions: where `finally` lives, how `return` / `break` / `continue` leave the construct, where the lowering is, how an uncaught exception ends the program.

## Decision

1. **A func literal that is called at once** with `defer` inside: `defer func() { finally }()` first, then `defer func() { if r := recover(); r != nil { switch e := rt.ToThrowable(r).(type) { case rt.X: ...; default: panic(r) } } }()`, then the body.
   Deferred calls run last in, first out, so the catch runs before the finally, a panic of a catch replaces the one in flight and a panic of the finally replaces both, all by Go's own rules. `recover()` is called directly by the deferred func literal. A non-matching exception is
   re-panicked with the original recovered value (`default: panic(r)`): the same pointer, the stack of its construction. `catch (e: Throwable)` has no `default`. The clauses are a type switch in source order (the marker methods of ADR-0006 make `case rt.Exception` exact).
2. **Non-local exits are a flag and a return from the closure.** The IR scan `escapesOf` finds the `return`s of the function and the `break` / `continue`s to loops outside the `try`; each way out gets a number (a `bool` for one, an `int` for several), the value of a `return` a result temporary. Inside, a jump is
   `result = v; flag = k; return`; after the call, `if flag == k { <the jump, generated in the surrounding context> }`, which recurses for nested `try`s and labeled loops. A `try` of type `Nothing` makes its last way out unconditional (Go needs a terminating statement; an always-throwing one gets
   `panic(rt.Unreachable())`). The `finally` block runs on the way out through `defer`, before the jump after the call, as Kotlin does.
3. **The lowering is split.** `ExpressionToStatementLowering` treats `IrTry` like `when` (a temporary per `try` expression assigned in the body and each catch, branches that end in a jump assign nothing); the closure, the flags and the handler are built in `IrToGo` (`tryStatement`), because they are Go-specific
   constructs (a func literal, `defer`, a type switch on a recovered value) with no IR form, and the jump dispatch needs the loop labels that IrToGo owns. There is no `TryCatchLowering.kt`.
4. **Uncaught exceptions: `defer rt.Uncaught()` first in the generated `main`.** It prints `Exception in thread "main" ` + `rt.StackTraceToString(rt.ToThrowable(r))` to stderr and exits with status 2 (what Go's own uncaught panic exits with). `recover` works because `Uncaught` is itself the deferred function.
   Every `main` gets the line (one `//line` of the declaration), so the `NullPointerException` of `!!` and the exceptions of the Go runtime print in the Kotlin form as well.
5. **`FinallyBlocksLowering` (backend.common) is not used.** It needs a `CommonBackendContext` (symbol tables, `InlineClassesUtils`, `InnerClassesSupport`: the JVM/Wasm backend contexts, the same obstacle as Q85 / Q91), and its result, a copy of the `finally` before every `return` / `break` / `continue` plus a
   `catch (t: Throwable) { finally; throw t }`, is what `defer` already does.

## Consequences

- Each `try` allocates a closure and registers one or two defers; a loop with a `try` allocates per iteration (acceptable for the POC).
- A `return`, `break` or `continue` out of a `finally` block (which cancels the exception in flight in Kotlin) and a `return` in a `try` of a constructor are reported unsupported.
- Every program's `main` starts with `defer rt.Uncaught()`; all goldens that have a `main` changed by that line (and the `rt` import).
- Frames of an uncaught exception show the Go function names and the `.kt` file:line through `//line`; the frames of `rt` are in them until S4-06.

## Alternatives rejected

- **Labeled block + named results (no closure for the body)**: `recover` only works in a deferred function, so the function itself would have to defer the handler and every `try` in it would share one handler, with the code after a caught exception re-entered by `goto`; named results change the signature of every function that has a `try`, and a `try` in a loop or a lambda still needs its own scope.
- **A helper `rt.Try(body func(), catches ...)`**: the catch bodies and the flags would still be closures, `recover` would be called in a helper (it only works in the deferred function itself) and the stack of the rethrown value would be lost.
- **Inlining the `finally` at every exit (`FinallyBlocksLowering`)**: see 5; it also runs the `finally` text more than once in the output.
