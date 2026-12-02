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
- [ ] in the sandbox IDE on `tests/e2e/io_writer` and a new fixture `tests/debug/debugger_tour/`:
  - [ ] a gutter click stops at that `.kt` line, including a line inside a lambda and a breakpoint added after the session started
  - [ ] a conditional breakpoint (Go syntax) stops only when true; a hit-count breakpoint on the 3rd hit
  - [ ] a logpoint logs without suspending
  - [ ] a method breakpoint on a member of an open class stops for the subclass call
  - [ ] an exception breakpoint on `IllegalStateException` stops at the `throw` line; "uncaught only" stops only for the uncaught one
  - [ ] Step Into from user code into a function that has a `try` never stops in `rt` or in a `func1` frame
  - [ ] Step Over across `use { }` and `runCatching { }` stays on `.kt` lines
  - [ ] the variables view shows `this`, Kotlin names, `null` for a nil box, list elements, a lazy value, and no `_t<n>`
  - [ ] a breakpoint on a comment line is moved or marked invalid with a reason
- [ ] scripted (non-GUI) Delve tests cover each breakpoint kind and the step-filter decisions
- [ ] `./gradlew check :cli:test e2eTest` green; release output (`gokt build` without `--debug`) is byte-identical to before
- [ ] `docs/debugging.md` lists each feature, its limits (Go-syntax conditions and evaluation, inlined code) and the tested IDE build range
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- S8-09 decides how the plugin reaches Delve: reuse the Go plugin's debug process (`DlvDebugProcess`, needs the Go plugin, IntelliJ Ultimate)
  or its own JSON-RPC / DAP client. Some features here need control the Go plugin may not expose: custom breakpoint types sent to its
  Delve session, step filters, value renderers. Check its extension points first. If they are missing, the own client becomes necessary.
  Record this in the ADR.
- Delve API (v2 JSON-RPC): `CreateBreakpoint` with `File`/`Line`, `FunctionName`, `Cond`, `HitCond`, `Tracepoint`, `LoadArgs`/`LoadLocals`;
  `Command` with `next`/`step`/`stepOut`; `Stacktrace`; `ListLocalVars`; `Eval`. Delve resolves `file.kt:line` through `//line` (Q3, Q9, ADR-0011).
- Go plugin's breakpoint type and what Delve rejects: ADR-0011 table (a breakpoint on the generated `.go` line gives "location not found").
- Name mapping (for method breakpoints and evaluation): codegen/GoNames.kt, docs/dialect.md naming section, plan §3.2.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
