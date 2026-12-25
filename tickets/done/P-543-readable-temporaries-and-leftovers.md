# P-543 · Readable Go: unnecessary temporaries, `_ = x` leftovers, `defer close(ch)`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-496 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
No temporary where nothing can change in between, and no leftovers.

## Evidence (0.19.0-alpha, gokt-physics; programs and Go output: `~/development/gokotlin/gokt-physics/docs/gokotlin-findings.md`)
- **PH-004:** `p.a + (m dot n) + p.b * (n dot n)` becomes three temporaries: a member of a value class that only reads `val`s changes nothing
- **PH-013:** `p.move(V(3.0))` is `_t1 := p.Move; _t1(NewV(3.0))`; a Go callback with a struct parameter is a literal inside a literal; a private `inline fun` whose calls are all inlined stays in the file
- **PH-005:** `retainAll { x -> }` leaves `_ = len(*xs)` and renames `x` to `element`; `removeAll { }` has the leftover too
- **PH-019:** `_ = red` behind a used local, in the initialiser of a top-level property only; also in a `val fib = sequence { var a = 0; ... }` (P-505)
- **PH-021:** `defer { ch.close() }` is `defer func() { close(ch) }()`; expected `defer close(ch)` where the operands cannot change later
- P-497 (review): `set.sortedByDescending { }` builds a slice and copies it again (`append([]*K{}, result_3...)`); `set.first()` is `loop: for { for ... { break loop }; panic(...) }`; `m.entries.first()` and `m.values.single()` make a slice of the whole map; `k := key_1` behind `key_1 := key_1.AsValue()`
- P-540 (review): `groups.mapValues { it.value.size }` makes `_t3 := rt.Entry[K, V]{Key: key, Value: value}` only to read `_t3.Value`
- P-531: `a.last().code - b.last().code` makes a temporary

## Scope
- in: one place that answers "has this call an effect" (constructors of value classes, members that only read `val`s, `strutil` functions), used by every pass that asks
- in: evaluation order stays Kotlin's: a counterexample test for each form that loses its temporary

## Acceptance criteria
- [x] Goldens for every case of the evidence, output equal to JVM Kotlin where it exists
- [x] The workaround in gokt-physics (marked `// PH-nnn`) can go
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `lower/Evaluation.kt` is the one place that answers "what does this expression do" and "can what it reads change in between" (it looks into the bodies of the program's functions; a function of a library header is unknown). `SingleUseTemporaries`, `ExpressionToStatementLowering`, `TryShapes` (`defer`), `IntrinsicCodegen` and `ClassCodegen` ask it.
  - A call of a value class member, a constructor or a pure Go function beside others needs no temporary; a stable `val` field that is read up to a few times is written out (`s.lock.Lock()`, `defer s.lock.Unlock()`).
  - `defer { ch.close() }` is `defer close(ch)`; a Go callback is one literal; a private or local inline function whose calls are all inlined is not emitted.
  - `retainAll { x -> }` keeps the name `x`, no `_ = len(..)`; no `_ = x` for a local that is read.
  - `m.values.size` is `len(m)`, the lambdas of map functions read the key and value of the loop (`lower/MapViewLowering.kt`), `first()` / `single()` of a set or a map view have no labelled loop and copy nothing, `set.sortedBy { }` copies once.
  - `codegen/GoTidy.kt` works on the Go AST: a copy of a local that is not read afterwards takes its name, `append([]T{}, []T{..}...)` is the literal, a type switch tests the field in place.
- Counterexamples: golden `temporary_kept_order` (each form with an operand that a later one changes: order and values of the JVM).
- P-586 (found by lane C, silently wrong on master) is done with this ticket: an object expression is lifted to the file before the effects are asked for, so the function did not show that a member writes its captured `var`, and `n + o.next()` read `n` after the call. `AddressedValues` marks the captured locals while the object still stands in its function (`assignedInObject`, `changedInObject`, `capturedByObject`), and `Effects.isShared` / `isChangedInside` ask for the marks; in a member of the object every captured `var` is one that a call may change. Beside it: an object that only assigns a captured `var` was not given it (`undefined: n`, or silently a write to the receiver of the same name); `AnonymousObjects` counts an assignment as a use. Golden `object_writes_captured_var` (31 results, output of the JVM).
  - A `MutableList` that an object captures was Go that does not compile when the function held it as a plain slice; it has two holders, so it is `*[]T` (`MutableLists`). Golden `object_changes_captured_list`.
  - Q1173 completed: `xs.add(f())` and `xs[xs.size - 1] = f()`, where the lambda `f` changes `xs`, had no statement of their own when the function had nothing else to lower, and otherwise the index was computed after the call (silently wrong). Golden `sizes_beside_a_call` pins what is read beside such a call (23 results, output of the JVM).
- Deviations: none from the scope. Kept: the bound `_t1 := len(xs)` of a loop whose body may change the list (Q1171), the copy of a local whose address was given away (Q1192).
- The workarounds in gokt-physics marked PH-004, 005, 013, 019, 021 can go (that repository was not changed).
- Goldens: new `object_writes_captured_var`, `object_changes_captured_list`, `sizes_beside_a_call` (P-586), `no_temporary_pure_calls`, `temporary_kept_order`, `defer_direct`, `temporary_go_fields`, `map_views_lambda_names`. The four tickets of this batch (P-543, P-546, P-542, P-547) change the Go of 406 existing golden files, read in full; no existing `.out` changed. `inline_pair_escape.escape` has another column (same line, same allocation).
- Verification (all four tickets together, 2026-12-25): the 413 affected golden cases pass, 411 of them also with `--prod` (2 export cases are skipped there); the probes for JVM Kotlin are equal, dev and `--prod`; `:compiler:goast:test`, `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `launcherSync`, `launcherCheck` green; `:compiler:driver:test`: 3 of 326 failed on expectations that treated `fun x() = 1` as a call with an effect; corrected, their two classes are green. The full `goldenTest` and `e2eTest` are the sentinel's.
- Verification after P-586 (2026-12-26): 479 golden cases pass (every changed one, every one with an object expression, every one the list rule could touch); `--prod` for the 43 cases with object expressions and the four written last; `:compiler:backend:test`, `:compiler:driver:test`, `launcherCheck`, the tests of goktmark and genki. Not run: the full `goldenTest`, `goldenProdTest`, `e2eTest`.
