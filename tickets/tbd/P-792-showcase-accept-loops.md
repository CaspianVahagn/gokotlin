# P-792 · Showcase: the accept loops of nats-gokt and gokt-mqqt spin when `accept` keeps failing

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | scout |
| Spec | showcase repository `gokotlin-showcase` |

## Goal
A server that has run out of file descriptors waits between its attempts instead of using a whole CPU core, and accepts again when descriptors are free.

## Scope
- in: `nats-gokt/src/main/kotlin/natsgokt/server/Server.kt:101-112`: `catch (e: GoError)`, then `continue` without a pause (the review measured 3.25 s of CPU time in 3 s)
- in: `gokt-mqqt/src/main/kotlin/mqqt/broker/Broker.kt:185-195`: the same loop, with `catch (e: Exception)`
- in: a growing pause from 10 ms up to 1 s as in nats-server, reset by a successful `accept`; a stop of the server ends the pause at once; a closed listener ends the loop
- in: read the other `catch` blocks followed by `continue` or nothing in the showcase, and the `go { }` outside a group, for the same kind of swallowed failure; fix what is wrong, list the rest in the note
- in: `gokt-1brc/scripts/bench.sh` and `gokt-mqqt/scripts/scenarios.sh` are not executable in git (mode 100644), so the command in the README of gokt-1brc fails
- out: a helper of the library (P-793)

## Deliverables
- the two servers and a test each, `gen/` regenerated
- file mode 100755 of the two scripts

## Acceptance criteria
- [ ] A test with a listener whose `accept` fails many times: few attempts in the measured time, then a successful `accept` is served
- [ ] The real case once by hand: a low `ulimit -n`, CPU time before and after in the note
- [ ] Acceptance unchanged: nats 103/103, mqtt 143/143; race build without reports; throughput within ±0.05
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the viability review of 0.21.0-alpha (owner, 2026-12-28).
- A fault of the ports, not of the compiler. Commit in the showcase repository, the owner pushes.

## Completion note

2026-12-30, in progress: only the throughput on a quiet machine is open. Showcase commit `7561660`, branch `p792` of a clone, not in `main` yet. Both accept loops wait 10 ms, doubling to 1 s, after a failed `accept`, start over after a success, log once per wait, stop waiting when the server stops and end on a closed listener. Three tests per server; the two scripts are 100755; `gen/` written by gokt 0.22.1-alpha.

- Real case with 20 descriptors, CPU time in 5 s: nats 4.83 s before, 0.00 s after; mqtt 4.76 s before, 0.00 s after. Both serve again once descriptors are free.
- Acceptance 103/103 and 143/143, race tests without reports, `go vet` and `gofmt` clean.
- Throughput at load 24 to 44: median ratios 0.99 to 1.11, but single rounds from 0.4 to 3.4, so ±0.05 is not shown.
- Other `catch` blocks in the nine projects: no other loop that spins. Findings: P-844.
