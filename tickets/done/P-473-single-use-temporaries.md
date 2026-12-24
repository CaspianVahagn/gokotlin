# P-473 · Readable Go: temporaries that are read once

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-450 |
| Route | major |
| Spec | docs/dialect.md (evaluation order) |

## Goal
A temporary that is read once, with nothing in between that could change its value, is not written.

## Evidence (0.18.0-alpha)
2051 `_t<n> :=` in 44,300 lines of the five projects; in gokt-realword 91 of 196 are bound to a constant, a parameter or a `val` path and read once. `_t := f(); if _t == nil { return }; v := _t` is 13 times in gokt-realword and 26 times in eva. [smell analysis](../../docs/research/2026-12-generated-go-smells/README.md) C1, C6, details in `realworld.md` (2, 3, 6) and `goktmark.md` (4, 5).

## Scope
- in: arguments of inlined functions that are constants, parameters, `val` locals or stable `val` paths
- in: `val x = y ?: return` names the result directly
- in: an inline argument in the right side of `&&` / `||` that needs no statement
- out: elvis chains with `takeIf` (Q604), `transaction { }` with a value (own ticket)

## Acceptance criteria
- [x] negative goldens: a `var` written in between, a write inside a called function, a lambda that captures the variable, an argument that is never read but can panic, `val x = f() ?: return x` with an outer `x`
- [x] behaviour of all goldens unchanged; `//line` still points to the Kotlin origin
- [x] temporaries per project before and after
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
The risk is evaluation order (Q675, Q676). P-450 `isStableField` has the notion of a stable path. Start with a list of the producers of temporaries and their counts.

## Completion note

2026-12-24.

- New pass `SingleUseTemporaries` (after `ValueClassTemporaries`, before every pass that makes temporaries for Go's evaluation order). It writes the initializer of a compiler temporary at its one read when nothing evaluated in between can change its value, its effect, its failure or the names in it. The proof is on the IR: `Effects` in the new `Evaluation.kt` (which also holds `isStableField` and four other helpers moved out of `ExpressionToStatementLowering`). Later passes spill again where Go needs it.
- `val x = f() ?: return` (also `throw`, `continue`, `break`) names the result directly (`elvisJumpIntoVal`), when null is Go's nil of the same type and the right side reads no other `x`. A destructured pair keeps its shape for `GoMultiResultLowering`.
- C6: a block whose temporaries are all gone is an expression again, so `&&` / `||` stay one condition.
- Smaller producers: `valueForm` makes a temporary only for operands that the value reads; the `append` / index templates read a stable path twice (`*q.Table.Items = append(*q.Table.Items, id)`); a stable first bound of a range is not copied; an operator that cannot fail over stable operands is not spilled.
- Temporaries (`_t<n> :=` / `var _t<n>` / code lines), without test files, before = 0.18.0-alpha and the quick wins P-464..P-471:

| project | before | after |
|---|---|---|
| gokt-realword | 213 / 54 / 2376 | 64 / 54 / 2227 |
| goktmark | 436 / 65 / 14885 | 259 / 50 / 14588 |
| nats-gokt | 340 / 84 / 5936 | 269 / 84 / 5862 |
| gokt-mqqt | 525 / 121 / 7340 | 382 / 121 / 7194 |
| eva-ui-task-manager | 540 / 192 / 12878 | 446 / 192 / 12779 |
| all | 2054 / 516 / 43415 | 1420 / 501 / 42650 |

- Goldens: new `single_use_temporaries` (positive), `single_use_temporaries_kept` (one case per reason to refuse), `elvis_jump_names_result`; their `.out` files were written by the compiler before this ticket. 167 generated files of existing cases changed, no `.out`, nothing in `tests/debug`.
- Found by own counterexamples on the way and fixed: the value of an `Int?` is a read through a pointer that Go may write (`flag`), so it does not move past a call.
- Stays by rule: Q1171. Found, not fixed, both silently wrong in 0.18.0-alpha too: Q1170 (order in `f(e(a), a.x, g(a))`), Q1172 (an inline parameter whose `var` argument is changed through `ptr`).
- Verification: `goldenTest` 755 passed; `:compiler:backend:test`, `launcherSync`, `launcherCheck` green; the five projects build, `go vet` and `gofmt -l` clean, `gokt test` green; parity goktmark 2168 / 0 different, nats-gokt 25 / 25, gokt-mqqt 31 same, 6 documented, 0 different, gokt-realword 148 of 149 (`/health` prints the git commit, the copy has no repository; the same before). goktmark `-bench` (16 runs each, order rotating, load below 2): 6.21 ms before and after, allocations equal.
- Not run: `check`, `build`, `releaseDryRun`, `e2eTest` (batch gate). The docs site is not updated: `guide/functions-and-lambdas.mdx` (the `twice("a", "b")` output) and `guide/null-safety.mdx` (the `x ?: return v` row).

### Review fix (2026-12-24, in the main tree with P-472 merged)

- **An elvis variable narrows like any other `val`.** `val op = f() ?: break; if (op is Publish)` had become `rt.Is[protocol.Publish](op)` and `op.(protocol.Publish)`. The reads of such a variable were wrapped in an implicit cast, and `elvisIntoVal` made it a `var`; the narrowing code looks for the bare read of a `val`. Now the read is a plain read of the non-null type, and a variable that only `if x == nil { x = rhs }` assigns again carries `settledBeforeReads`; "never changes" is asked through `IrVariable.neverChanges` (`narrowKey`, `stableProperty`, `stableKey`, `GuaranteedCasts`). `val x = f() ?: d` narrows too, which it did not in 0.18.0.
- **An argument that runs code is evaluated before the append again.** `*b.Items = append(*b.Items, b.Grow())` left the order of the read and the call to Go, which does not define it (the results were right with today's Go compiler). Now `_t1 := b.Grow(); *b.Items = append(*b.Items, _t1)`: 20 temporaries in the five projects.
- **The getter of a lazy companion is not written twice** (`made += x`: `*ConfigMade() = append(*ConfigMade(), x)`), also not for `made.add(x)`, where 0.18.0 did so too (`isLazyCompanionRead`).
- Goldens: `elvis_narrowing`, `append_argument_runs_first` (outputs from the compiler before this ticket).
- Temporaries now, with P-472 (`_t<n> :=` / `var _t<n>` / code lines): gokt-realword 64 / 54 / 2227, goktmark 241 / 50 / 14429, nats-gokt 255 / 81 / 5615, gokt-mqqt 377 / 114 / 7057, eva-ui-task-manager 429 / 187 / 12303. This replaces the "after" column above.
- nats-gokt, 10 million messages of 16 bytes, 22 alternating rounds, median: quick wins only 8.35 M msgs/s and 116.5 CPU ticks, merged state before this fix 7.85 M / 124, now 8.22 M / 118 (load 1.5 at the start; the final build differs from the measured one only in four statements of `config/Dsl.go`). 16 rounds under load (4 to 5, another program): 0.18.0 7.87 M / 122, quick wins 7.65 M / 125, merged 7.15 M / 134, now 7.55 M / 126.5.
- Found, not changed: Q1173.
- Verification: `goldenTest` 758 passed; `:compiler:backend:test`, `launcherSync`, `launcherCheck` green; the five projects build, `go vet` and `gofmt -l` clean, `gokt test` green, parity as above.
