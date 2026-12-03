# P-31 · Inline `select` with non-local `return` / `break` / `continue` and labelled breaks (Q153)

| Field | Value |
|---|---|
| Stage / WP | S7.5 (plan) |
| Depends on | S5-06 |
| Route | scout |
| Spec | docs/adr/0029-coroutines-on-goroutines.md (section 7) |

## Goal
`return`, `break`, `continue` and `return@onReceive` inside `select` case blocks work, with Go's break-leaves-select trap handled by labels.

## Scope
- in: `select`, `onReceive`, `onReceiveOk`, `onSend`, `default` become `inline`; IrToGo emits `break L` for a `break` of an outer loop (labelling that loop), `continue`, `return` (also inside a `try` closure), `break _sel<n>` for `return@onX` (labelled `select`); the S5-06 diagnostics for these shapes are removed
- in: `onTimeout(ms)` is **not** here (P-30/P-29 once ctx exists)
- out: suspend-aware select (a `ctx.Done()` case; lands with P-30)

## Deliverables
- stdlib `Chan.kt` edits, IrToGo / loop-label changes in `compiler/backend`
- golden `select_jumps` (break out of `while (true)`, `continue`, return from the function, labelled outer break, `return@onReceive` early exit, jumps inside a `try` in a case); update `chan_unsupported`; `.race` marker
- dialect.md section on channels updated (the "cannot contain a break" text removed)

## Acceptance criteria
- [ ] golden `select_jumps` passes and the generated loop has a label exactly when needed (no label on loops without a break out of a select)
- [ ] an unlabelled Go `break` never appears directly inside a `select` case
- [ ] existing `chan_select`, `chan_basic` output unchanged (byte-identical)
- [ ] Q153 resolved
- [ ] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [ ] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Spike: the frontend accepts non-local break / continue / return in inline member lambdas of a DSL receiver (Kotlin 2.4.21); IR has BREAK/CONTINUE inside the case lambda. InlinePhase must keep treating `select` as the intrinsic shape, not inline its body. Reuse the S1-04 labelled-loop machinery.
