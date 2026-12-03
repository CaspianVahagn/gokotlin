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
- [x] golden `select_jumps` passes and the generated loop has a label exactly when needed (no label on loops without a break out of a select)
- [x] an unlabelled Go `break` never appears directly inside a `select` case
- [x] existing `chan_select`, `chan_basic` output unchanged (byte-identical)
- [x] Q153 resolved
- [x] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [x] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Spike: the frontend accepts non-local break / continue / return in inline member lambdas of a DSL receiver (Kotlin 2.4.21); IR has BREAK/CONTINUE inside the case lambda. InlinePhase must keep treating `select` as the intrinsic shape, not inline its body. Reuse the S1-04 labelled-loop machinery.

## Completion note
- Date: 2026-12-03
- Summary: `select`, `onReceive`, `onReceiveOk`, `onSend` and `default` are `inline` (body-less: InlinePhase only inlines functions with a body, so they stay the intrinsic shape; the frontend now accepts `return` / `break` / `continue` in the case lambdas). `IrToGo.selectStatement` pushes the `select` call on `breakables` while its cases are generated, so the existing S1-04 machinery labels an outer loop exactly when a `break` of it comes from inside a case (an unlabelled Go `break` never appears directly in a case); `continue` stays plain (Go's `continue` ignores `select`). `return@onX` of a case lambda (`caseTargets`) is `break _sel<n>` with the `select` labelled (`Labels.selectFor`, numbered by first use, no label when unused). Inside a `try` closure in a case the way out is a new `EscapeKey.SELECT` (flag, closure return, `break _sel<n>` after the call); `escapesOf` now reads the case lambdas of a `select` inside a `try` so that jumps out of them are seen. The `return@onReceive` diagnostic is removed (`chan_unsupported` no longer has the `leaves` function and its line in the `.err`).
- Deviations: none. No ADR (ADR-0029 section 7 as written).
- Findings: Q153 resolved.
- Verification: `./gradlew goldenTest :stdlib:checkStdlib` (232 cases incl. new `select_jumps` with `.race`; `chan_select`, `chan_basic` byte-identical).
