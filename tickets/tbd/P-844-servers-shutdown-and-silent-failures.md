# P-844 · Showcase: slow stop of gokt-mqqt, failures without a log line

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | P-792 |
| Route | scout |
| Spec | showcase repository `gokotlin-showcase` |

## Goal
gokt-mqqt stops at once also with connections that have not sent CONNECT, and a programming error in a connection leaves a log line.

## Scope
- in: `Broker.shutdown()` closes only the clients in `online`; a connection without CONNECT is not there, and the stop waits about 10 s for it (measured 9.0 s with 40 such connections, 2026-12-30)
- in: nats-gokt `Client.guarded` and gokt-mqqt `Connection.serve` / `writeLoop` catch every `Exception` and close the connection without a word. An expected end of a connection stays silent, everything else is logged once
- in: eva-absolute-monitor: a sample that always fails is never shown (`Feed`, `Sampler`)
- in: the line counts in the READMEs of nats-gokt and gokt-mqqt after P-792

## Acceptance criteria
- [ ] Test: a stop with a connection that has sent nothing takes less than 1 s
- [ ] Test: an exception in a handler gives one log line, a closed connection none
- [ ] Acceptance unchanged: nats 103/103, mqtt 143/143
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
