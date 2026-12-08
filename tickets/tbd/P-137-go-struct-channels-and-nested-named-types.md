# P-137 · Channels of Go structs by value and aliased named types in nested positions

| Field | Value |
|---|---|
| Stage / WP | post-POC, split from P-131 |
| Depends on | P-131 |
| Route | scout |
| Spec | docs/open-questions.md (Q441, Q201), ADR-0009 |

## Goal
`time.After(d)` and `Timer.C` / `Ticker.C` are usable with `onReceive`, and a Kotlin-built value of an aliased named Go type (`gin.H`) is converted to the Go type wherever it reaches Go.

## Scope
- in: a channel whose Go element is a struct by value (`<-chan time.Time`) has a Kotlin form that holds the pointer element (`RecvChan<Time>`): the element conversion cannot be a bridge goroutine (`time.After` never closes its channel, so a bridge per call would leak); decide between a lazy receive conversion in the `select` / receive lowering and a typed channel wrapper (Q441). The `@GoNamedType` conversion of `gin.H` in nested positions: an element of a `List<H>` / `Map<String, H>`, a result of a function typed `Any`, a literal passed to a Go `any` parameter (Q201).
- out: per-function annotations

## Acceptance criteria
- [ ] e2e with `time.After` in a `select` / `onReceive` and a `Ticker.C`, and `c.xml(200, ...)` of gin with a nested `H`
- [ ] ADR-0009 amended, `docs/dialect.md` and docs site `interop/` updated
- [ ] Q441 and Q201 set to `resolved` or `drop` with the reason
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
