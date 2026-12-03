# 0027 · IntelliJ debugger: breakpoint kinds, exception breakpoints without an rt hook, step filter, names

## Status

Accepted (S8-11). The scripted Delve tests and the pure-logic tests are green; the GUI checks are pending user verification (`docs/debugging.md`, "IntelliJ").

## Date

2026-12-03

## Context

S8-09 (ADR-0012) delivered an own `XDebugProcess` over an own Delve JSON-RPC client with `.kt` line breakpoints. S8-11 completes it: lambda, conditional, log, method and exception breakpoints, validation, step filters, Kotlin frame names, value renderers, Go-syntax evaluation. The questions the ticket leaves to this ADR: how exceptions are caught (hook or not), the step-filter rules, the Kotlin to Go name mapping.

**Own client, again.** Because the plugin owns the Delve session (`DelveSession`), every feature below is in our hands: a `Reviewer` looks at each stop before the IDE hears of it and can issue the next command itself (the step filter, breakpoint scopes, exception filters), the frames and variables are built by us, and the breakpoint types are ours. None of this would have been possible through the Go plugin's `DlvDebugProcess` (final classes, one extension point, ADR-0012). The cost is that Delve features the Go plugin offers (its goroutine tool window, Go-syntax evaluation with completion) are re-done in a small way: the goroutines are an own list of the goroutines that are in `.kt` code.

```mermaid
flowchart LR
  subgraph IDE
    BT["GoktLineBreakpointType<br/>line / lambda / method<br/>cond, hit count, log"]
    ET["GoktExceptionBreakpointType"]
    P[GoktDebugProcess]
    R["Reviewer<br/>StepFilter, GoktStopReview, exception filter"]
    V["GoktFrames / GoktValues<br/>names, frames, renderers"]
  end
  S[DelveSession] --> D[(dlv JSON-RPC)]
  BT --> P
  ET --> P
  P -->|BreakpointRequest| S
  S -->|stop| R
  R -->|"next command or deliver"| S
  R -->|deliver| P --> V
```

## Decision

### 1. Breakpoint kinds

| Kind | In the IDE | To Delve |
|---|---|---|
| line | gutter click on a `.kt` line (`GoktLineBreakpointType`, priority 1000) | `CreateBreakpoint {file, line}` |
| lambda / line (choice) | a line with code before a lambda that begins on it offers the variants "Line" / "Lambda" (`computeVariants`, the inline dot): `scope` LINE / LAMBDA | the same location; Delve stops in the statement and in the func literal, the plugin lets through the hits of the other scope (`GoktStopReview`: closure frame or not, `GoktFrames.isClosure`) |
| conditional | the platform's condition field; **Go syntax** over the generated names. `GoktNames.translateExpression` maps what Go spells differently: `this` to the receiver, `null` to `nil`, a keyword / predeclared / `_t<n>` local to its `_`-suffixed Go name | `cond` |
| hit count | our "Hit count" field: `3` = the third hit (`== 3`), `>= 3`, `% 2` | `hitCond` |
| log point | the platform's "Evaluate and log" / "Log message" and suspend policy NONE | a normal breakpoint; the process evaluates the expression with `Eval`, passes the text to `breakpointReached`, which logs it and does not suspend. Delve tracepoints are not used: through the API a tracepoint still stops the target, so they bring nothing |
| method | a `fun` line offers "Method f": `scope` METHOD with the function and its class plus the subclasses (PSI, by simple super-type names) | `ListFunctions` with the regex of `GoktNames.functionPattern`, then one `CreateBreakpoint {functionName}` per match (a base struct `main.(*ShapeBase).Describe` and each override `main.(*Square).Describe`) |
| exception | View Breakpoints, "+": gokotlin Exception, class filter, caught / uncaught (section 2) | section 2 |
| temporary, Run to Cursor | `runToPosition`, the platform's temporary breakpoint | a breakpoint of its own, removed at the next stop |

Every breakpoint is registered over the session, while the program runs too (`DelveSession.edit`: halt, apply, continue), and again when its properties change (an `XBreakpointListener`).

**Validation.** A refusal of Delve becomes the reason of `setBreakpointInvalid` (`BreakpointValidation`): "could not find statement" is "No Go code is generated for line N (a comment, a declaration, or code that the compiler removed or inlined)" plus the next line that does take a breakpoint (probed with a throw-away breakpoint). The breakpoint is not moved, a moved breakpoint would surprise on the next edit. A line inside an `inline fun` body (PSI, `GoktPsi.shape`) is invalid with "inlined: set the breakpoint at the call site", the inline body has no Go statement of its own (docs/debugging.md, Inlined code). `canPutAt` accepts a comment line now (S8-09 refused it) so that the user sees the reason instead of a silent refusal.

### 2. Exception breakpoints: option (a), no rt hook

No debug-only emission, so release output cannot change and there is nothing to prove byte-identical: S8-11 touches no compiler or `rt` file.

- **Thrown** (caught or uncaught): a Delve breakpoint on `runtime.(*_panic).start` with the condition `p.arg != nil`. Every `panic` goes through `gopanic`, which calls `(*_panic).start` after storing the value in `p.arg`; `deferreturn` calls it with a nil `arg` (the condition drops that). The ticket's candidate `runtime.gopanic` does not work: its parameter `e` is "unreadable error loading module data" (the runtime is optimised even with `-gcflags=all=-N -l`, Delve warns "debugging optimized function"), `p.arg` is readable. The Throwable class chain is read off the embedding chain of the value (`IllegalStateExceptionBase` embeds `RuntimeExceptionBase` ... `ThrowableBase`, ADR-0002), so a class filter matches subclasses (`GoktExceptions.chain`). A runtime error (nil dereference, division by zero, index) is mapped by its type and text as `rt.ToThrowable` does.
- **Uncaught only**: a breakpoint on `rt.Uncaught` (every `main` defers it, ADR-0008) with the condition `runtime.curg._panic != nil`. Go runs deferred calls on top of the panicking stack, so at that stop the frames of the `throw` are still there: the plugin shows the stack from the first `.kt` frame under the outermost `runtime.gopanic` (`GoktFrames.throwSite`), the `throw` line.
- **Caught only** is the same as thrown: the throw site cannot tell whether a `catch` will take the exception (no static information, and a stack walk would have to find try closures among lambdas). Documented limit.
- A re-panic of the same exception object (a non-matching `catch` re-panics, ADR-0008 item 1) is reported once per goroutine (`GoktExceptions.Dedupe`, by the address of the object). An explicit `throw e` of the same object in a catch is therefore not a second stop.
- Needs Go 1.22 or later (`_panic.start`); if Delve cannot find the function the breakpoint is reported unset with Delve's message.

Option (b) was rejected: a hook emitted only under `--debug` needs a flag from the driver down to `IrToGo`, a proof of byte-identical release output, and still would not know caught from uncaught; the panics raised inside `rt` and the Go runtime (`!!`, division) would bypass it unless `rt` called the hook too.

### 3. Step filter

`StepFilter` is asked after each stop of a Step Into / Over / Out and either accepts it or issues a further command, so the user sees the behaviour of the JVM debugger's step filters ("into a library method is over it"). Rules, in order:

1. The top frame has no `.kt` file (`rt`, the Go library, the runtime): `stepOut` (Step Into a library function is a step over); no user frame left on the stack (the end of `main`): `continue`.
2. A closure frame whose nearest user caller is at the same `.kt` line: the entry, deferred handler or exit of a `try` closure (ADR-0008): repeat the command. The body lines of the `try` are user code and are shown, as the frame `guarded`: `GoktFrames.userFrames` merges a closure frame with its parent.
2b. Back from a library function in the middle of the line the command began on: repeat.
3. Step Out of a function literal leaves the Kotlin function, not the literal: while the top frame is the function the command began in, `stepOut` again.
4. Back in the function from its closure on the line the command began on: the same statement twice: repeat.
4b. Step Over / Into go by lines: another statement of the line the command began on in the same frame (same function, same stack depth) is not a stop. This is what the JVM debugger does; it hides the `for { }` of an inlined `runCatching`, whose statements are all mapped to its line.
5. Generated glue: the line of a `fun` header (the prologue is mapped to the declaration), of `try {`; the constructor functions (`NewX`, `initX`: the `initBase` chain of ADR-0002) except code of an `init { }` block or a member property initialiser (PSI). A stop that Delve reports at the closing brace of a generated constructor is on the line after the class header: it is the constructor function that decides.

A breakpoint hit while stepping is shown; the "same line" hits of a `try` line are not (`GoktStopReview`), and a hit that the plugin lets through keeps the step going (a `step` goes on stepping, it is not turned into a `continue`). The setting "show library frames" (Tools | gokotlin) switches the filter and the frame collapsing off.

**Smart Step Into** lists the calls of the line (PSI, source order); the chosen one is reached by stepping with the filter until a frame of that function appears, or the line is left.

### 4. Names

- **Go to Kotlin (frames):** the rule of `rt/throwable.go` `kotlinFunction` (S4-06): only `main.` functions are Kotlin frames, `.funcN` / `.funcN.M` suffixes are cut. A Go name is shown as `guarded` (D22 capitalises public names: the first letter is lower-cased again, the one inexact step: a Kotlin function whose own name starts in upper case shows in lower case), `Counter.add` for `main.(*Counter).Add`, `Shape.describe` for `(*ShapeBase).Describe`, `Square.<init>` for `NewSquare` / `initShape`.
- **Kotlin to Go (method breakpoints):** the rules of `GoNameRules` and `GoNaming` (plan section 3.2, D22) reproduced in `GoktNames` (the plugin does not depend on the compiler): a public name is exported, a private one not, so the first letter matches both cases; an overload gets `_<Types>` and a clash `_2`, both matched by `(_\w*)?`; a receiver is `(*T)` or `T` and, for an open class, `TBase` (`(?:Base)?`), a member `main.(*XBase).M` with its overrides in the classes of the subclass list; a closure of the function (`.func1`) is not matched because the pattern is anchored.
- **Locals:** a keyword, predeclared or `_t<n>` local has the suffix `_` (`type_`, `_t1_`); the variables view hides the temporaries `_t<n>` and Delve's `~r0`, shows the receiver (the first argument of a method function) as `this`, and the Go field names as Kotlin names (`Side` is `side`, `name_` is `name`, the embedded `XBase` of an open class is flattened, `self` hidden). The receiver's Go name (`GoNaming.receiver`: the first letter of the class, lower case) is what `this` becomes in a condition.

### 5. Renderers

`GoktValues` (pure, tested on synthetic Delve trees; the real trees of the tour fixture are tested too): nullable box `*int` as the value or `null`; `*rt.Lazy[T]` as the value or "not initialized"; `*rt.Pair` / `Triple` as `(a, b)`; `*rt.Result` as `Success(v)` / `Failure(e)`; slices and `*[]T` (ADR-0004) as `[1, 2, 3]` with indexed children; maps; an enum value as `Color.GREEN` (the name is read from the generated `colorNames` table with an `Eval`, `ColorGreen (1)` is only the fallback); a class or data class as `Point(x=1, y=2)`; an interface value of an open class through its dynamic value, so the subclass fields show; an `rt.Throwable` as `IllegalStateException: message (caused by ...)`. The type column shows the Kotlin type (`Int?`, `List<Int>`).

### 6. Evaluate and conditions

Go syntax over the generated names (`DelveSession.eval`): `this`, `null` and escaped names are translated, nothing else. Kotlin-looking input (`?.`, `!!`, `?:`, `is`, templates, `.size`, `it`) that Delve rejects gets the hint "gokotlin evaluates Go syntax over the generated names ..." in the error. A Kotlin to Go expression translator is a later ticket (ticket "out").

## Consequences

- Release output, `rt` and the compiler are untouched. The debug build is the one of S8-08.
- The exception breakpoint depends on two runtime internals: `runtime.(*_panic).start` and `runtime.curg._panic` (Go 1.22 or later; tested with Go 1.27). The test `an exception breakpoint stops at the throw line` fails first when a Go release changes them.
- Log points cost a stop and a continue per hit (Q241).
- The reviewer runs on the thread that waits for Delve's reply; a step through a loop that the filter keeps repeating (a one-line loop under rule 4b) runs until the line changes.
- Tested IDE build range: IntelliJ IDEA 2026.2.3 (build 262.*), as ADR-0012.

## Alternatives rejected

- **A rt hook `rt.Thrown(t)` emitted under `--debug`**: see section 2.
- **Delve tracepoints for log points**: no gain through the API.
- **Moving a breakpoint to the next mapped line**: the invalid mark with the line number says the same without moving it behind the user's back.
- **Reading the generated `.go` for names**: a method breakpoint asks Delve (`ListFunctions`), the truth of what was built, instead of re-deriving every mangling.
