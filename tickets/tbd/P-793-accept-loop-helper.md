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
- in: the API of the decision below, tried on the two loops of P-792; a change of its behaviour goes back to the owner
- in: the implementation, `docs/dialect.md`, the concurrency guide and the agent reference
- in: nats-gokt and gokt-mqqt use it once a release has it
- out: a general retry library

## Decision (owner, 2026-12-29)
One function in `gokotlin.concurrent`, working name `listener.acceptEach(onError = { }) { conn -> }`:
- a goroutine for each connection; it ends when the listener is closed or the scope is cancelled, also during a pause
- after an error `onError`, then a pause of 5 ms, doubling to 1 s, back to 5 ms after a success
- known and accepted: a permanent error is retried once per second until the listener is closed; `onError` makes it visible
- rejected: only a loop in the documentation (copied by hand, which is how both showcase servers got it wrong)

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
