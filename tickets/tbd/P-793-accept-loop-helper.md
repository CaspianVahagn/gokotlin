# P-793 · `gokotlin.concurrent`: an accept loop that waits after a failure

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-792 |
| Route | scout |
| Spec | `stdlib/ext/concurrent/Concurrent.kt`, ADR-0039 |

## Goal
A server written in gokotlin gets the right accept loop from the library, so that nobody writes the spinning one again.

## Scope
- in: a proposal of the API first (name, which errors end the loop, limits of the pause, what is reported), with the two loops of P-792 written with it; the owner decides
- in: the implementation, `docs/dialect.md`, the concurrency guide and the agent reference
- in: nats-gokt and gokt-mqqt use it once a release has it
- out: a general retry library

## Deliverables
- `stdlib/ext/concurrent/` – the helper
- golden with a failing listener

## Acceptance criteria
- [ ] The loop ends on cancellation and on a closed listener, also during a pause
- [ ] The generated Go is a plain loop a Go developer would write
- [ ] Race build clean
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the viability review of 0.21.0-alpha (owner, 2026-12-28).
- Go's `net/http` waits 5 ms doubling to 1 s, for temporary errors only; `Temporary()` is deprecated in Go, so choose the condition with care.

## Completion note
