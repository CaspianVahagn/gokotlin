# P-275 · **Silently wrong:** a `List` / `Map` element read before a call that changes it is read after the call (Q674)

| Field | Value |
|---|---|
| Stage / WP | found by P-274 (2026-12-13) |
| Depends on | P-274 |
| Route | major |
| Spec | `compiler/backend/.../lower/ExpressionToStatementLowering.kt` (`readsClosureVar`, `hasClosureHazard`); docs/dialect.md "Evaluation order" |

> Verified 2026-12-13 in the main tree after P-274 (sentinel scratch golden): the repro prints `[9, 0]`, Kotlin prints `[1, 0]`.

## Goal
A read of a `List` / `MutableList` element (`ml[0]`, a Go slice index) or of a `Map` entry that Go writes as an index, followed by an argument or element
whose call may change it, is read first, as in Kotlin: in plain call arguments, `vararg` elements, `a to b` entries and string templates.

## Repro
```kotlin
val ml = mutableListOf(1)
val setMl = { ml[0] = 9; 0 }
println(listOf(ml[0], setMl()))   // Kotlin [1, 0], gokotlin [9, 0]
```

## Scope
- in: count a list `get` (the `@GoIntrinsic` `$0[$1]`, IrToGo's `isElementRead`) and a map read written as an index as reads a call may change (P-274's rule).
- in: keep readable Go: the P-274 agent estimates about five goldens get temporaries because reads inside Go call arguments are spilled too (Q675); reduce
  that where it is cheap (a read that is itself an argument of the next call is ordered by Go), list every changed golden with the reason.
- out: the general over-spilling of Q675 beyond what this ticket touches.

## Acceptance criteria
- [x] golden `list_read_eval_order`: the repro, `pair(ml[0], setMl())`, a map entry, a template; `.out` from Kotlin semantics
- [x] changed goldens listed with the reason; no `.out` changes
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-13
- Summary (all in `compiler/backend/.../lower/ExpressionToStatementLowering.kt` unless named):
  - **P-275.** `readsClosureVar` counts a `List` / `MutableList` element (`Builtins.isElementRead`, moved from IrToGo, which now uses it for
    `ptr(xs[i])` too: one predicate) and a `Map` entry that Go reads as the index `m[k]` (`mapIndexForm`: a nullable class reference, an
    interface or a box the map holds itself, `getOrPut`'s `getOrZero`; `rt.Lookup(m, k)` and an `rt.HashMap` are calls and need nothing).
    `listOf(ml[0], setMl())` is `_t1 := ml[0]; []int{_t1, setMl()}`; the same in plain arguments (`pair`), `a to b` entries and templates.
  - **Q675 (readable Go).** `readsClosureVar` does not look into a Go call (`isGoCall`: a function, method, local function or `invoke` of
    the program, a call form of a Go binding; `isNullCheckCall`: `x!!` of a nullable `x`, `rt.NotNil(x)`), nor into a template operand whose
    text is a call that receives it (`textIsCall`: `strconv.Itoa(n)`, `rt.FormatDouble(d)`, `rt.Str(p)`): Go evaluates a call's arguments
    before the call and the calls in source order. `containsCall` counts as no call: a list element, a map index read, and a `@GoIntrinsic`
    whose Go forms run no code (`IntrinsicSpec.isCallFree` in `codegen/IntrinsicCodegen.kt`: `len`, an index, a literal, a conversion to a
    predeclared type; unit test `IntrinsicCallFreeTest`). This is the fix of regression B (`return l.at < len(l.items)` is back).
  - **Regression A (P-274, silently wrong).** `containsCall` counts everything that runs code of the program: a constructor call
    (`visitConstructorCall`; a stdlib class only when it is handed a value that is no plain value), the first use of an `object` that is not
    constant (`visitGetObjectValue`), a property of a companion that may initialise lazily (`companionMayInit`), `a == b` of values that are
    no `String`, primitive, enum or collection of those (`isUserEquals`: Go's `rt.Equals` / `Equals`), and such a value in a template or after
    `String.plus` (`operandRunsCode`, `isPlainValue`: its `toString`). `counter + Bump(2).n` prints 2 again (`_t1 := Counter_2`).
- Root cause of the P-274 regression:
  1. Mechanism. An earlier operand that reads something a call may change (`readsClosureVar`) is spilled only when a later operand
     "contains a call" (`containsCall`). `containsCall` only ever looked at `IrCall` nodes; an `IrConstructorCall` (and an `IrGetObjectValue`)
     is no `IrCall`, so it fell through to its children and never counted. Before P-274, `Bump(2).n` was still protected by accident: the
     getter `<get-n>` around the constructor is an `IrCall` that `containsCall` did not know, so it counted as a call. P-274 added
     `isFieldRead(getter)` to the calls that run no code (a default getter is Go's field `p.n`), so `containsCall` went down into the receiver,
     found only the constructor, and answered "no call": `fmt.Println(Counter_2 + NewBump(2).N)`, which gc evaluates after `NewBump`.
     Constructors were never counted because `containsCall` was written in S1-07 (`a0af65a`, closure variables against function calls) and
     extended in S1-09, before classes existed (S3); nothing added the new node kinds later.
  2. Since when. A constructor directly as the later operand was never counted: `use(counter, Bump(2))` is decided the same way by 0.7.0
     and by P-274 (no constructor visit in either `containsCall`), so it has been `Use(Counter, NewBump(2))` since constructors exist; built
     without the temporary, gc prints `10,2` (Kotlin `0,2`). `counter + Bump(2).n` was correct before P-274 (0.7.0's `export_mangled.go` has
     `_t1 := Counter_2`), and so were `counter + make().n` and `counter + Bump(2).hashCode()` (a function or method call always counted).
  3. Other node kinds that run code (probe compiled with this fix, then each new temporary removed by hand and run with gc):
     | node | before P-275 | now |
     |---|---|---|
     | constructor `C(..)` (also a superclass `init` through the delegating constructor, which only occurs inside constructors) | gap (above) | covered |
     | first use of a non-constant `object` | gap after P-274 (`Reg().Size` is a field read); before, the getter counted | covered |
     | property of a lazy companion (`HolderSize()`, P-09) | gap since P-09 (a `PropertyRead` counted as no call); gc printed `[1000, 4]`, Kotlin `[0, 4]` | covered |
     | enum entry first use | no gap: enum `init` runs at program start by design (Q89, Q191); an entry is a Go constant | n/a |
     | delegated property | only `by lazy` is supported (others are rejected); its read is the method `h.D()`, a call | covered |
     | operator `get` / `plus` / `contains` of a class of the program (`v[5]`, `v + 6`, `3 in v`) | member calls, always counted | covered |
     | template / `String.plus` of a class with its own `toString` | gap when the earlier read is a `String` (`Label + " " + t.String()`; gc printed `z t`, Kotlin `a t`); an `Int` read is `strconv.Itoa(..)`, ordered | covered |
     | `==` of classes with their own `equals` (`rt.Equals(s1, s2)`) | gap since S1-07 (`EQEQ` is an operator); gc printed `[1, true]`, Kotlin `[0, true]` | covered |
     | `!!` / elvis with a call | elvis is a block (statements spill every earlier operand that is not pure); `!!` runs no code of the program | covered |
     | inline function body | inlined before this pass: a block, same as elvis | covered |
  4. Why P-274's verification missed it. It changed a predicate (`containsCall`) that also decides shapes it did not target, and checked
     only the shapes it targeted: its 20 targeted goldens had no constructor whose `init` writes something read earlier in the same
     expression. The two goldens whose `.go` lost a temporary (`export_mangled`, `name_clash_type_function`) were not in its list, and their
     `.out` could not change, because those constructors do not touch the variable. No test said what must still count as a call.
- Goldens whose `.go` differs from the main tree (no `.out` changed):
  - `list_read_eval_order` (new): the repro, `pair`, `mapOf` entries, templates (`Int` element: no temporary; `String` element: one),
    `arrayOf`, nested literals, a `val` field list, map entries read as an index (nullable class, own box, `getOrPut`) and as `rt.Lookup`
    (no temporary), reads inside Go calls (no temporary), constructor / object / lazy companion / `equals` / `toString`, `len` (no temporary).
  - `vararg_eval_order`: `"${b.v} ${b.inc()}"` lost `_t19 := b.V` (the text is `strconv.Itoa(b.V)`, a call Go runs before `b.Inc()`); later
    temporaries renumbered; the comment above it says so.
  - `nil_slice_copies`, `hashed_collections_usage`: back to their 0.7.0 form (P-274's `_t1 := Json(d.Names)`, `_t2 := len(d.Names)`,
    `_t1 := idx.Seen` were not needed: `Json(..)` is a Go call, `len` is an int that `strconv.Itoa` reads first, `listOf(3)` runs no code).
  - `nullable_ref_into_iface_collection`, `nullable_value_class_into_iface`: lost the 0.7.0 temporaries `_t1 := TakeNamed(xs[1]) + ...`
    (Q675: `xs[1]`, `arr[0]`, `m["k"]` are arguments of the Go call `TakeNamed`, which Go runs before the later calls).
  - `go_nonnull_stdlib` (kept, real hazard): `_t6 := rt.NonNil(req.URL, ..).Path + " "` before `...Query().Get("limit")`. `.Path` is a field
    of the `*url.URL` read outside any call, and a later method call on the same pointer could change it; Go leaves that order open.
  - The ten regression-B goldens, `export_mangled`, `name_clash_type_function`, `go_deref`, `ext_star_imports_together`,
    `go_func_field_reads`, `http_dsl`, `http_dsl_server`, `http_dsl_smoke`, `map_nullable_value_from_tuple` are byte-identical to 0.7.0
    (`go_deref`'s `r.Min.X`, `http_dsl`'s `rec.Code`, `http_dsl_server`'s `h2.MaxConcurrentStreams`: `strconv.Itoa(..)` reads them first;
    `http_dsl_smoke`: `rt.NotNil(srv.Handler)` is the call that reads it). `dsl_builder` and `suspend_basic` keep P-274's fix
    (`_t1 := t.Children` before `t_.Render()`, `_t1 := c.n` before `Twice`: a `String` / `Int` field operand of `+`, no call around it).
- Deviations: the brief's point 3 listed `go_deref`, `ext_star_imports_together`, `go_func_field_reads`, `http_dsl*`; all are back to 0.7.0,
  so no spill there needed a justification. The probes for the root-cause table were a scratch golden, removed again.
- Findings: Q676 (a constructor that runs no code still counts as a call; a read inside a constructor's arguments still counts),
  Q677 (`==` and templates of values that are no plain values count as calls even where Go runs no code of the program). Q674 resolved,
  Q675 partly resolved (updated).
- Docs: `docs/dialect.md` (closures "Evaluation order" bullet, top-level property "Evaluation order" bullet). Docs site, not edited (left
  to the sentinel): `guide/functions-and-lambdas.mdx` line 105 (list / map element reads, what counts as a call, reads inside a Go call's
  arguments need no temporary); `guide/collections.mdx` may get a one-line note that `listOf(ml[0], setMl())` reads `ml[0]` first.
- Verification (copy `gokotlin-P-275`, one case per invocation, `goldenTest -Pcase=<name> -PupdateGolden`, all stdout/test PASS, 40 cases):
  `list_read_eval_order`, `vararg_eval_order`, the ten regression-B goldens, `go_deref`, `ext_star_imports_together`, `go_func_field_reads`,
  `go_nonnull_stdlib`, `http_dsl`, `http_dsl_server`, `http_dsl_smoke`, `dsl_builder`, `suspend_basic`, `hashed_collections_usage`,
  `nil_slice_copies`, `export_mangled`, `name_clash_type_function`, `args_order`, `expr_order`, `select_hoisted_args`, `closure_capture`,
  `mapof_inline_entries`, `inline_vararg`, `collections_map_set`, `everyday_calls`, `map_nullable_value_from_tuple`,
  `nullable_ref_into_iface_collection`, `nullable_value_class_into_iface`, `try_error_checks`, `try_defer_receiver`, `test_hooks`.
  `:compiler:backend:test --tests IntrinsicCallFreeTest` 3/3 pass. `gofmt -l` empty and `go vet` clean on the changed goldens. The full
  `goldenTest` was not run (sentinel gate): other goldens can change where an earlier operand reads a `var` and a later one constructs,
  compares or prints a class (a temporary more), or where a read sits in a Go call's arguments or an `Int` template (a temporary less).

