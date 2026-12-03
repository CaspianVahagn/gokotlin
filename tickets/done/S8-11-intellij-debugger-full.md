# S8-11 · IntelliJ debugger for gokotlin: complete breakpoint and stepping experience

| Field | Value |
|---|---|
| Stage / WP | S8.5 (plan), v0.2 tooling |
| Depends on | S8-09 |
| Route | research → scout |
| Spec | docs/adr/0011-ide-debugging.md (spike answers); docs/debugging.md; docs/spec/02-go-ast-and-emitter.md (`//line` emission); docs/adr/0008-try-catch-closure.md; docs/adr/0002-inheritance-lowering.md |

## Goal
Debugging a gokotlin program in IntelliJ feels like debugging Kotlin/JVM. All breakpoint kinds are set in `.kt` files. Stepping stays in user code.
Variables show Kotlin names and values. No GoLand, no `--break` flags and no manual attach are needed.

## Starting point (S8-08, S8-09)
- The user verified ADR-0011 in GoLand on 2026-12-02. A Delve stop at `Main.kt:N` opens and highlights the `.kt` line, and locals and frames work.
  A gutter click in a `.kt` file creates no breakpoint: the Go plugin's `DlvBreakpointType.canPutAt` accepts `GoLanguage` files only. Only
  `gokt debug --break File.kt:N` breakpoints stop.
- S8-09 delivers the plugin base: a `.kt` line breakpoint type sent to Delve as `file.kt:line`, and Run / Debug on `fun main` (`gokt debug` + auto attach).
  This ticket completes the feature set on top of it.

## Scope
- in: **breakpoint kinds** in `.kt` files of gokotlin modules. Each is translated to Delve, and set / removed / enabled while the session runs:
  - line breakpoints, including lines inside lambdas: a lambda body is a Go func literal with its own `//line`, so a line with code both before
    and inside the lambda needs a lambda-vs-line choice, as Kotlin/JVM offers
  - conditional breakpoints. Delve evaluates Go expressions, so the condition is written in Go syntax over the generated names (`x > 3`,
    `self.Count`). Kotlin-syntax conditions are out (see out). Hit counts and "disable until hit" map to Delve's `hitcond`
  - logpoints ("evaluate and log", no suspend): Delve tracepoints, with the logged message shown in the debug console
  - method breakpoints on a Kotlin function. Resolve to the generated Go function name with the naming rules: D22 export, overload mangling,
    receiver types `(*T).M`, the `XBase` methods of open classes (ADR-0002). Set as a Delve function breakpoint
  - exception breakpoints: "Kotlin exception thrown" (all or by class, caught / uncaught). Design options, decide in an ADR:
    (a) a Delve breakpoint on `runtime.gopanic` with a condition on the dynamic type of the panic value (`rt.Throwable` implementations);
    (b) a tiny rt hook that every generated `throw` calls before `panic` (e.g. `rt.thrown(t)`), emitted only in `gokt build --debug` so
    release output stays unchanged (DoD 3, no dead code); breakpoint on the hook with a type condition.
    "Uncaught" = a stop in `rt.Uncaught`.
  - temporary breakpoints and "Run to Cursor" (`.kt` line → Delve)
- in: **breakpoint validation**: a breakpoint on a `.kt` line with no generated code is moved to the next mapped line, or marked invalid with the
  reason Delve gives ("could not find statement"). Examples: a comment, a declaration-only line, code removed by lowering. Inlined calls map to
  the call site (docs/debugging.md "Inlined code"): a breakpoint inside an `inline fun` body or stdlib inline code is marked "inlined, set it
  at the call site"
- in: **stepping in user code** (step filters): Step Into / Over / Out skip frames without a `.kt` mapping. These are `rt` functions, Go
  std library frames and generated helpers: try-closure `func1` frames (ADR-0008), defer/recover wrappers, the constructors' `initBase` chain
  (ADR-0002). A user setting can show them. Smart Step Into on a line with several calls (Kotlin/JVM has it)
- in: **frames view**: Kotlin function names, not Go names. A try closure shows as its enclosing function, the same rule as the S4-06 stack
  traces (`rt/throwable.go` `kotlinFunction`). Library frames are collapsed. Goroutines appear as threads (the Go plugin already has a goroutine view: reuse it)
- in: **variables view**:
  - hide temporaries (`_t<n>`) and lowering internals; show `self` as `this`
  - renderers for the gokotlin representations: nullable box `*int` → value or `null`; `*rt.Lazy[T]` → value or "not initialized";
    `rt.Pair`/`Triple`; `MutableList` (ADR-0004) → elements; enums → entry name; data classes → `toString`-like summary;
    `rt.Throwable` → class + message (+ cause)
  - values of open classes through `self` show the subclass fields
- in: **evaluate expression / watches**: Go syntax over the generated names. Show a hint that Kotlin syntax is not supported. Map a Kotlin
  local name to its Go name where they differ (keyword escaping, plan §3.2)
- in: the debug build keeps the absolute `//line` paths and `-N -l` (S8-08). The plugin starts `gokt debug` without `--break` and sets every
  breakpoint over the session, so breakpoints added while running work too
- in: plugin tests with the IntelliJ test framework (breakpoint type `canPutAt`, condition and name translation, step-filter rules) and a
  scripted Delve test per breakpoint kind on fixtures (as `DebugTest` / `tests/debug` do, independent of the GUI)
- out: Kotlin-syntax evaluation and conditions: needs a Kotlin → Go expression translator, a later ticket. Hot swap. Debugging
  `go test` (S8.3). Remote debugging of deployed binaries (documented only: `gokt build --debug` + `dlv exec --headless` already work).
  VS Code (docs only, S8-08)

## Deliverables
- `intellij-plugin/` (from S8-09): breakpoint types (line, lambda, method, exception), Delve translation, step filters, frame and value
  renderers, the evaluate-expression hint
- `rt/` debug hook, only if the exception-breakpoint ADR chooses option (b); `cli`/backend `--debug` emission of the hook
- `docs/adr/NNNN-debugger-integration.md` (new): exception breakpoint design, step-filter rules, name mapping
- `tests/debug/` cases or `cli` DebugTest extensions per breakpoint kind; `docs/debugging.md` "IntelliJ" section

## Acceptance criteria
- [ ] in the sandbox IDE on `tests/e2e/io_writer` and a new fixture `tests/debug/debugger_tour/` (**pending user verification**, steps in the completion note; each item has a scripted counterpart that passes):
  - [ ] a gutter click stops at that `.kt` line, including a line inside a lambda and a breakpoint added after the session started
  - [ ] a conditional breakpoint (Go syntax) stops only when true; a hit-count breakpoint on the 3rd hit
  - [ ] a logpoint logs without suspending
  - [ ] a method breakpoint on a member of an open class stops for the subclass call
  - [ ] an exception breakpoint on `IllegalStateException` stops at the `throw` line; "uncaught only" stops only for the uncaught one
  - [ ] Step Into from user code into a function that has a `try` never stops in `rt` or in a `func1` frame
  - [ ] Step Over across `use { }` and `runCatching { }` stays on `.kt` lines
  - [ ] the variables view shows `this`, Kotlin names, `null` for a nil box, list elements, a lazy value, and no `_t<n>`
  - [ ] a breakpoint on a comment line is moved or marked invalid with a reason
- [x] scripted (non-GUI) Delve tests cover each breakpoint kind and the step-filter decisions
- [x] `./gradlew check :cli:test e2eTest` green; release output (`gokt build` without `--debug`) is byte-identical to before (no compiler, rt or cli file changed)
- [x] `docs/debugging.md` lists each feature, its limits (Go-syntax conditions and evaluation, inlined code) and the tested IDE build range
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- S8-09 decides how the plugin reaches Delve: reuse the Go plugin's debug process (`DlvDebugProcess`, needs the Go plugin, IntelliJ Ultimate)
  or its own JSON-RPC / DAP client. Some features here need control the Go plugin may not expose: custom breakpoint types sent to its
  Delve session, step filters, value renderers. Check its extension points first. If they are missing, the own client becomes necessary.
  Record this in the ADR.
- Delve API (v2 JSON-RPC): `CreateBreakpoint` with `File`/`Line`, `FunctionName`, `Cond`, `HitCond`, `Tracepoint`, `LoadArgs`/`LoadLocals`;
  `Command` with `next`/`step`/`stepOut`; `Stacktrace`; `ListLocalVars`; `Eval`. Delve resolves `file.kt:line` through `//line` (Q3, Q9, ADR-0011).
- Go plugin's breakpoint type and what Delve rejects: ADR-0011 table (a breakpoint on the generated `.go` line gives "location not found").
- Name mapping (for method breakpoints and evaluation): codegen/GoNames.kt, docs/dialect.md naming section, plan §3.2.

## Completion note
- Date: 2026-12-03
- Summary: the complete IntelliJ debugger on the own Delve client of S8-09 (ADR-0027), all in `intellij-plugin/`; no compiler, `rt`, `cli` or release-output change (exception breakpoints are option (a), no hook).
  - Breakpoints (`GoktLineBreakpointType`, `GoktExceptionBreakpointType`, `DelveSession`/`BreakpointRequest`): line, line-vs-lambda variants (`computeVariants`: "Line" / "Lambda" on a line with code before a lambda, hits of the other scope are let through by `GoktStopReview`), conditional (Go syntax, `GoktNames.translateExpression`: `this`, `null`, escaped names), hit count (`3`, `>= 3`, `% 2` = Delve `hitCond`), log points ("Evaluate and log", suspend none; evaluated with Delve `Eval`), method breakpoints (a `fun` line variant; `ListFunctions` with the regex of `GoktNames.functionPattern`, one function breakpoint per Go name incl. the `XBase` struct and the overrides of subclasses), exception breakpoints (thrown = `runtime.(*_panic).start` with `p.arg != nil`, uncaught only = `rt.Uncaught` with `runtime.curg._panic != nil` and the stack shown from the `throw` line; class filter by the embedding chain, dedupe of re-panics), Run to Cursor, re-registration when a breakpoint changes while running.
  - Validation (`BreakpointValidation`): Delve's "could not find statement" is an invalid mark with a reason and the next line with code; a line in an `inline fun` body (`GoktPsi.shape`) is "inlined: set it at the call site"; a comment line is accepted by `canPutAt` (changed from S8-09) so that the reason is shown.
  - Step filter (`StepFilter`, `GoktFrames`, `DelveSession.Reviewer`): into rt / the Go library / runtime is a step over; try-closure wrappers, `fun` header and `try {` lines, the constructor chain (`NewX`/`initX`, ADR-0002), the same statement twice and the other statements of a line are skipped; Step Out of a function literal leaves the Kotlin function; Smart Step Into; setting "Show library frames".
  - Frames (`GoktFrames`): Kotlin names (the rule of `rt/throwable.go` `kotlinFunction`), library frames collapsed, closure frame = its function, other goroutines in Kotlin code listed. Variables (`GoktValues`): `this`, Kotlin field names, no `_t<n>`, nil box `null`, lazy, Pair/Triple, Result, lists (also `*[]T`), maps, enums via the generated `<type>Names` table, data classes, open classes through the interface with the subclass fields, exceptions with class, message and cause, Kotlin type column. Evaluate / watches in Go syntax with a hint for Kotlin syntax.
  - Fixture `tests/debug/debugger_tour/` (golden + debug case with `.go`, `.out`, `.panic`, `break.dlv`); ADR-0027; `docs/debugging.md` "IntelliJ debugger" (features, limits, tested build range 262.* = IntelliJ IDEA 2026.2.3); Q240-Q246.
- Deviations from ticket/spec (+ ADR link): exception breakpoint design (a) chosen, on `runtime.(*_panic).start` instead of the ticket's `runtime.gopanic` (its argument is unreadable); "caught only" = thrown (ADR-0027 section 2, Q240). Log points are normal breakpoints continued by the plugin, not Delve tracepoints (section 1, Q241). The ticket's `self.Count` example does not match the generated code (the receiver is the first letter of the class, `c.Count`; `self` is a field of open classes and hidden): conditions use `this` -> receiver (section 4). A breakpoint is not moved to the next mapped line but marked invalid with the line number. The Go plugin's goroutine view cannot be reused (no Go plugin dependency, ADR-0012): an own list. A `comment line` takes a breakpoint now (S8-09's test changed). `tests/debug/debugger_tour` is a single-file case, so the plugin tests and the GUI checks copy it into a temporary project with `go.mod`.
- Findings / open questions added to docs/open-questions.md: Q240 (exception breakpoint limits), Q241 (log point cost), Q242 (step-filter heuristics, closing-brace line), Q243 (reversed names), Q244 (Go-syntax expressions), Q245 (method breakpoint class list), Q246 (GUI pending, goroutine list).
- Verification (2026-12-03, re-run on master 277445a + working tree after the review): `mise exec -- ./gradlew -p intellij-plugin test buildPlugin` pass (63 tests, 0 skipped: 17 scripted Delve tests of `DebuggerTourTest` against a real `gokt debug` + dlv 1.27 from ~/go/bin, 22 pure-logic, 6 PSI, 6 breakpoint type, the S8-09 ones); `mise exec -- ./gradlew check :cli:test e2eTest` pass (231 golden/debug cases, 5 e2e); `goldenTest -Pcase=debugger_tour` pass incl. `break.dlv`; `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` pass. Review fixes: the rt import path is now `github.com/CaspianVahagn/gokotlin/rt` from one constant (`GoktExceptions.RT_PACKAGE`; the uncaught-only function, the fixture `go.mod`, the tests, the README); `debugger_tour.go` regenerated by the current compiler (new `func init() { rt.RegisterClassName }`, `make([]int, 0, len(xs))` for the inlined `map`): line numbers of the tests and GUI steps, `.out`, `.panic` and `break.dlv.expect` hold unchanged, so no renderer or step-filter change was needed (the object `rt.ClassInit` frames of the tour do not occur: it has no object).
- **Pending user verification (GUI, sandbox IDE).** Setup: `REPO=<repository>; mkdir -p /tmp/tour/src/main/kotlin && cp $REPO/tests/debug/debugger_tour/debugger_tour.kt /tmp/tour/src/main/kotlin/`, `/tmp/tour/go.mod` = `module example.com/tour` / `go 1.27` / `require github.com/caspian/gokotlin/rt v0.0.0` / `replace github.com/caspian/gokotlin/rt => $REPO/rt`; `mise exec -- ./gradlew :cli:installDist`; `mise exec -- ./gradlew -p intellij-plugin runIde`; open `/tmp/tour` (and `tests/e2e/io_writer` for item 1). Do not click "Configure Kotlin in project". Line numbers are those of `debugger_tour.kt`. Debug = the icon on `fun main`.
  1. Gutter: click line 64 (`counter.add(i)`) before Debug, Debug stops there; while it is stopped click line 67, Resume: stops at 67 (set after start). On `io_writer` `Main.kt:20` as in S8-09. Line 55 (`xs.map { it * 2 }.filter { it > 2 }`, lambdas after code): the gutter offers "Line" and "Lambda" (the inline dot); both stop on the line because `map` / `filter` are inlined to the call site (Q242). The popup is the check.
  2. Right-click the breakpoint at line 64: Condition `i == 3` stops once with `i = 3`; clear it, set Hit count `3` (field "Hit count"): stops when `i = 2` (third hit); `>= 3` stops at i = 2, 3, 4.
  3. Right-click a breakpoint at line 65: tick "Evaluate and log", expression `i`, untick Suspend: the Debug console shows `0 1 2 3 4` and the program is not suspended.
  4. Click the gutter of line 6 (`open fun describe()`), choose "Method describe": Debug stops at `Shape.describe` (line 5 area) called on a `Square`; the same on line 9 (`override fun area()`): stops in `Square.area` called from `describe`.
  5. View Breakpoints (Ctrl+Shift+F8) | + | gokotlin Exception, class `IllegalStateException`, Caught and Uncaught: Debug stops at line 27 (`throw IllegalStateException("too big")`) twice (guarded(3) and the `runCatching` one), the stack shows `guarded` / `main`. Untick Caught: the program runs to its end (the exception of line 47 is an `IllegalArgumentException`). Set the class `IllegalArgumentException` with only Uncaught: stops at line 47 (`throw` in `fail`).
  6. Breakpoint at line 68 (`println(guarded(1))`), Step Into (F7) repeatedly: stops at 27, 28, then back in `main`; never in `rt`, a `func1` frame, `fun guarded` (25) or `try {` (26). Step Into at line 52 (`println(shape.describe())`) enters `Shape.describe`, not `fmt.Println`.
  7. Breakpoint at line 70 (`runCatching { guarded(5) }`), Step Over (F8): next stop line 71 on a `.kt` line. Setting Tools | gokotlin | "Show library frames" shows the Go frames again.
  8. Variables at line 72: `shape` shows `name` and `side` (the subclass fields, no `self`), `counter` has `label` (its lazy value `"counter"`) and `total`, `xs` / `doubled` list the elements, `color` is `Color.GREEN`, `point` is `Point(x=1, y=2)`, `pair` is `("a", 1)`, `present` 7, `absent` null, `r` `Success(-1)`, no `_t1` / `_t3`; in `Counter.add` (line 16) the first variable is `this`. Evaluate `i * 2` or `c.Total` (Go) works; `present?.plus(1)` fails with the Kotlin-syntax hint.
  9. A breakpoint on the comment on line 1: it is marked invalid, the tooltip gives the reason (no Go code for the line) and the next line with code (the breakpoint is not moved). A breakpoint on a line inside an `inline fun` (add one to a copy of the file) is invalid with "inlined: set the breakpoint at the call site".
  10. Smart Step Into (Shift+F7) on line 52 (`println(shape.describe())`) offers `describe` and `println`; choosing `describe` stops in it.
  11. Goroutines: the Threads & Variables view lists `goroutine 1` with the Kotlin frames (`main` at the bottom, `Square.area` / `Shape.describe` above it).
