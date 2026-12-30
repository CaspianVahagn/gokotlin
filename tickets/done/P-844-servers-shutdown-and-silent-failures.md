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
- [x] Test: a stop with a connection that has sent nothing takes less than 1 s
- [x] Test: an exception in a handler gives one log line, a closed connection none
- [x] Acceptance unchanged: nats 103/103, mqtt 143/143
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

**2026-12-31.** Done in the showcase (branch `p844`, one commit per project, not pushed): `2031773` gokt-mqqt, `12719aa` nats-gokt, `49d870a` eva-absolute-monitor. gokt 0.22.3-alpha, `gen/` regenerated, no version changed.

- **Slow stop (gokt-mqqt).** Cause: `shutdown()` closed only the clients of `online`. The broker now tracks every connection from the start of `serve` to its end; a connection that comes while the stop runs is refused and closed. 40 silent connections: stop 9.5 s before, 0.007 s after.
- **Silent failures.** Cause: `catch (e: Exception)` without a word. An ordinary end (protocol error, EOF, closed, reset, broken pipe, time-out, deadline, `context.Canceled`) stays silent, everything else gives one line with type, message and Kotlin line. `CancellationException` is passed on.
- **Found on the way, fixed:** a GoError of the refusal CONNACK (unknown protocol level, client gone) was thrown out of `serve` and ended the whole broker group; nats `conn.close()` of a slow consumer could throw in the publisher's reader, or in the writer's `finally`.
- **eva-absolute-monitor.** A part of a sample (CPU, memory, disks, network, load, processes, or the whole sample) that fails three times in a row is named in the footer until a sample succeeds.
- Tests: `FailureTest.kt` in both servers, `FeedTest.kt` and `FaultStreaksTest.kt` in eva. `gokt test`, `gofmt -l gen`, `go vet ./...` clean for all three; both servers also `gokt test -- -race -count=3`. 6000 random or reset connections per server: no log line. Acceptance: nats 103/103, mqtt 143/143.
- Throughput before/after (`scripts/bench.sh`, the old binary in the place of the reference): a hint only, the machine had a load of about 18; the values scatter up to 2x in both directions, no trend. The per-message paths did not change.
- Line counts updated in the READMEs of the three projects and of the repository.
- DoD: no golden case, no `docs/dialect.md` or docs site change (no change of the compiler).
